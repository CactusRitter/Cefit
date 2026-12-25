package com.cefit.app.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.CeReveal
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.TextAction
import com.ce.kit.ui.glass.GlassIconButton
import com.cefit.app.R
import com.cefit.app.data.See
import com.cefit.app.think.Ideas
import com.cefit.app.think.Relation
import com.cefit.app.think.RelationKind
import com.cefit.app.think.Relations
import com.cefit.app.think.WeekReview
import com.cefit.app.think.Weeks
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The week to look back at: this one from Saturday on, or the one that has just ended. */
fun reviewWeek(today: LocalDate, say: Say): LocalDate =
    weekStart(today, say).let { if (today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY) it else it.minusWeeks(1) }

/** On Sunday, and on Monday for whoever did not open the app: the week is there to look at. The other days nobody insists. */
@Composable
fun reviewReady(c: Now, say: Say): Boolean {
    if (c.today.dayOfWeek != DayOfWeek.SUNDAY && c.today.dayOfWeek != DayOfWeek.MONDAY) return false
    return !remember(c.body, c.meals, c.recipes) { Weeks.review(reviewWeek(c.today, say), c.body, c.meals, c.recipes) }.isEmpty
}

@Composable
fun ReviewDoor(nav: Nav) = GlassCard(padding = PaddingValues(vertical = 4.dp)) {
    Line(stringResource(R.string.review_title), stringResource(R.string.review_door), { nav.open("review") }) { Bubble(HeartIcon) }
}

private class Fact(val title: String, val below: String?, val icon: ImageVector)

/** What was done, in words. What was not done is not here, and nothing says so. */
@Composable
private fun facts(c: Now, r: WeekReview, say: Say): List<Fact> = buildList {
    if (r.gym > 0) add(Fact(pluralStringResource(R.plurals.gym_sessions, r.gym, r.gym), say.length(r.gymMinutes), GymIcon))
    r.other?.let { add(Fact(kindDone(it.kind, say.length(it.minutes)), say.near(it.start.day(), c.today), MoveIcon)) }
    if (r.cooked.isNotEmpty()) {
        val first = r.cooked.firstOrNull { it.first }
        add(Fact(pluralStringResource(R.plurals.review_cooked, r.cooked.size, r.cooked.size), if (first != null) stringResource(R.string.review_cooked_first, first.name) else r.cooked.joinToString(", ") { it.name }, PotIcon))
    }
    if (r.withProtein + r.withVeg > 0 && c.settings.shows(See.PLATE_TAGS)) {
        val main = if (r.withProtein > 0) pluralStringResource(R.plurals.review_protein, r.withProtein, r.withProtein) else pluralStringResource(R.plurals.review_veg, r.withVeg, r.withVeg)
        add(Fact(main, if (r.withProtein > 0 && r.withVeg > 0) stringResource(R.string.review_and_veg, r.withVeg) else null, FoodIcon))
    } else if (r.meals >= 3) add(Fact(pluralStringResource(R.plurals.review_meals, r.meals, r.meals), null, FoodIcon))
    if (r.goodNights > 0) add(Fact(pluralStringResource(R.plurals.review_nights, r.goodNights, r.goodNights), r.bestNight?.let { stringResource(R.string.review_best_night, say.weekday(it)) }, MoonIcon))
    if (!c.settings.weightRests(c.today) && c.settings.shows(See.WEIGHT_WAY)) r.way?.let { add(Fact(wayWords(it), stringResource(R.string.review_weight), ScaleIcon)) }
    r.waistLess?.let { add(Fact(stringResource(R.string.review_waist, say.kilos(it)), null, WaistIcon)) }
}

