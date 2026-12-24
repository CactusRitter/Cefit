package com.cefit.app

import com.cefit.app.data.WeighIn
import com.cefit.app.think.DayWeight
import com.cefit.app.think.Way
import com.cefit.app.think.Weights
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Invented weights, never anybody's. */
class WeightsTest {
    private val today = LocalDate.of(2027, 3, 1)
    private val zone = ZoneId.of("Europe/Vienna")

    /** [count] days up to today, starting at [from] and changing [perWeek] kilos a week, with the ups and downs of any scale. */
    private fun days(count: Int, from: Double, perWeek: Double, noise: Double = 0.4, until: LocalDate = today, seed: Int = 7): List<DayWeight> {
        val random = Random(seed)
        return List(count) { i -> DayWeight(until.minusDays(count - 1L - i), from + perWeek * i / 7 + (random.nextDouble() - 0.5) * 2 * noise, null, 0, "scale") }
    }

    private fun at(day: LocalDate, hour: Int, kg: Double, fat: Double? = null, source: String = "scale") = WeighIn(day.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli(), kg, fat, source)

    @Test fun goesDownInWords() {
        assertEquals(Way.DOWN, Weights.way(days(28, 80.0, -0.6), today))
        assertEquals(Way.DOWN_SLOW, Weights.way(days(28, 80.0, -0.25), today))
        assertEquals(Way.STEADY, Weights.way(days(28, 80.0, 0.0), today))
        assertEquals(Way.UP_SLOW, Weights.way(days(28, 80.0, 0.25), today))
        assertEquals(Way.UP, Weights.way(days(28, 80.0, 0.6), today))
    }

    @Test fun oneOddDayDoesNotChangeTheWay() {
        listOf(-0.6, -0.25, 0.0, 0.25, 0.6).forEach { perWeek ->
            val days = days(28, 80.0, perWeek)
            listOf(-2.5, 2.5).forEach { jump -> assertEquals(Weights.way(days, today), Weights.way(days.dropLast(1) + days.last().copy(kg = days.last().kg + jump), today)) }
        }
    }

    @Test fun saysNothingWithTooLittle() {
        assertNull(Weights.way(emptyList(), today))
        assertNull(Weights.way(days(4, 80.0, -0.5), today))
        // Six weigh-ins, but all in one week.
        assertNull(Weights.way(days(6, 80.0, -0.5), today))
        // The last one is of a month ago: that is not where the weight is going now.
        assertNull(Weights.way(days(60, 80.0, -0.5, until = today.minusDays(20)), today))
    }

    @Test fun aWeekUpOnTheWayDownIsExplained() {
        val down = days(28, 80.0, -0.5, noise = 0.1)
        assertFalse(Weights.weekWentUp(down, today))
        val up = down.map { if (it.day > today.minusDays(7)) it.copy(kg = it.kg + 1.2) else it }
        assertTrue(Weights.weekWentUp(up, today))
        assertTrue(Weights.change(up, today)!! > 0)
    }

    @Test fun oneWeighInADayAndTheFirstOfTheMorning() {
        val list = listOf(at(today, 21, 81.4), at(today, 7, 80.0, 25.0), at(today, 7, 80.0, 25.0, "file"), at(today.minusDays(1), 20, 80.9))
        val daily = Weights.daily(list, zone)
        assertEquals(listOf(80.9, 80.0), daily.map { it.kg })
        assertEquals(25.0, daily.last().fat!!, 0.0)
    }

    @Test fun somebodyElseOnTheScaleIsLeftOut() {
        val mine = (0L..9L).map { at(today.minusDays(it), 7, 80.0 + it * 0.1) }
        val guest = at(today.minusDays(3), 6, 58.0)
        val daily = Weights.daily(mine.filterNot { it.at == mine[3].at } + guest, zone)
        assertEquals(9, daily.size)
        assertTrue(daily.none { it.kg < 70 })
    }

    @Test fun aRealFallIsNotTakenForSomebodyElse() {
        val year = days(365, 100.0, -0.4).map { at(it.day, 7, it.kg) }
        assertEquals(365, Weights.daily(year, zone).size)
    }

    @Test fun theRibbonIsQuietWhenTheMonthIs() {
        val quiet = Weights.ribbon(days(28, 80.0, 0.0, noise = 0.2), today.minusDays(27), today)
        assertTrue(quiet.max() - quiet.min() < 0.25)
        val down = Weights.ribbon(days(56, 90.0, -0.8), today.minusDays(55), today)
        assertTrue("goes down on the screen", down.last() - down.first() > 0.8)
        assertTrue(down.all { it in 0f..1f })
        assertTrue(Weights.ribbon(days(1, 80.0, 0.0), today.minusDays(27), today).isEmpty())
    }

    @Test fun theRibbonCrossesAGap() {
        val days = days(60, 90.0, -0.5).filter { it.day !in today.minusDays(40)..today.minusDays(12) }
        val ribbon = Weights.ribbon(days, today.minusDays(59), today)
        assertEquals(24, ribbon.size)
        assertTrue(ribbon.none { it.isNaN() })
    }

    @Test fun tellsATimeThatWentWellAlthoughItWentUpManyDays() {
        val old = days(70, 90.0, -0.9, noise = 0.6, until = today.minusDays(100))
        val story = Weights.lossStory(old + days(28, 82.0, 0.2), today)!!
        assertTrue(story.kilos in 6.0..11.0)
        assertTrue(story.ups in 15..45)
        assertEquals(story.rose.size, story.rose.count { it } + story.rose.count { !it })
        assertTrue(story.to <= today.minusDays(14))
    }

    /** With no history there is no example: nobody is told somebody else's. */
    @Test fun withoutHistoryThereIsNoStory() {
        assertNull(Weights.lossStory(days(28, 82.0, 0.2), today))
        assertNull(Weights.steadyStory(days(28, 82.0, 0.0), today))
        assertNull(Weights.lossStory(days(200, 82.0, 0.0), today))
        assertFalse(Weights.hasLost(days(200, 82.0, 0.0), today))
    }

    @Test fun tellsATimeHoldingSteady() {
        val before = days(90, 80.0, 0.0, until = today.minusDays(60))
        val story = Weights.steadyStory(before + days(28, 78.0, -0.3), today)!!
        assertEquals(3, story.months)
        assertTrue(Weights.hasLost(days(60, 90.0, -1.0, until = today.minusDays(60)) + days(28, 81.0, 0.0), today))
        assertNotNull(story)
    }
}
