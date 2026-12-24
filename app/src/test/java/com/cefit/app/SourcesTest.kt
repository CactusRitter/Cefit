package com.cefit.app

import com.cefit.app.data.BodyData
import com.cefit.app.data.Exercise
import com.cefit.app.data.Fresh
import com.cefit.app.data.From
import com.cefit.app.data.Kind
import com.cefit.app.data.SetDone
import com.cefit.app.data.Sleep
import com.cefit.app.data.WeighIn
import com.cefit.app.data.Workout
import com.cefit.app.data.with
import com.cefit.app.think.Sources
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourcesTest {
    private val today = LocalDate.of(2027, 3, 1)
    private val zone = ZoneId.of("Europe/Vienna")
    private val watch = "com.sec.android.app.shealth"
    private val phone = "android"

    private fun at(day: LocalDate, hour: Int, minute: Int = 0) = day.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()
    private fun last(count: Int, steps: Int, until: LocalDate = today) = (0L until count).associate { until.minusDays(it) to steps }
    private fun sleep(from: Long, to: Long, source: String = watch) = Sleep(from, to, 60, ((to - from) / 60_000).toInt() - 120, 60, 0, 0, source)

    @Test fun stepsComeFromOneAppAndAreNeverAddedUp() {
        val steps = Sources.steps(mapOf(watch to last(30, 8000), phone to last(30, 5000), "old.band" to last(10, 9000, today.minusDays(60))), today)
        assertEquals(8000, steps[today])
        // Before the watch, what there was.
        assertEquals(9000, steps[today.minusDays(65)])
        assertEquals(40, steps.size)
    }

    @Test fun aDayTheWatchDidNotSeeIsTakenFromTheNextApp() {
        val steps = Sources.steps(mapOf(watch to last(30, 8000) - today.minusDays(3), phone to last(30, 5000)), today)
        assertEquals(5000, steps[today.minusDays(3)])
    }

    @Test fun anAppNoLongerInUseDoesNotWin() {
        val rank = Sources.rank(mapOf("com.fitbit.FitbitMobile" to last(400, 1, today.minusDays(90)).keys, phone to last(30, 1).keys), today)
        assertEquals(phone, rank.first())
    }

    @Test fun theOneChosenInSettingsAlwaysWins() {
        assertEquals(phone, Sources.rank(mapOf(watch to last(30, 1).keys, phone to last(2, 1).keys), today, phone).first())
        assertEquals(5000, Sources.steps(mapOf(watch to last(30, 8000), phone to last(30, 5000)), today, phone)[today])
    }

    @Test fun aNightInPiecesIsOneNight() {
        val nights = Sources.nights(listOf(sleep(at(today.minusDays(1), 23), at(today, 3)), sleep(at(today, 3, 40), at(today, 7))), today, zone)
        assertEquals(1, nights.size)
        assertEquals(today, nights[0].day)
        assertEquals(7 * 60 + 20, nights[0].asleep)
        assertEquals("the pause between them is a waking", 1, nights[0].wakings)
        assertEquals(40, nights[0].awake)
    }

    @Test fun whatOverlapsCountsOnce() {
        val whole = sleep(at(today.minusDays(1), 23), at(today, 7))
        val nights = Sources.nights(listOf(whole, sleep(at(today, 1), at(today, 4)), sleep(at(today.minusDays(1), 23, 10), at(today, 7), phone)), today, zone)
        assertEquals(whole.asleep, nights.single().asleep)
    }

    @Test fun aLongSleepByDayIsNotTheNightEither() {
        val night = sleep(at(today, 1, 30), at(today, 5, 30)); val day = sleep(at(today, 11), at(today, 16))
        assertEquals(night.start, Sources.nights(listOf(night, day), today, zone).single().start)
        // Somebody who works nights and nods off a while before leaving.
        val little = Sleep(at(today, 21), at(today, 22, 30), 0, 90, 0, 0, 0, watch); val real = sleep(at(today, 10), at(today, 16))
        assertEquals(real.start, Sources.nights(listOf(little, real), today, zone).single().start)
        assertEquals("with nothing else that day", day.start, Sources.nights(listOf(day), today, zone).single().start)
    }

    @Test fun aNapIsNotTheNight() {
        val nights = Sources.nights(listOf(sleep(at(today, 15), at(today, 17))), today, zone)
        assertTrue(nights.isEmpty())
    }

    @Test fun theSameHourAtTheGymIsOneWorkoutAndKeepsItsSets() {
        val sets = listOf(Exercise("Squat", listOf(SetDone(50.0, 10))))
        val hevy = Workout(at(today, 18), at(today, 19), Kind.GYM, "Legs", sets, "com.hevy")
        val list = Sources.workouts(listOf(
            Workout(at(today, 18, 5), at(today, 19, 10), Kind.GYM, null, emptyList(), watch), hevy, hevy.copy(source = From.HEVY_FILE, exercises = sets + sets),
            Workout(at(today, 20), at(today, 20, 30), Kind.WALK, null, emptyList(), watch),
        ))
        assertEquals(listOf(Kind.GYM, Kind.WALK), list.map { it.kind })
        assertEquals("the one with more sets", 2, list[0].exercises.size)
    }

    @Test fun aReadingReplacesOnlyWhatHealthConnectGave() {
        val from = today.minusDays(35)
        fun w(day: LocalDate, kg: Double, source: String) = WeighIn(at(day, 7), kg, null, source)
        val before = BodyData(
            weights = listOf(w(today.minusDays(90), 85.0, "scale"), w(today.minusDays(20), 82.0, "scale"), w(today.minusDays(10), 81.0, "scale"), w(today.minusDays(9), 80.5, From.HAND), w(today.minusDays(8), 80.4, From.RENPHO_FILE)),
            steps = mapOf(watch to mapOf(today.minusDays(90) to 100, today to 5)),
        )
        // The weigh-in of ten days ago was deleted there and there is a new one today.
        val after = before.with(Fresh(from, weights = listOf(w(today.minusDays(20), 82.0, "scale"), w(today, 80.0, "scale")), steps = mapOf(watch to mapOf(today to 900))), zone)
        assertEquals(listOf(85.0, 82.0, 80.5, 80.4, 80.0), after.weights.map { it.kg })
        assertEquals(mapOf(today.minusDays(90) to 100, today to 900), after.steps[watch])
        // What could not be read is left as it was.
        assertEquals(before.weights, before.with(Fresh(from), zone).weights)
    }

    @Test fun aNightAcrossTheFirstMidnightIsNotLost() {
        val from = today.minusDays(35)
        val night = sleep(at(from.minusDays(1), 23), at(from, 7)); val next = sleep(at(from, 23), at(from.plusDays(1), 7))
        val before = BodyData(sleeps = listOf(night, next))
        assertEquals("only the ones that start later are read again", listOf(night, next), before.with(Fresh(from, sleeps = listOf(next)), zone).sleeps)
        assertEquals("given again, it is not written twice", listOf(night, next), before.with(Fresh(from, sleeps = listOf(night, next)), zone).sleeps)
    }

    @Test fun whatABackupBroughtStaysOnAPhoneThatNeverHadIt() {
        val from = today.minusDays(35)
        fun w(day: LocalDate, kg: Double) = WeighIn(at(day, 7), kg, null, "scale")
        val brought = BodyData(weights = listOf(w(today.minusDays(9), 81.0)), steps = mapOf(watch to mapOf(today.minusDays(9) to 100)), pulse = mapOf(today.minusDays(9) to com.cefit.app.data.DayPulse(50, 60, 90)))
        val fresh = Fresh(from, weights = listOf(w(today.minusDays(9), 81.0), w(today, 80.0)), steps = emptyMap(), pulse = emptyMap())
        val after = brought.with(fresh, zone, kept = today.plusDays(1))
        assertEquals(listOf(81.0, 80.0), after.weights.map { it.kg }); assertEquals(brought.steps, after.steps); assertEquals(brought.pulse, after.pulse)
    }

    @Test fun anEmptiedHealthConnectTakesNothingAway() {
        val from = today.minusDays(35)
        fun w(day: LocalDate, kg: Double, app: String) = WeighIn(at(day, 7), kg, null, app)
        val before = BodyData(
            weights = listOf(w(today.minusDays(9), 81.0, "scale"), w(today.minusDays(3), 80.5, "scale")), sleeps = listOf(sleep(at(today.minusDays(3), 1), at(today.minusDays(3), 7))),
            steps = mapOf(watch to mapOf(today.minusDays(9) to 100)), pulse = mapOf(today.minusDays(9) to com.cefit.app.data.DayPulse(50, 60, 90)),
        )
        assertEquals(before, before.with(Fresh(from, emptyList(), emptyList(), emptyList(), emptyMap(), emptyMap()), zone))
        // It begins again with another scale, or with the same one: what there was stays.
        assertEquals(3, before.with(Fresh(from, weights = listOf(w(today, 80.0, "other"))), zone).weights.size)
        assertEquals(3, before.with(Fresh(from, weights = listOf(w(today, 80.0, "scale"))), zone).weights.size)
    }

    @Test fun nothingFromNothing() {
        assertTrue(Sources.steps(emptyMap(), today).isEmpty())
        assertNull(Sources.nights(emptyList(), today, zone).firstOrNull())
    }
}