/** The week that ends, told by what was done in it. */
@Composable
fun ReviewPage(c: Now, nav: Nav) {
    val say = rememberSay()
    val context = LocalContext.current
    val newest = reviewWeek(c.today, say)
    var back by rememberSaveable { mutableStateOf(0) }
    val from = newest.minusWeeks(back.toLong())
    val review = remember(c.body, c.meals, c.recipes, from) { Weeks.review(from, c.body, c.meals, c.recipes) }
    val facts = facts(c, review, say)
    val title = stringResource(if (review.isEmpty) R.string.review_quiet else R.string.review_headline)
    val dates = say.day(from, c.today) + " – " + say.day(from.plusDays(6), c.today)
    Page(stringResource(R.string.review_title), dates, { nav.back("review") }, end = {
        if (facts.isNotEmpty()) GlassIconButton(ShareIcon, stringResource(R.string.review_share), {
            val text = (listOf(title, dates) + facts.map { "• " + it.title + (it.below?.let { b -> " ($b)" } ?: "") }).joinToString("\n")
            runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) }
        })
    }) {
        GlassCard(padding = PaddingValues(horizontal = 20.dp, vertical = 20.dp)) { Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary) }
        if (facts.isNotEmpty()) RowsCard(facts) { Line(it.title, it.below) { Bubble(it.icon) } }
        if (back == 0) OneIdea(c)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextAction(stringResource(R.string.week_before), { back++ })
            if (back > 0) TextAction(stringResource(R.string.week_after), { back-- })
        }
    }
}

/** One small idea, only for whoever says yes; the same one all week. */
@Composable
private fun OneIdea(c: Now) = if (c.reads) Unit else GlassCard {
    val ideas = stringArrayResource(R.array.ideas)
    var answer by rememberSaveable { mutableStateOf<Int?>(null) }
    val idea = answer
    if (idea == -1) { Quiet(stringResource(R.string.review_no_idea)); return@GlassCard }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(if (idea == null) stringResource(R.string.review_idea_title) else ideas[idea % ideas.size], style = MaterialTheme.typography.titleMedium)
        Text(stringResource(if (idea == null) R.string.review_idea_body else R.string.what_now_idea_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        CeReveal(idea == null) {
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                SoftButton(stringResource(R.string.review_idea_no), { answer = -1 }, Modifier.weight(1f))
                AccentButton(stringResource(R.string.review_idea_yes), {
                    val next = Ideas.next(c.settings.idea, c.settings.ideaDay, c.today, ideas.size)
                    if (next != c.settings.idea || c.settings.ideaDay == null) c.app.settings.setIdea(next, c.today)
                    answer = next
                }, Modifier.weight(1f))
            }
        }
    }
}

/** "What shows when the data is put together": only what the days really allow to say. Worked out off the main thread. */
@Composable
fun RelationsCard(c: Now, kinds: Set<RelationKind>) {
    val age = ageOf(c)
    val found by produceState(emptyList<Relation>(), c.body, c.meals.size, age) { value = withContext(Dispatchers.Default) { Relations.find(c.body, c.meals, age = age) } }
    val shown = found.filter { it.kind in kinds }
    if (shown.isNotEmpty()) Titled(stringResource(R.string.relations_title)) {
        RowsCard(shown) { r -> Line(relationWords(r), stringResource(R.string.relations_days, r.days + r.others)) { Bubble(if (r.kind == RelationKind.GYM_BEDTIME || r.kind == RelationKind.GYM_SLEEP) GymIcon else MoveIcon) } }
    }
}

@Composable
private fun relationWords(r: Relation): String {
    val say = rememberSay()
    val much = abs(r.difference)
    return when (r.kind) {
        RelationKind.GYM_BEDTIME -> if (r.difference == 0) stringResource(R.string.relation_gym_bed_same) else stringResource(if (r.difference > 0) R.string.relation_gym_bed_later else R.string.relation_gym_bed_earlier, much)
        RelationKind.GYM_SLEEP -> if (r.difference == 0) stringResource(R.string.relation_gym_sleep_same) else stringResource(R.string.relation_gym_sleep_more, much)
        RelationKind.WALK_SLEEP -> if (r.difference == 0) stringResource(R.string.relation_walk_sleep_same) else stringResource(R.string.relation_walk_sleep_more, much)
        RelationKind.SLEEP_STEPS -> if (r.difference == 0) stringResource(R.string.relation_sleep_steps_same) else stringResource(R.string.relation_sleep_steps_more, say.whole(much))
        RelationKind.LIVELY_SLEEP -> if (r.difference == 0) stringResource(R.string.relation_lively_sleep_same) else stringResource(R.string.relation_lively_sleep_more, much)
        RelationKind.WALK_PULSE -> if (r.difference == 0) stringResource(R.string.relation_walk_pulse_same) else stringResource(R.string.relation_walk_pulse_less, much)
    }
}
