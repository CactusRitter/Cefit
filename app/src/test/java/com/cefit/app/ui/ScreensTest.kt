package com.cefit.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.ce.kit.ui.theme.CeTheme
import com.cefit.app.CefitApp
import com.cefit.app.R
import com.cefit.app.data.BodyData
import com.cefit.app.data.BodyView
import com.cefit.app.data.DayPulse
import com.cefit.app.data.Effort
import com.cefit.app.data.Exercise
import com.cefit.app.data.From
import com.cefit.app.data.Kind
import com.cefit.app.data.Look
import com.cefit.app.data.Meal
import com.cefit.app.data.Plan
import com.cefit.app.data.Recipe
import com.cefit.app.data.SetDone
import com.cefit.app.data.ShopItem
import com.cefit.app.data.Sleep
import com.cefit.app.data.Tag
import com.cefit.app.data.Version
import com.cefit.app.data.Waist
import com.cefit.app.data.WeighIn
import com.cefit.app.data.Workout
import com.cefit.app.health.SyncState
import com.cefit.app.hevy.HevyState
import com.cefit.app.share.Role
import com.cefit.app.share.ShareState
import com.cefit.app.widget.widgetLines
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Every screen, opened for real: with nothing yet, with months of data, in both versions and in the three languages. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensTest {
    @get:Rule val rule = createComposeRule()
    private val app: CefitApp = ApplicationProvider.getApplicationContext()
    private val zone = ZoneId.systemDefault()
    private val today = LocalDate.now()
    private fun at(day: LocalDate, minutes: Int) = day.atStartOfDay(zone).toInstant().toEpochMilli() + minutes * 60_000L

    private val gym = at(today, 5)
    private val recipe = Recipe("r", "Stew", Look.CHILI, 40, 4, "500 g beans\n2 onions\nsalt", "Chop the onions\nCook 20 minutes", setOf(Tag.VEG), 400, 20, left = 2, made = listOf(today.minusDays(9)), note = "Better the next day")
    private val body = BodyData(
        weights = (0L..90L).map { WeighIn(at(today.minusDays(it), 420), 80 + it * 0.02, 22.0, From.HAND) }.reversed(),
        sleeps = (0L..100L).map { Sleep(at(today.minusDays(it), -40), at(today.minusDays(it), 400 + (it % 7).toInt() * 9), 80, 240, 90, 15, 2, "w") },
        workouts = (0L..60L step 3).flatMap {
            listOf(
                Workout(at(today.minusDays(it), 5), at(today.minusDays(it), 65), Kind.GYM, "Push", listOf(Exercise("Bench Press", List(4) { SetDone(50.0, 10) }), Exercise("Squat", List(3) { SetDone(60.0, 8) })), "com.hevy"),
                Workout(at(today.minusDays(it + 1), 600), at(today.minusDays(it + 1), 630), Kind.entries[(it % 9).toInt()], null, emptyList(), "w"),
            )
        }.sortedBy { it.start },
        steps = mapOf("w" to (0L..100L).associate { today.minusDays(it) to 4000 + (it * 137 % 7000).toInt() }), pulse = (0L..100L).associate { today.minusDays(it) to DayPulse(50, 68, 130) },
        nightPulse = (0L..100L).associate { today.minusDays(it) to 54 }, waists = listOf(Waist(today.minusDays(40), 92.0), Waist(today.minusDays(3), 90.0)),
        efforts = mapOf(gym to Effort(List(60) { 90 + it }, 155, 60)),
    )
    private val meals = listOf(Meal("1", at(today, 1), "Soup", Look.SOUP, null, setOf(Tag.VEG), 300, 12, "r"), Meal("2", at(today.minusDays(2), 800), "Bread", Look.BREAD))

    private var now by mutableStateOf(now(false, Version.CALM))
    private var asked by mutableStateOf<Asked?>(null)
    private var route by mutableStateOf<String?>(null)

    private fun now(full: Boolean, version: Version, reads: Boolean = false, noted: Boolean = full): Now {
        app.settings.setVersion(version); app.settings.setName(if (full) "Alex" else ""); app.settings.setBorn(if (full) LocalDate.of(1990, 5, 2) else null)
        return Now(
            app, app.settings.state.value, BodyView(if (full) body else BodyData(), today, emptyMap()), if (noted) meals else emptyList(), if (full) listOf(recipe) else emptyList(),
            if (full) Plan(mapOf(today to "r"), listOf(ShopItem("s", "2 leeks"))) else Plan(), SyncState(allowed = if (full) 6 else 0, lastAt = 1), HevyState(), if (reads) ShareState(role = Role.READS) else ShareState(),
        )
    }

    private fun show() {
        // Some of what moves never stops (a glow, a wave): the clock goes by hand.
        rule.mainClock.autoAdvance = false
        rule.setContent { CeTheme(now.settings) { val r = route; if (r != null) SettingsScreen(now, r) { route = null } else MainScreen(now, asked, { asked = null }) { route = it ?: SettingsRoute.MAIN } } }
        settle()
    }

    private fun settle() { repeat(4) { rule.mainClock.advanceTimeBy(500); rule.waitForIdle() } }

    private fun sees(text: String) = assertTrue("«$text»", rule.onAllNodes(hasText(text, substring = true), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty())

    private val pages = listOf("weight", "scale", "sleep", "pulse", "waist", "day:$today", "workout:$gym", "recipe:r", "cook:r", "plan", "review")
    private val routes = with(SettingsRoute) { listOf(MAIN, APPEARANCE, PROFILE, VERSION, SEE, DATA, SHARE, UPDATES, BACKUP, DIAGNOSTICS) }

    /** Each tab, each page over them and each page of Settings, one after the other. */
    private fun walk(full: Boolean) {
        Tab.entries.forEach { tab -> asked = Asked.Go(tab); settle(); sees(app.getString(tab.title)) }
        // The pages of the body have no door until there is something in them.
        val back = app.getString(R.string.back)
        fun backs() = rule.onAllNodes(hasContentDescription(back)).fetchSemanticsNodes().size
        (if (full) pages else listOf("plan", "review")).forEach { page ->
            asked = Asked.Page(page); settle(); assertTrue("$page did not open", backs() > 0)
            asked = Asked.Go(Tab.TODAY); settle(); assertEquals("$page did not close", 0, backs())
        }
        routes.zip(listOf(R.string.settings, R.string.appearance, R.string.profile_title, R.string.version_title, R.string.see_title, R.string.data_title, R.string.share_title, R.string.settings_section_updates, R.string.backup, R.string.settings_section_diagnostics))
            // Settings keeps the page it was opened on: out and in again.
            .forEach { (page, title) -> route = page; settle(); sees(app.getString(title)); assertTrue("$page did not open", backs() > 0); route = null; settle() }
        route = null; settle()
    }

    @Test fun withNothingYet() { show(); Version.entries.forEach { now = now(false, it); settle(); walk(false) } }

    @Test fun calm() { now = now(true, Version.CALM); show(); walk(true) }

    @Test fun withNumbers() { now = now(true, Version.NUMBERS); show(); walk(true) }

    @Test fun onADeviceThatOnlyShows() { now = now(true, Version.CALM, reads = true); show(); walk(true) }

    @Test @Config(qualifiers = "es-rES-w360dp-h640dp-xhdpi") fun inSpanishSmallAndWithBigText() { RuntimeEnvironment.setFontScale(1.5f); now = now(true, Version.NUMBERS); show(); walk(true) }

    @Test @Config(qualifiers = "de-rDE-w1280dp-h800dp-land-hdpi") fun inGermanOnATablet() { now = now(true, Version.CALM); show(); walk(true) }

    /** What the session page says of calories that cannot be, and what a session of others is worth. */
    @Test fun aSessionTellsWhereItsCaloriesComeFrom() {
        now = now(true, Version.CALM); show(); asked = Asked.Page("workout:$gym"); settle()
        sees(app.getString(R.string.session_kcal_own)); sees("Bench Press"); sees(app.getString(R.string.zone_strong))
    }

    @Test fun nothingNotedIsNotZero() {
        now = now(true, Version.NUMBERS, noted = false); show(); sees(app.getString(R.string.tab_food))
        val zero = app.getString(R.string.kcal, "0")
        assertEquals(0, rule.onAllNodes(hasText(zero)).fetchSemanticsNodes().size)
    }

    @Test fun theNoticeOfCaloriesGoesForGood() {
        now = now(true, Version.CALM); show(); asked = Asked.Go(Tab.ACTIVITY); settle()
        sees(app.getString(R.string.calories_allow_title))
        val later = rule.onAllNodes(hasText(app.getString(R.string.welcome_later))).fetchSemanticsNodes().first()
        rule.runOnUiThread { later.config[SemanticsActions.OnClick].action!!.invoke() }
        assertTrue(app.settings.state.value.caloriesLater)
        now = now(true, Version.CALM); settle()
        assertEquals(0, rule.onAllNodes(hasText(app.getString(R.string.calories_allow_title))).fetchSemanticsNodes().size)
    }

    /** The home screen is seen by whoever is near: what was done, and never a weight. */
    @Test fun theWidgetSaysOnlyWhatThereIs() {
        val lines = widgetLines(app, BodyView(body, today, emptyMap()), meals)
        assertEquals(listOf("Push", null), listOf(lines.first().second, lines.last().second)); assertEquals("Soup", lines.last().first); assertEquals(3, lines.size)
        assertTrue(widgetLines(app, BodyView(BodyData(), today, emptyMap()), emptyList()).isEmpty())
    }
}
