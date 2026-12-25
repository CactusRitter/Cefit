package com.cefit.app

import com.cefit.app.data.Effort
import com.cefit.app.data.Exercise
import com.cefit.app.data.Kind
import com.cefit.app.data.SetDone
import com.cefit.app.data.Workout
import com.cefit.app.think.Active
import com.cefit.app.think.Burn
import com.cefit.app.think.Efforts
import com.cefit.app.think.Muscle
import com.cefit.app.think.Muscles
import com.cefit.app.think.Spent
import com.cefit.app.think.Works
import com.cefit.app.think.Zone
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EffortsTest {
    private val minute = 60_000L
    private val watch = "com.sec.android.app.shealth"

    @Test fun eachMinuteHasTheAverageOfItsBeats() {
        assertEquals(listOf(105, 0, 120), Efforts.minutes(1_000, 1_000 + 3 * minute, listOf(1_000L to 100, 31_000L to 110, 1_000 + 2 * minute to 120, 1_000 + 3 * minute to 180, 0L to 60, 40_000L to 0)))
        assertEquals(emptyList<Int>(), Efforts.minutes(5, 5, emptyList()))
    }

    @Test fun shortGapsAreJoinedAndLongOnesAreNot() {
        assertEquals(listOf(0, 100, 110, 120, 0), Efforts.joined(listOf(0, 100, 0, 120, 0)))
        val long = listOf(100) + List(20) { 0 } + 120
        assertEquals(long, Efforts.joined(long))
    }

    @Test fun zonesFollowTheAge() {
        // At 40 the most is 180: moderate from 115.2 and vigorous from 138.6.
        assertEquals(listOf(Zone.GENTLE, Zone.MODERATE, Zone.MODERATE, Zone.STRONG), listOf(115, 116, 138, 139).map { Efforts.zone(it, 40) })
        assertEquals(mapOf(Zone.GENTLE to 2, Zone.STRONG to 1), Efforts.zones(Effort(listOf(100, 100, 150)), 40))
        assertTrue("seen too little", Efforts.zones(Effort(listOf(100) + List(9) { 0 }), 40).isEmpty())
        assertTrue(Efforts.zones(null, 40).isEmpty())
        assertEquals(39, Efforts.age(LocalDate.of(1990, 5, 2), LocalDate.of(2030, 5, 1))); assertEquals(40, Efforts.age(LocalDate.of(1990, 5, 2), LocalDate.of(2030, 5, 2)))
    }

    @Test fun caloriesComeFromOneAppAndOnlyFromTheSession() {
        val end = 60 * minute
        assertEquals("a quarter of an hour outside", 300, Efforts.kcal(0, end, listOf(Burn(-15 * minute, 60 * minute, 375.0, watch, false))))
        assertEquals("cut in pieces, one twice", 200, Efforts.kcal(0, end, listOf(Burn(0, end / 2, 100.0, "a", true), Burn(end / 2, end, 100.0, "a", true), Burn(end / 2, end, 100.0, "a", true))))
        assertEquals("the watch first", 320, Efforts.kcal(0, end, listOf(Burn(0, end, 500.0, "a", true), Burn(0, end, 320.0, watch, false))))
        assertEquals("what is spent at rest, better left out", 250, Efforts.kcal(0, end, listOf(Burn(0, end, 320.0, watch, false), Burn(0, end, 250.0, watch, true))))
        assertNull("the whole day", Efforts.kcal(0, end, listOf(Burn(-600 * minute, 800 * minute, 2400.0, watch, false))))
        assertNull("a corner of it", Efforts.kcal(0, end, listOf(Burn(0, 10 * minute, 60.0, watch, true))))
    }

    @Test fun whatIsSpentLyingDownIsNotAnExercise() {
        fun gym(minutes: Int, kind: Kind = Kind.GYM) = Workout(0, minutes * minute, kind, null, emptyList(), "h")
        // A hundred minutes of weights, 80 kg and 125 kcal: that is the body at rest.
        assertEquals(Spent(665, true), Efforts.spent(gym(100), Effort(List(100) { 122 }, 145, 125), 80.0, 40))
        assertEquals("what can be is believed", Spent(430, false), Efforts.spent(gym(100), Effort(kcal = 430), 80.0, 40))
        assertEquals("nor can it be a whole day", Spent(280, true), Efforts.spent(gym(60), Effort(kcal = 2400), 80.0, 40))
        assertEquals("vigorous minutes count as more", Spent(380, true), Efforts.spent(gym(60), Effort(List(60) { if (it < 30) 160 else 110 }, 160), 80.0, 40))
        assertEquals(Spent(50, true), Efforts.spent(gym(11, Kind.WALK), null, 80.0, null))
        assertNull("without a weight nothing is made up", Efforts.spent(gym(60), Effort(kcal = 60), null, 40))
        assertEquals(Spent(300, false), Efforts.spent(gym(60), Effort(kcal = 300), null, 40))
        assertEquals("as in the other sessions", Spent(800, true, true), Efforts.spent(gym(100), Effort(kcal = 125), 80.0, 40, 6.0))
        val mine = listOf(480, 500, 90, 440, 520).mapIndexed { i, kcal -> gym(60).copy(start = i * 86_400_000L, end = i * 86_400_000L + 60 * minute) to Effort(kcal = kcal) }.toMap()
        assertEquals("the one at rest teaches nothing", mapOf(Kind.GYM to 500 / 80.0), Efforts.usual(mine.keys.toList(), mine::get) { 80.0 })
        assertTrue("two are few", Efforts.usual(mine.keys.take(2), mine::get) { 80.0 }.isEmpty())
        val hour = 60 * minute
        val both = listOf(Burn(0, hour, 300.0, watch, false), Burn(0, hour, 410.0, "com.hevy", false))
        assertEquals("the app of the session first", 410, Efforts.kcal(0, hour, both, "com.hevy")); assertEquals(300, Efforts.kcal(0, hour, both, watch))
        assertEquals("unless it is only the rest", 300, Efforts.kcal(0, hour, listOf(both[0], Burn(0, hour, 75.0, "com.hevy", false)), "com.hevy"))
        assertEquals("the watch wrote only the rest", 380, Efforts.kcal(0, hour, listOf(Burn(0, hour, 75.0, watch, false), Burn(0, hour, 380.0, "a", false))))
    }

    @Test fun weeksAddUpZonesAndWhatWasNotSeen() {
        val monday = LocalDate.of(2027, 3, 1)
        fun at(day: LocalDate) = day.toEpochDay() * 86_400_000
        fun day(at: Long) = LocalDate.ofEpochDay(at / 86_400_000)
        fun walk(day: LocalDate, minutes: Int) = Workout(at(day), at(day) + minutes * minute, Kind.WALK, null, emptyList(), "w")
        val all = listOf(walk(monday.minusDays(1), 30), walk(monday, 3), walk(monday.plusDays(6), 20), walk(monday.minusWeeks(9), 50))
        val efforts = mapOf(at(monday) to Effort(listOf(100, 120, 150), 150))
        val weeks = Active.weeks(all, efforts, monday, 2, 40, ::day)
        assertEquals(listOf(30, 23), weeks.map { it.minutes }); assertEquals(listOf(1, 2), weeks.map { it.sessions })
        assertEquals(mapOf(Zone.GENTLE to 1, Zone.MODERATE to 1, Zone.STRONG to 1), weeks[1].zones); assertEquals(20, weeks[1].unseen)
        assertEquals("without a birthday there are no zones", 23, Active.weeks(all, efforts, monday, 1, null, ::day)[0].unseen)
    }

    @Test fun musclesByTheirName() {
        fun main(name: String) = Muscles.guess(name)?.main
        val expected = mapOf(
            "Bench Press (Barbell)" to Muscle.CHEST, "Shoulder Press (Dumbbell)" to Muscle.SHOULDERS, "Seated Cable Row" to Muscle.BACK, "Lat Pulldown (Cable)" to Muscle.BACK,
            "Triceps Pushdown" to Muscle.TRICEPS, "Bicep Curl (Barbell)" to Muscle.BICEPS, "Lying Leg Curl (Machine)" to Muscle.LEGS, "Seated Leg Extension" to Muscle.LEGS, "Leg Press" to Muscle.LEGS,
            "Hanging Leg Raise" to Muscle.CORE, "Plank" to Muscle.CORE, "Hip Thrust (Machine)" to Muscle.GLUTES, "Lateral Raise (Dumbbell)" to Muscle.SHOULDERS, "Deadlift (Barbell)" to Muscle.BACK,
            "Sentadilla" to Muscle.LEGS, "Press de banca" to null, "Press banca" to Muscle.CHEST, "Dominadas" to Muscle.BACK, "Elevación lateral" to Muscle.SHOULDERS, "Kniebeuge" to Muscle.LEGS, "Bankdrücken" to Muscle.CHEST, "Klimmzüge" to null,
            "Rowing Machine" to null, "Treadmill" to null, "Something else" to null,
        )
        val got = expected.keys.associateWith(::main)
        assertEquals(expected + ("Press de banca" to Muscle.CHEST) + ("Klimmzüge" to Muscle.BACK), got)
    }

    @Test fun whatHevySaysWinsAndHelpCountsHalf() {
        val sets = listOf(SetDone(20.0, 12, warmUp = true), SetDone(50.0, 10), SetDone(50.0, 8))
        val day = Workout(0, minute, Kind.GYM, "Push", listOf(Exercise("Bench Press", sets), Exercise("Mine", sets), Exercise("Treadmill", sets)), "h")
        val work = Muscles.work(listOf(day), mapOf("Mine" to Works(Muscle.TRICEPS, setOf(Muscle.TRICEPS, Muscle.CHEST))))
        assertEquals(listOf(Muscle.CHEST to 3.0, Muscle.TRICEPS to 3.0, Muscle.SHOULDERS to 1.0), work)
    }
}
