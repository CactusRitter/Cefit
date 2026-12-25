package com.cefit.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.CeHeader
import com.ce.kit.ui.CeHeaderTitle
import com.ce.kit.ui.CeLeaving
import com.ce.kit.ui.CeOverlay
import com.ce.kit.ui.CeUnderHeader
import com.ce.kit.ui.DrawerRow
import com.ce.kit.ui.DrawerSettingsButton
import com.ce.kit.ui.GlassDrawerSheet
import com.ce.kit.ui.SnackHost
import com.ce.kit.ui.glass.GlassBackground
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.GlassLayers
import com.ce.kit.ui.glass.LocalHazeState
import com.ce.kit.ui.glass.PillTab
import com.ce.kit.ui.glass.SlidingPill
import com.ce.kit.ui.glass.glassSpring
import com.cefit.app.CefitApp
import com.cefit.app.R
import com.cefit.app.data.AppSettings
import com.cefit.app.data.BodyView
import com.cefit.app.data.Meal
import com.cefit.app.data.Plan
import com.cefit.app.data.Recipe
import com.cefit.app.health.SyncState
import com.cefit.app.hevy.HevyState
import com.cefit.app.share.Role
import com.cefit.app.share.ShareState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import java.time.LocalDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Everything the screens show, as it is now. */
class Now(
    val app: CefitApp, val settings: AppSettings, val body: BodyView, val meals: List<Meal>, val recipes: List<Recipe>, val plan: Plan, val sync: SyncState, val hevy: HevyState,
    val share: ShareState = ShareState(),
) {
    /** This device only shows what another one writes: nothing that would write is offered. */
    val reads: Boolean get() = share.role == Role.READS
    val today: LocalDate get() = body.today
}

enum class Tab(val title: Int) {
    TODAY(R.string.tab_today), FOOD(R.string.tab_food), RECIPES(R.string.tab_recipes), ACTIVITY(R.string.tab_activity), BODY(R.string.tab_body);

    val icon: ImageVector get() = when (this) { TODAY -> HomeIcon; FOOD -> FoodIcon; RECIPES -> BookIcon; ACTIVITY -> PulseIcon; BODY -> ScaleIcon }
}

/** How many pages can be one over another: the plan, a recipe of it, and cooking it. */
private const val DEEPEST = 3

/** Where the screens open things: a page over everything ("sleep", "recipe:id"…), another one over it, a sheet, another tab or a page of Settings. */
@Stable
class Nav(private val pages: MutableState<List<String>>, private val sheet: MutableState<(@Composable () -> Unit)?>, private val tab: MutableState<Tab>, val settings: (String?) -> Unit) {
    fun open(name: String) { if (pages.value.lastOrNull() != name) pages.value = (pages.value + name).takeLast(DEEPEST) }
    /** In place of the page that is open: there is no way back to it. */
    fun turnInto(name: String) { pages.value = pages.value.dropLast(1) + name }
    /** Closes the page on top; [from] is the one that asks, so that one already leaving does not close the next. */
    fun back(from: String? = null) { if (from == null || pages.value.lastOrNull() == from) pages.value = pages.value.dropLast(1) }
    fun sheet(content: @Composable (close: () -> Unit) -> Unit) { sheet.value = { content { sheet.value = null } } }
    fun go(to: Tab) { pages.value = emptyList(); tab.value = to }
}

/** Something asked for from outside the app: the daily notice, the kitchen timer or a recipe shared from the browser. */
sealed interface Asked {
    data object Log : Asked
    data class Cook(val recipe: String) : Asked
    data object Arrival : Asked
    data class Page(val name: String) : Asked
    data class Go(val tab: Tab) : Asked
}

/** What the screens show right now, for a sheet that stays open while something changes under it. */
val LocalNow = staticCompositionLocalOf<Now> { error("no data") }

/** Whether the tab has something under the header, which then blurs it. */
private val LocalScrolled = staticCompositionLocalOf<MutableState<Boolean>?> { null }

