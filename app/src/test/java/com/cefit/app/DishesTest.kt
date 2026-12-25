package com.cefit.app

import com.cefit.app.data.AppSettings
import com.cefit.app.data.Look
import com.cefit.app.data.Meal
import com.cefit.app.data.Recipe
import com.cefit.app.data.See
import com.cefit.app.data.Tag
import com.cefit.app.data.Version
import com.cefit.app.notify.Reminder
import com.cefit.app.think.Dish
import com.cefit.app.think.Dishes
import com.cefit.app.think.Ideas
import com.cefit.app.ui.scaleOf
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DishesTest {
    private val now = 1_800_000_000_000L
    private val day = 24 * 3_600_000L
    private fun meal(name: String, daysAgo: Long, recipe: String? = null, tags: Set<Tag> = emptySet()) = Meal("$name$daysAgo", now - daysAgo * day, name, Look.SOUP, tags = tags, recipe = recipe)
    private val starters = listOf(Dish("Soup", Look.SOUP), Dish("Yogurt", Look.YOGURT, quick = true), Dish("Eggs", Look.EGG, quick = true))

    @Test fun theUsualIsWhatIsEatenMost() {
        val meals = listOf(meal("Rice", 1), meal("rice ", 5, tags = setOf(Tag.VEG)), meal("Lentils", 0), meal("Old thing", 200), meal("Old thing", 201), meal("Old thing", 202))
        val usual = Dishes.usual(meals, starters, now, 4)
        assertEquals(listOf("Rice", "Lentils", "Soup", "Yogurt"), usual.map { it.name })
    }

    @Test fun theStartersGiveWayToOnesOwn() {
        val usual = Dishes.usual(listOf(meal("SOUP", 1, tags = setOf(Tag.VEG))), starters, now, 9)
        assertEquals(listOf("SOUP", "Yogurt", "Eggs"), usual.map { it.name })
        assertEquals(setOf(Tag.VEG), usual[0].tags)
    }

    @Test fun searchFindsAlsoWhatWasEatenLongAgo() {
        val found = Dishes.search("old", listOf(meal("Old thing", 400)), listOf(Recipe("r", "Golden rice", Look.RICE)), starters, now)
        assertEquals(listOf("Old thing", "Golden rice"), found.map { it.name })
        assertTrue(Dishes.search("  ", listOf(meal("Rice", 1)), emptyList(), starters, now).isEmpty())
    }

    @Test fun onADayOfRestFirstWhatIsAlreadyCooked() {
        val recipes = listOf(Recipe("a", "Roast", Look.ROAST), Recipe("b", "Tuna", Look.CHICKPEAS, quick = true), Recipe("c", "Chili", Look.CHILI, left = 2))
        assertEquals(listOf("Chili", "Tuna", "Yogurt"), Dishes.withoutCooking(recipes, starters).map { it.name })
    }

    @Test fun theRecipeOfTheDayIsNotWhatWasJustEaten() {
        val recipes = listOf(Recipe("a", "A", Look.ROAST), Recipe("b", "B", Look.SOUP))
        repeat(5) { i -> assertEquals("b", Dishes.forToday(recipes, listOf(meal("A", 1, "a")), LocalDate.of(2027, 1, 1).plusDays(i.toLong()), now)!!.id) }
        assertEquals(null, Dishes.forToday(emptyList(), emptyList(), LocalDate.of(2027, 1, 1), now))
        // Another one each day.
        val days = (0L..1L).map { Dishes.forToday(recipes, emptyList(), LocalDate.of(2027, 1, 1).plusDays(it), now)!!.id }
        assertEquals(setOf("a", "b"), days.toSet())
    }

    @Test fun oneIdeaAWeekAtTheMost() {
        val monday = LocalDate.of(2027, 1, 4)
        assertEquals(0, Ideas.next(null, null, monday, 10))
        assertEquals(3, Ideas.next(3, monday, monday.plusDays(6), 10))
        assertEquals(4, Ideas.next(3, monday, monday.plusDays(7), 10))
        assertEquals(0, Ideas.next(9, monday, monday.plusDays(30), 10))
    }

    @Test fun theNoticeKeepsQuiet() {
        val zone = ZoneId.of("Europe/Vienna")
        val at = Instant.ofEpochMilli(now)
        val today = at.atZone(zone).toLocalDate()
        assertFalse("off as installed", Reminder.wanted(AppSettings(), emptyList(), at, zone))
        assertTrue(Reminder.wanted(AppSettings(reminder = true), emptyList(), at, zone))
        assertFalse("something is already written", Reminder.wanted(AppSettings(reminder = true), listOf(meal("Rice", 0)), at, zone))
        assertFalse("a day of rest", Reminder.wanted(AppSettings(reminder = true, restDay = today), emptyList(), at, zone))
        assertTrue("only that day", Reminder.wanted(AppSettings(reminder = true, restDay = today.minusDays(1)), emptyList(), at, zone))
        assertEquals(LocalDateTime.of(2027, 1, 5, 21, 0), Reminder.next(LocalDateTime.of(2027, 1, 4, 21, 0), 21 * 60))
        assertEquals(LocalDateTime.of(2027, 1, 4, 21, 0), Reminder.next(LocalDateTime.of(2027, 1, 4, 20, 59), 21 * 60))
    }

    /** As installed: the calm version and no number of food or weight. The calories of the exercise do show: César asked for them (25-dic-2026). */
    @Test fun asInstalledThereAreNoNumbers() {
        val s = AppSettings()
        assertEquals(Version.CALM, s.version)
        assertEquals(setOf(See.WEIGHT_WAY, See.PLATE_TAGS, See.EXERCISE_KCAL), s.see)
        assertFalse(s.goalOn); assertFalse(s.reminder)
        assertEquals(listOf(null, null, null), listOf(s.dayKcal, s.dayProtein, s.weekGym))
        See.entries.forEach { assertTrue("with numbers, all of them", s.copy(version = Version.NUMBERS).shows(it)) }
    }

    @Test fun theGraphHasRoundLines() {
        assertEquals(listOf(78.0, 80.0, 82.0), scaleOf(listOf(79.6, 80.4), 3.0).let { listOf(it.first(), 80.0, it.last()) })
        listOf(listOf(50.0), listOf(20.0, 95.0), listOf(80.0, 80.1), listOf(61.0, 140.0)).forEach { v ->
            val lines = scaleOf(v, 3.0)
            assertTrue("$lines", lines.size in 3..6 && lines.first() <= v.min() && lines.last() >= v.max())
        }
    }
}
