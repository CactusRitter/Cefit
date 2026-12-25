package com.cefit.app

import com.cefit.app.data.BodyData
import com.cefit.app.data.BodyView
import com.cefit.app.data.Kind
import com.cefit.app.data.Look
import com.cefit.app.data.Meal
import com.cefit.app.data.Recipe
import com.cefit.app.data.Sleep
import com.cefit.app.data.Tag
import com.cefit.app.data.Waist
import com.cefit.app.data.Workout
import com.cefit.app.think.Cooked
import com.cefit.app.think.RelationKind
import com.cefit.app.think.Relations
import com.cefit.app.think.Weeks
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RelationsTest {
    private val zone = ZoneId.of("Europe/Vienna")
    private val today = LocalDate.of(2027, 5, 3)
    private fun at(day: LocalDate, minutes: Long) = day.atStartOfDay(zone).toInstant().toEpochMilli() + minutes * 60_000

    /** Somebody with weekday habits: later nights on Fridays and Saturdays, gym on some weekdays, each night a little like the last. */
    private fun person(seed: Int, days: Int, later: Int = 0, noise: Double = 30.0): BodyView {
        val r = Random(seed.toLong()); var drift = 0.0
        val sleeps = mutableListOf<Sleep>(); val gym = mutableListOf<Workout>(); val steps = mutableMapOf<LocalDate, Int>(); val pulse = mutableMapOf<LocalDate, Int>()
        for (i in days downTo 1) {
            val eve = today.minusDays(i.toLong()); val late = eve.dayOfWeek == DayOfWeek.FRIDAY || eve.dayOfWeek == DayOfWeek.SATURDAY
            val trained = eve.dayOfWeek.value in 1..5 && r.nextInt(10) < 5
            if (trained) gym += Workout(at(eve, 18 * 60), at(eve, 19 * 60), Kind.GYM, null, emptyList(), "h")
            drift = drift * 0.3 + r.nextGaussian() * noise
            val bed = 23 * 60 + 10 + drift + (if (late) 70 else 0) + if (trained) later else 0
            val length = 430 + r.nextGaussian() * noise + if (late) 40 else 0
            if (r.nextInt(10) > 0) sleeps += Sleep(at(eve, bed.toLong()), at(eve, (bed + length).toLong()), 0, 0, 0, 0, 0, "w")
            steps[eve] = (7000 + r.nextGaussian() * 2500 + (if (late) 2000 else 0)).toInt().coerceAtLeast(500); pulse[eve.plusDays(1)] = (56 + r.nextGaussian() * 3).toInt()
        }
        return BodyView(BodyData(sleeps = sleeps, workouts = gym, steps = mapOf("w" to steps), nightPulse = pulse), today, emptyMap(), zone)
    }
    private fun find(body: BodyView) = Relations.find(body, emptyList(), zone)

    /** With the age there is one more thing to look for, and it must invent no more. */
    @Test fun livelyDays() {
        fun with(seed: Int, longer: Int): BodyView {
            val b = person(seed, 120, noise = 25.0); val r = Random(seed + 1000L)
            val days = (1..120).map { today.minusDays(it.toLong()) }.filter { it.dayOfWeek.value in 1..4 && r.nextInt(10) < 5 }.toSet()
            val runs = days.map { Workout(at(it, 600), at(it, 640), Kind.RUN, null, emptyList(), "w") }
            val sleeps = b.raw.sleeps.map { s -> if (days.any { at(it, 1200) < s.start && s.start < at(it, 1800) }) s.copy(end = s.end + longer * 60_000L) else s }
            return BodyView(b.raw.copy(sleeps = sleeps, workouts = runs, efforts = runs.associate { it.start to com.cefit.app.data.Effort(List(40) { 140 }, 150) }), today, emptyMap(), zone)
        }
        fun lively(b: BodyView) = Relations.find(b, emptyList(), zone, 40).firstOrNull { it.kind == RelationKind.LIVELY_SLEEP }
        val found = (1..30).mapNotNull { lively(with(it, 35)) }.filter { it.difference > 0 }
        val wrong = (1..100).count { (lively(with(it, 0))?.difference ?: 0) != 0 }
        println("lively: ${found.size} of 30, ${found.map { it.difference }.average()}, false $wrong of 100")
        assertTrue("${found.size}", found.size >= 22); assertTrue("$wrong", wrong <= 4)
    }

    /** The worst thing this could do is to tell somebody something about their body that is not true. */
    @Test fun inventsAlmostNothing() {
        val wrong = (1..200).count { seed -> find(person(seed, 120)).any { it.difference != 0 } }
        println("false: $wrong of 200"); assertTrue("$wrong of 200", wrong <= 14)
    }

    @Test fun findsWhatIsThere() {
        val found = (1..40).mapNotNull { seed -> find(person(seed, 120, later = 35)).firstOrNull { it.kind == RelationKind.GYM_BEDTIME } }
        println("found: ${found.size} of 40, ${found.map { it.difference }.average()}")
        assertTrue("${found.size}", found.size >= 30); assertTrue(found.map { it.difference }.average() in 28.0..45.0)
    }

    @Test fun saysTheSameEachTimeAndNothingWithFewDays() {
        assertEquals(find(person(3, 120, 40)), find(person(3, 120, 40)))
        assertTrue(find(person(3, 14, 60)).isEmpty())
        assertTrue("same", (1..10).any { seed -> find(person(seed, 120, noise = 8.0)).any { it.kind == RelationKind.GYM_BEDTIME && it.difference == 0 } })
    }

    @Test fun aWeekIsWhatWasDoneInIt() {
        val monday = LocalDate.of(2027, 4, 26)
        fun night(day: LocalDate, minutes: Long) = Sleep(at(day, 0), at(day, minutes), 0, 0, 0, 0, 0, "w")
        val body = BodyView(BodyData(
            sleeps = listOf(night(monday, 430), night(monday.plusDays(1), 480), night(monday.plusDays(2), 300)), waists = listOf(Waist(monday.minusDays(30), 92.0), Waist(monday, 90.5)),
            workouts = listOf(Workout(at(monday, 1080), at(monday, 1140), Kind.GYM, null, emptyList(), "h"), Workout(at(monday.plusDays(5), 1200), at(monday.plusDays(5), 1320), Kind.DANCE, null, emptyList(), "w"), Workout(at(monday.minusDays(1), 1080), at(monday.minusDays(1), 1140), Kind.GYM, null, emptyList(), "h")),
        ), today, emptyMap(), zone)
        val meals = listOf(Meal("1", at(monday, 700), "A", Look.RICE, tags = setOf(Tag.PROTEIN, Tag.VEG)), Meal("2", at(monday.minusDays(1), 700), "B", Look.RICE, tags = setOf(Tag.VEG)))
        val recipes = listOf(Recipe("a", "Chili", Look.CHILI, made = listOf(monday.plusDays(6))), Recipe("b", "Rice", Look.RICE, made = listOf(monday.minusDays(20), monday)), Recipe("c", "Old", Look.RICE, made = listOf(monday.minusDays(20))))
        val r = Weeks.review(monday, body, meals, recipes, zone)
        assertEquals(1, r.gym); assertEquals(60, r.gymMinutes); assertEquals(Kind.DANCE, r.other!!.kind); assertEquals(listOf(Cooked("Chili", true), Cooked("Rice", false)), r.cooked)
        assertEquals(listOf(1, 1, 1), listOf(r.meals, r.withProtein, r.withVeg)); assertEquals(2, r.goodNights); assertEquals(monday.plusDays(1), r.bestNight); assertEquals(1.5, r.waistLess!!, 0.001)
        assertTrue(Weeks.review(monday.minusDays(70), body, meals, recipes, zone).isEmpty)
    }
}
