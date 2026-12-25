package com.cefit.app.ui

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ce.kit.backup.AutoBackup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.SegmentedControl
import com.ce.kit.ui.TextAction
import com.ce.kit.ui.WelcomeCard
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.GlassProgressBar
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.update.UpdateBanner
import com.cefit.app.R
import com.cefit.app.data.Kind
import com.cefit.app.data.Meal
import com.cefit.app.data.See
import com.cefit.app.data.Version
import com.cefit.app.data.Workout
import com.cefit.app.think.Dishes
import com.cefit.app.think.Weights
import com.cefit.app.think.dish
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields

fun weekStart(day: LocalDate, say: Say): LocalDate = day.with(TemporalAdjusters.previousOrSame(WeekFields.of(say.locale).firstDayOfWeek ?: DayOfWeek.MONDAY))

/** "Today": what there already is, never what is missing. An empty part does not show, nor is it mentioned. */
@Composable
fun TodayTab(c: Now, nav: Nav, top: Dp) {
    val resting = c.settings.resting(c.today)
    val weightRests = c.settings.weightRests(c.today)
    val starters = rememberStarters()
    val say = rememberSay()
    val wentUp = remember(c.body.weights, c.today) { Weights.weekWentUp(c.body.weights, c.today) }
    val done = doneToday(c, nav, say)
    val review = reviewReady(c, say)
    val maybe = maybe(c, nav)
    val copies by AutoBackup.state.collectAsStateWithLifecycle()
    Cards(top) {
        card("update", wide = true) { UpdateBanner() }
        card("hello", wide = true) { Hello(c, nav) }
        card("version", wide = true) { VersionSwitch(c) }
        if (!c.reads && !c.sync.connected && !c.settings.welcomed && c.body.raw.isEmpty) card("welcome") { Welcome(c, nav) }
        if (!c.reads && !resting && !copies.on && !c.settings.backupLater && !(c.body.raw.isEmpty && c.meals.isEmpty() && c.recipes.isEmpty())) card("keep") { KeepSafe(c, nav) }
        if (resting) {
            card("rest") {
                GlassCard(padding = PaddingValues(horizontal = 20.dp, vertical = 20.dp)) {
                    Text(stringResource(R.string.rest_title), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    Quiet(stringResource(R.string.rest_body), Modifier.padding(top = 8.dp))
                }
            }
            card("easy") {
                Titled(stringResource(R.string.rest_dinners)) {
                    RowsCard(Dishes.withoutCooking(c.recipes, starters)) { dish ->
                        val left = c.recipes.firstOrNull { it.id == dish.recipe }?.left ?: 0
                        val below = if (left > 0) pluralStringResource(R.plurals.recipe_left, left, left) else stringResource(R.string.rest_quick)
                        Line(dish.name, below, if (c.reads) null else ({ nav.sheet { close -> LogSheet(close, dish) } })) { PlateView(dish.look, 46.dp) }
                    }
                }
            }
            card("sleep_early") { GlassCard(padding = PaddingValues(vertical = 4.dp)) { Line(stringResource(R.string.rest_bed), stringResource(R.string.rest_bed_body)) { Bubble(MoonIcon) } } }
            if (!c.reads) card("undo") { WideAction(stringResource(R.string.rest_undo)) { c.app.settings.rest(null) } }
            return@Cards
        }
        if (review) card("review") { ReviewDoor(nav) }
        if (!weightRests && c.body.weights.isNotEmpty() && c.settings.shows(See.WEIGHT_WAY)) {
            card("weight") { WeightCard(c, nav) }
            if (wentUp) card("went_up") { WentUpLine(nav) }
        }
        if (c.settings.numbers) {
            card("food") { FoodNumbers(c, nav, say) }
            card("amounts") { Amounts(c, nav, say) }
        }
        if (done.isNotEmpty()) card("done") { DoneToday(done) }
        // Before the suggestions: whoever arrives tired must not have to look for it.
        if (!c.reads) card("nothing") { WideAction(stringResource(R.string.rest_ask)) { c.app.settings.rest(c.today) } }
        if (maybe.isNotEmpty()) card("maybe") { Titled(stringResource(R.string.maybe_title)) { RowsCard(maybe) { it() } } }
    }
}

/** The two ways of seeing the same data, at the top of "Today". */
@Composable
fun VersionSwitch(c: Now) = SegmentedControl(
    listOf(stringResource(R.string.version_calm), stringResource(R.string.version_numbers)), c.settings.version.ordinal,
    { c.app.settings.setVersion(Version.entries[it]) }, Modifier.fillMaxWidth().glass(CircleShape, GlassKind.Card),
)

/** An action as wide as a card, for what changes the whole screen. */
@Composable
fun WideAction(text: String, onClick: () -> Unit) = GlassCard(onClick = onClick) {
    Text(text, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
}

@Composable
private fun Welcome(c: Now, nav: Nav) = WelcomeCard(
    stringResource(R.string.welcome_title), stringResource(R.string.welcome_body),
    icon = { Icon(HeartIcon, null, tint = MaterialTheme.colorScheme.primary) },
) {
    AccentButton(stringResource(R.string.welcome_connect), { nav.settings(SettingsRoute.DATA) })
    TextAction(stringResource(R.string.welcome_later), c.app.settings::welcomed)
}

/** Everything lives on this device: said once, with the way to keep a copy elsewhere. */
@Composable
private fun KeepSafe(c: Now, nav: Nav) = WelcomeCard(
    stringResource(R.string.keep_title), stringResource(R.string.keep_body),
    icon = { Icon(HeartIcon, null, tint = MaterialTheme.colorScheme.primary) },
) {
    AccentButton(stringResource(R.string.keep_choose), { nav.settings(SettingsRoute.BACKUP) })
    TextAction(stringResource(R.string.welcome_later), c.app.settings::backupLater)
}

/** What was eaten today, in numbers. The amount of the day is only there if the person wrote one. */
@Composable
private fun FoodNumbers(c: Now, nav: Nav, say: Say) {
    val today = c.meals.filter { it.at.day() == c.today }
    // Nothing noted is not "0 kcal": then there is only the way to note it.
    if (today.isNotEmpty() || !c.reads) GlassCard { FoodAmounts(today, c, nav, say) }
}

@Composable
private fun FoodAmounts(today: List<Meal>, c: Now, nav: Nav, say: Say) {
    val kcal = today.sumOf { it.kcal ?: 0 }
    val protein = today.sumOf { it.protein ?: 0 }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.tab_food), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if (!c.reads) TextAction(stringResource(R.string.log_add), { nav.sheet { close -> LogSheet(close) } })
    }
    if (today.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (today.any { it.kcal != null }) Amount(kcal, c.settings.dayKcal, { stringResource(R.string.kcal, say.whole(it)) }) { stringResource(R.string.kcal_of, say.whole(kcal), say.whole(it)) }
        if (today.any { it.protein != null }) Amount(protein, c.settings.dayProtein, { stringResource(R.string.protein_grams, say.whole(it)) }) { stringResource(R.string.protein_of, say.whole(protein), say.whole(it)) }
        if (today.any { it.kcal == null }) Text(stringResource(R.string.kcal_only_known), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Amount(now: Int, whole: Int?, alone: @Composable (Int) -> String, of: @Composable (Int) -> String) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(if (whole == null) alone(now) else of(whole), style = MaterialTheme.typography.bodyMedium)
    if (whole != null) GlassProgressBar(now / whole.toFloat())
}

/** Gym, sleep and steps, side by side. */
@Composable
private fun Amounts(c: Now, nav: Nav, say: Say) = Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
    val gym = c.body.gym.count { it.start.day() >= weekStart(c.today, say) }
    val night = c.body.nights.lastOrNull()?.takeIf { it.day == c.today }
    val steps = c.body.steps[c.today]
    StatRow {
        Stat(c.settings.weekGym?.let { stringResource(R.string.count_of, gym, it) } ?: say.whole(gym), stringResource(R.string.gym_this_week), Modifier.weight(1f).fillMaxHeight(), GymIcon) { nav.go(Tab.ACTIVITY) }
        if (night != null) Stat(say.length(night.asleep), stringResource(R.string.night_last), Modifier.weight(1f).fillMaxHeight(), MoonIcon) { nav.open("sleep") }
        else if (steps != null) Stat(say.whole(steps), stringResource(R.string.steps_today), Modifier.weight(1f).fillMaxHeight(), MoveIcon)
    }
    if (night != null && steps != null) Stat(say.whole(steps), stringResource(R.string.steps_today), icon = MoveIcon)
}

private class Done(val title: String, val below: String?, val icon: ImageVector?, val open: (() -> Unit)?, val plate: (@Composable () -> Unit)? = null)

@Composable
fun kindIcon(kind: Kind): ImageVector = if (kind == Kind.GYM) GymIcon else MoveIcon

@Composable
fun kindDone(kind: Kind, length: String): String = stringResource(kindName(kind), length)

/** "A walk, 30 min": the words of each kind of exercise, which take how long it was. */
fun kindName(kind: Kind): Int = when (kind) {
    Kind.GYM -> R.string.done_gym
    Kind.WALK -> R.string.done_walk
    Kind.RUN -> R.string.done_run
    Kind.BIKE -> R.string.done_bike
    Kind.SWIM -> R.string.done_swim
    Kind.DANCE -> R.string.done_dance
    Kind.HIKE -> R.string.done_hike
    Kind.STRETCH -> R.string.done_stretch
    Kind.SPORT -> R.string.done_sport
}

/** "Today you already have": only what happened. With nothing yet, there is no such part. */
@Composable
private fun doneToday(c: Now, nav: Nav, say: Say): List<Done> = buildList {
    c.body.workoutsOn(c.today).groupBy { it.kind }.forEach { (kind, list) ->
        val last: Workout = list.last()
        add(Done(kindDone(kind, say.length(list.sumOf { it.minutes })), last.title ?: say.app(last.source), kindIcon(kind), { nav.open("workout:${last.start}") }))
    }
    val walked = c.body.workoutsOn(c.today).any { it.kind == Kind.WALK || it.kind == Kind.HIKE }
    val steps = c.body.steps[c.today] ?: 0
    if (!c.settings.numbers && !walked && steps >= 4_000) add(Done(stringResource(if (steps >= 8_000) R.string.done_steps_many else R.string.done_steps), null, MoveIcon, null))
    c.body.nights.lastOrNull()?.takeIf { it.day == c.today && !c.settings.numbers }?.let {
        add(Done(stringResource(if (it.asleep >= 420) R.string.night_good else R.string.night_some), say.length(it.asleep), MoonIcon, { nav.open("sleep") }))
    }
    c.meals.filter { it.at.day() == c.today }.forEach { meal ->
        add(Done(meal.name, mealWords(c, meal, say), null, if (c.reads) null else ({ nav.sheet { close -> LogSheet(close, editing = meal) } })) { PlateView(meal.look, 38.dp, photo = meal.photo?.let(c.app.meals::photo)) })
    }
}

@Composable
private fun DoneToday(rows: List<Done>) = Titled(stringResource(R.string.done_title)) {
    RowsCard(rows) { row -> Line(row.title, row.below, row.open) { row.plate?.invoke() ?: row.icon?.let { Bubble(it) } } }
}

/** What a plate had, as the chosen version shows it. */
@Composable
fun mealWords(c: Now, meal: com.cefit.app.data.Meal, say: Say): String = buildList {
    if (c.settings.shows(See.PLATE_TAGS)) com.cefit.app.data.Tag.entries.filter { it in meal.tags }.forEach { add(tagName(it)) }
    if (c.settings.shows(See.KCAL)) meal.kcal?.let { add(stringResource(R.string.kcal, say.whole(it))) }
    if (c.settings.shows(See.PROTEIN)) meal.protein?.let { add(stringResource(R.string.protein_grams, say.whole(it))) }
}.joinToString(" · ")

/** "If you feel like it": food that is already cooked or a recipe, and the gym for whoever goes to one. */
@Composable
private fun maybe(c: Now, nav: Nav): List<@Composable () -> Unit> {
    val now = remember(c.today) { System.currentTimeMillis() }
    val planned = c.plan.dinners[c.today]?.let { id -> c.recipes.firstOrNull { it.id == id } }
    val ready = c.recipes.firstOrNull { it.left > 0 }
    val recipe = planned ?: ready ?: remember(c.recipes, c.today, c.meals.size) { Dishes.forToday(c.recipes, c.meals, c.today, now) }
    val goes = c.body.gym.lastOrNull()?.let { it.start.day() > c.today.minusDays(45) && it.start.day() != c.today } == true
    return buildList {
        if (recipe != null) add {
            if (planned != null) Line(planned.name, listOf(stringResource(R.string.maybe_planned), recipeNote(planned)).filter { it.isNotEmpty() }.joinToString(" · "), { nav.open("recipe:${planned.id}") }) { PlateView(planned.look, 46.dp) }
            else if (ready != null) Line(stringResource(R.string.maybe_cooked), recipe.name, { if (c.reads) nav.open("recipe:${recipe.id}") else nav.sheet { close -> LogSheet(close, recipe.dish()) } }) { PlateView(recipe.look, 46.dp) }
            else Line(recipe.name, stringResource(R.string.maybe_recipe), { nav.open("recipe:${recipe.id}") }) { PlateView(recipe.look, 46.dp) }
        }
        if (goes) add { Line(stringResource(R.string.gym), stringResource(R.string.maybe_gym), { nav.go(Tab.ACTIVITY) }) { Bubble(GymIcon) } }
    }
}