@Composable
fun TellScrolled(state: ScrollableState) {
    val told = LocalScrolled.current ?: return
    LaunchedEffect(state) { snapshotFlow { state.canScrollBackward }.collect { told.value = it } }
}

@Composable
fun MainScreen(c: Now, asked: Asked?, onAnswered: () -> Unit, onSettings: (String?) -> Unit) {
    val tab = rememberSaveable { mutableStateOf(Tab.TODAY) }
    val pages = rememberSaveable { mutableStateOf(emptyList<String>()) }
    val sheet = remember { mutableStateOf<(@Composable () -> Unit)?>(null) }
    val nav = remember { Nav(pages, sheet, tab, onSettings) }
    // How many weeks back the Food tab is looking.
    val week = rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(asked) {
        when (asked) {
            Asked.Log -> if (!c.reads) nav.sheet { close -> LogSheet(close) }
            // Already cooking it, the notice only brings Cefit to the front.
            is Asked.Cook -> if (pages.value.none { it.startsWith("cook:${asked.recipe}") }) nav.open("cook:${asked.recipe}")
            is Asked.Page -> nav.open(asked.name)
            is Asked.Go -> nav.go(asked.tab)
            Asked.Arrival -> if (!c.reads) nav.open("web") else nav.settings(SettingsRoute.SHARE)
            null -> return@LaunchedEffect
        }
        onAnswered()
    }

    val haze = rememberHazeState()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    CompositionLocalProvider(LocalHazeState provides haze, LocalNow provides c) {
        ModalNavigationDrawer(
            drawerState = drawer,
            // The menu opens only with its ☰ button, never with a swipe (the same in every Ce app); a swipe still closes it.
            gesturesEnabled = drawer.isOpen,
            drawerContent = {
                val close: () -> Unit = { scope.launch { drawer.close() } }
                GlassDrawerSheet(close) {
                    DrawerSettingsButton(stringResource(R.string.settings)) { close(); onSettings(null) }
                    val revealed = drawer.targetValue == DrawerValue.Open
                    Tab.entries.forEachIndexed { i, place ->
                        DrawerRow(place.icon, stringResource(place.title), tab.value == place, { tab.value = place; close() }, revealed = revealed, delayMillis = (i + 1) * 22)
                    }
                    DrawerRow(PlanIcon, stringResource(R.string.plan_title), false, { close(); nav.open("plan") }, revealed = revealed, delayMillis = 6 * 22)
                    DrawerRow(HeartIcon, stringResource(R.string.review_title), false, { close(); nav.open("review") }, revealed = revealed, delayMillis = 7 * 22)
                    DrawerRow(PersonIcon, stringResource(R.string.profile_title), false, { close(); onSettings(SettingsRoute.PROFILE) }, revealed = revealed, delayMillis = 8 * 22)
                }
            },
            scrimColor = MaterialTheme.colorScheme.scrim.copy(alpha = 0.3f),
        ) {
            SnackHost(Modifier.fillMaxSize(), bottomPadding = 100.dp) {
                // The background and the content are what the floating glass blurs (siblings, never ancestors).
                GlassBackground(Modifier.hazeSource(haze, zIndex = GlassLayers.BACKGROUND)) {}
                val scrolled = remember { mutableStateOf(false) }
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))) {
                    CeUnderHeader(scrolled.value, hazeState = haze, header = {
                        CeHeader(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            start = { GlassIconButton(Icons.Filled.Menu, stringResource(R.string.menu_open), { scope.launch { drawer.open() } }, hazeState = haze) },
                            title = { CeHeaderTitle(stringResource(tab.value.title), subtitle(c, tab.value, week.value)) },
                            end = { if (!c.reads) addFor(tab.value, nav)?.let { (label, add) -> GlassIconButton(Icons.Filled.Add, stringResource(label), add, hazeState = haze) } },
                        )
                    }) { top ->
                        // Pull down to read Health Connect again (there is no refresh button).
                        var refreshing by remember { mutableStateOf(false) }
                        val pull = rememberPullToRefreshState()
                        PullToRefreshBox(
                            isRefreshing = refreshing,
                            onRefresh = { scope.launch { refreshing = true; c.app.refresh(); delay(500); refreshing = false } },
                            modifier = Modifier.fillMaxSize(),
                            state = pull,
                            // It comes out from under the header, not from behind the clock.
                            indicator = { PullToRefreshDefaults.Indicator(pull, refreshing, Modifier.align(Alignment.TopCenter).padding(top = top)) },
                        ) {
                            CompositionLocalProvider(LocalScrolled provides scrolled) {
                                AnimatedContent(tab.value, Modifier.fillMaxSize(), transitionSpec = { fadeIn(glassSpring()) togetherWith fadeOut(glassSpring()) }, label = "tab") { shown ->
                                    when (shown) {
                                        Tab.TODAY -> TodayTab(c, nav, top)
                                        Tab.FOOD -> FoodTab(c, nav, top, week)
                                        Tab.RECIPES -> RecipesTab(c, nav, top)
                                        Tab.ACTIVITY -> ActivityTab(c, nav, top)
                                        Tab.BODY -> BodyTab(c, nav, top)
                                    }
                                }
                            }
                        }
                    }
                    SlidingPill(
                        items = Tab.entries.toList(), selected = tab.value, onSelect = { tab.value = it }, context = Unit,
                        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
                        height = 66.dp, highlightHeight = 56.dp,
                    ) { item, state, track ->
                        PillTab(item.icon, stringResource(item.title), if (state.dragging) state.hovered else state.selected, { tab.value = item }, width = 66.dp, showBackground = false, modifier = track)
                    }
                }
                for (level in 0 until DEEPEST) CeOverlay(pages.value.getOrNull(level), Modifier.fillMaxSize()) { name -> PageFor(c, nav, name) }
                CeLeaving(sheet.value) { it() }
            }
        }
    }
}

