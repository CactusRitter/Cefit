package com.cefit.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.CeReveal
import com.ce.kit.ui.CeSwap
import com.ce.kit.ui.LocalSnack
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.TextAction
import com.cefit.app.R
import com.cefit.app.data.See
import com.cefit.app.think.DayWeight
import com.cefit.app.think.Ideas
import com.cefit.app.think.LossStory
import com.cefit.app.think.Way
import com.cefit.app.think.Weights

/** Where the weight goes, in words. */
@Composable
fun wayWords(way: Way?): String = stringResource(when (way) {
    Way.DOWN -> R.string.way_down
    Way.DOWN_SLOW -> R.string.way_down_slow
    Way.STEADY -> R.string.way_steady
    Way.UP_SLOW -> R.string.way_up_slow
    Way.UP -> R.string.way_up
    null -> R.string.way_unknown
})

/** The weight on "Today": words and the ribbon, or the week's average in the version with numbers. */
@Composable
fun WeightCard(c: Now, nav: Nav) {
    val days = c.body.weights
    val way = remember(days, c.today) { Weights.way(days, c.today) }
    val ribbon = remember(days, c.today) { Weights.ribbon(days, c.today.minusDays(Weights.SPAN - 1L), c.today) }
    val open = { nav.open("weight") }
    val colors = MaterialTheme.colorScheme
    if (c.settings.numbers) GlassCard(onClick = open) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { WeightNumber(days, c) }
            if (way != null) Ribbon(ribbon, Modifier.width(132.dp).clearAndSetSemantics { }, height = 62.dp, band = 18.dp)
        }
    } else GlassCard(onClick = open) {
        // The number shows for as long as this screen is open; the next time it is only words again.
        var peek by remember { mutableStateOf(false) }
        val always = See.WEIGHT_NUMBER in c.settings.see
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.weight_yours), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            if (!always && days.isNotEmpty()) TextAction(stringResource(if (peek) R.string.weight_hide else R.string.weight_peek), { peek = !peek })
        }
        Text(wayWords(way), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        CeReveal(peek || always) { Column(Modifier.padding(top = 8.dp)) { WeightNumber(days, c) } }
        if (way != null) {
            Spacer(Modifier.height(8.dp))
            Ribbon(ribbon, Modifier.clearAndSetSemantics { })
            Text(stringResource(R.string.weight_four_weeks), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
}

/** This week's average, or the last weigh-in when there is none this week. */
@Composable
fun WeightNumber(days: List<DayWeight>, c: Now) {
    val say = rememberSay()
    val week = Weights.week(days, c.today)
    val last = days.lastOrNull() ?: return
    val colors = MaterialTheme.colorScheme
    Text(if (week != null) stringResource(R.string.weight_week_average) else say.near(last.day, c.today).replaceFirstChar { it.titlecase(say.locale) }, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(say.one(week ?: last.kg), Modifier.alignByBaseline(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("kg", Modifier.alignByBaseline(), style = MaterialTheme.typography.titleMedium)
    }
}

/** "This week it went up a little": a quiet line that opens why that is normal. */
@Composable
fun WentUpLine(nav: Nav) = GlassCard(padding = PaddingValues(vertical = 2.dp)) {
    Line(stringResource(R.string.week_up_title), stringResource(R.string.week_up_open), { nav.open("weight") }) { Bubble(IdeaIcon) }
}

/** What there is to say about the weight: where it goes, that a rise is normal or that staying is also something. */
@Composable
fun WeightPage(c: Now, nav: Nav) {
    val days = c.body.weights
    val way = remember(days, c.today) { Weights.way(days, c.today) }
    val weekUp = remember(days, c.today) { Weights.weekWentUp(days, c.today) }
    val rising = weekUp || way == Way.UP || way == Way.UP_SLOW
    val steady = way == Way.STEADY && !weekUp
    val say = rememberSay()
    Page(stringResource(R.string.weight_yours), stringResource(R.string.weight_months), nav::back) {
        GlassCard {
            Text(if (weekUp) stringResource(R.string.week_up_title) else wayWords(way), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            val below = when {
                weekUp -> R.string.week_up_body
                rising -> R.string.way_up_body
                steady -> if (remember(days, c.today) { Weights.hasLost(days, c.today) }) R.string.way_steady_after else R.string.way_steady_body
                way != null -> R.string.way_down_body
                else -> R.string.way_unknown_body
            }
            Quiet(stringResource(below), Modifier.padding(top = 5.dp, bottom = 8.dp))
            // A steady weight is seen with what came before it; a rise, with the weeks around it.
            val span = if (steady) 120L else 56L
            Ribbon(remember(days, c.today, span) { Weights.ribbon(days, c.today.minusDays(span - 1), c.today) }, Modifier.clearAndSetSemantics { }, height = 104.dp)
            if (c.settings.shows(See.WEIGHT_NUMBER)) {
                Spacer(Modifier.height(8.dp))
                WeightNumber(days, c)
            }
        }
        if (rising) {
            remember(days, c.today) { Weights.lossStory(days, c.today) }?.let { StoryCard(it, say) }
            Tip(IdeaIcon, stringResource(R.string.week_up_water))
        }
        if (steady) remember(days, c.today) { Weights.steadyStory(days, c.today) }?.let { story ->
            GlassCard {
                Text(stringResource(R.string.steady_story_title), style = MaterialTheme.typography.titleMedium)
                val from = if (story.from.year == story.to.year) say.month(story.from) else say.monthYear(story.from)
                Quiet(pluralStringResource(R.plurals.steady_story_body, story.months, from, say.monthYear(story.to), story.months), Modifier.padding(top = 6.dp))
            }
        }
        if (steady || way == Way.UP || way == Way.UP_SLOW) WhatNow(c, nav)
    }
}

/** This person's own proof: a time they lost weight although it went up many of the days. */
@Composable
private fun StoryCard(story: LossStory, say: Say) = GlassCard {
    val colors = MaterialTheme.colorScheme
    Text(stringResource(R.string.loss_story_title), style = MaterialTheme.typography.titleMedium)
    Quiet(stringResource(R.string.loss_story_body, say.monthYear(story.from), say.one(story.kilos), story.weeks, story.ups, story.rose.size), Modifier.padding(top = 6.dp, bottom = 12.dp))
    val box = RoundedCornerShape(5.dp)
    FlowRow(Modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        story.rose.forEach { rose -> Box(Modifier.size(16.dp).then(if (rose) Modifier.border(2.dp, colors.outline, box) else Modifier.background(colors.primary, box))) }
    }
    Row(Modifier.padding(top = 11.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Legend(stringResource(R.string.loss_story_down)) { Modifier.background(colors.primary, RoundedCornerShape(4.dp)) }
        Legend(stringResource(R.string.loss_story_up)) { Modifier.border(2.dp, colors.outline, RoundedCornerShape(4.dp)) }
    }
}

@Composable
fun Legend(text: String, mark: @Composable () -> Modifier) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    Box(Modifier.size(12.dp).then(mark()))
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** Go on like this, one small idea, or not looking at the weight for a month. */
@Composable
private fun WhatNow(c: Now, nav: Nav) = if (c.reads) Unit else GlassCard {
    val snack = LocalSnack.current
    val context = LocalContext.current
    val ideas = stringArrayResource(R.array.ideas)
    var idea by rememberSaveable { mutableStateOf<Int?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(stringResource(R.string.what_now_title), style = MaterialTheme.typography.titleMedium)
        SoftButton(stringResource(R.string.what_now_same), { snack.show(context, R.string.what_now_same_done); nav.back() }, Modifier.fillMaxWidth())
        CeSwap(idea) { shown ->
            if (shown == null) SoftButton(stringResource(R.string.what_now_idea), {
                val next = Ideas.next(c.settings.idea, c.settings.ideaDay, c.today, ideas.size)
                if (next != c.settings.idea || c.settings.ideaDay == null) c.app.settings.setIdea(next, c.today)
                idea = next
            }, Modifier.fillMaxWidth())
            else Column(Modifier.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(ideas[shown % ideas.size], style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.what_now_idea_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        SoftButton(stringResource(R.string.what_now_rest), {
            c.app.settings.restWeight(c.today.plusDays(30))
            snack.show(context, R.string.what_now_rest_done); nav.back()
        }, Modifier.fillMaxWidth())
    }
}