@Composable
private fun PageFor(c: Now, nav: Nav, name: String) {
    BackHandler { nav.back(name) }
    val id = name.substringAfter(':', "")
    when (name.substringBefore(':')) {
        "weight" -> WeightPage(c, nav)
        "scale" -> ScalePage(c, nav)
        "sleep" -> SleepPage(c, nav)
        "pulse" -> PulsePage(c, nav)
        "waist" -> WaistPage(c, nav)
        "day" -> DayPage(c, nav, LocalDate.parse(id))
        "workout" -> WorkoutPage(c, nav, id.toLongOrNull() ?: 0)
        "recipe" -> RecipePage(c, nav, id)
        "cook" -> CookPage(c, nav, id.substringBefore(':'), id.substringAfter(':', "").toIntOrNull())
        "web" -> WebRecipePage(c, nav)
        "plan" -> PlanPage(c, nav)
        "review" -> ReviewPage(c, nav)
    }
}

@Composable
private fun subtitle(c: Now, tab: Tab, week: Int): String? {
    val say = rememberSay()
    return when (tab) {
        Tab.TODAY -> say.longDay(c.today)
        Tab.FOOD -> weekName(c.today, week, say)
        Tab.RECIPES -> null
        Tab.ACTIVITY -> c.body.workouts.lastOrNull()?.let { say.app(it.source) + " · " + say.near(it.start.day(), c.today) }
        Tab.BODY -> c.body.weights.lastOrNull()?.takeIf { !c.settings.weightRests(c.today) }?.let { say.app(it.source) + " · " + say.near(it.day, c.today) }
    }
}

private fun addFor(tab: Tab, nav: Nav): Pair<Int, () -> Unit>? = when (tab) {
    Tab.TODAY, Tab.FOOD -> R.string.log_title to { nav.sheet { close -> LogSheet(close) } }
    Tab.RECIPES -> R.string.recipe_new to { nav.sheet { close -> RecipeSheet(null, close) } }
    Tab.BODY -> R.string.body_add to { nav.sheet { close -> BodyAddDialog(nav, close) } }
    Tab.ACTIVITY -> null
}
