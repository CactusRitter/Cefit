package com.cefit.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cefit.app.R
import com.cefit.app.data.BodyView
import com.cefit.app.think.Night
import com.cefit.app.think.RelationKind
import java.time.LocalDate

private fun List<Night>.average(from: LocalDate, to: LocalDate): Double? = filter { it.day in from..to }.takeIf { it.size >= 3 }?.map { it.asleep }?.average()

/** More than last week is worth saying; if not, only how the last night was. */
@Composable
fun sleepWords(c: Now, say: Say): String {
    val nights = c.body.nights
    val now = nights.average(c.today.minusDays(6), c.today)
    val before = nights.average(c.today.minusDays(13), c.today.minusDays(7))
    if (!c.settings.numbers && now != null && before != null && now - before >= 10) return stringResource(R.string.sleep_more)
    val last = nights.last()
    return (if (last.day == c.today) stringResource(R.string.night_last) else say.near(last.day, c.today)) + ", " + say.length(last.asleep)
}

@Composable
fun SleepPage(c: Now, nav: Nav) {
    val say = rememberSay()
    val nights = c.body.nights
    val last = nights.lastOrNull() ?: return
    val colors = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.bodySmall
    val shades = phaseColors()
    Page(stringResource(R.string.sleep), say.app(last.source), nav::back) {
        GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val name = if (last.day == c.today) stringResource(R.string.night_last) else say.near(last.day, c.today)
                    Text(name.replaceFirstChar { it.titlecase(say.locale) }, style = small, color = colors.onSurfaceVariant)
                    Text(say.length(last.asleep), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(stringResource(R.string.from_to, say.time(last.start), say.time(last.end)), style = small, color = colors.onSurfaceVariant)
                    if (c.settings.numbers && last.wakings > 0) Text(pluralStringResource(R.plurals.wakings, last.wakings, last.wakings), style = small, color = colors.onSurfaceVariant)
                }
            }
            val phases = listOf(R.string.phase_deep to last.deep, R.string.phase_light to last.light, R.string.phase_rem to last.rem)
            if (phases.sumOf { it.second } > 0) {
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp).height(16.dp).clip(CircleShape)) {
                    phases.forEachIndexed { i, (_, minutes) -> if (minutes > 0) Box(Modifier.weight(minutes.toFloat()).fillMaxHeight().background(shades[i])) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    phases.forEachIndexed { i, (name, minutes) -> if (minutes > 0) Legend(stringResource(name) + " " + say.length(minutes)) { Modifier.background(shades[i], CircleShape) } }
                }
            }
        }
        val shown = List(7) { c.today.minusDays(6L - it) }.associateWith { day -> nights.firstOrNull { it.day == day } }
        val some = shown.values.filterNotNull()
        if (some.size > 1) GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.sleep_week), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.sleep_average, say.length(some.map { it.asleep }.average().toInt())), style = small, color = colors.onSurfaceVariant)
            }
            val most = some.maxOf { it.asleep }.coerceAtLeast(480)
            Row(Modifier.fillMaxWidth().padding(top = 14.dp).height(170.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Bottom) {
                shown.forEach { (day, night) ->
                    val spoken = say.weekday(day) + (night?.let { ", " + say.length(it.asleep) } ?: "")
                    Column(Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = spoken }, horizontalAlignment = Alignment.CenterHorizontally) {
                        // From the bottom up: deep, light and REM. A night the watch did not see has no bar.
                        if (night != null) Column(Modifier.fillMaxWidth().height(146.dp * (night.asleep / most.toFloat())).clip(RoundedCornerShape(topStart = 9.dp, topEnd = 9.dp))) {
                            val parts = listOf(night.rem to shades[2], night.light to shades[1], night.deep to shades[0]).filter { it.first > 0 }.ifEmpty { listOf(1 to shades[1]) }
                            parts.forEach { (minutes, color) -> Box(Modifier.fillMaxWidth().weight(minutes.toFloat()).background(color)) }
                        }
                        Text(say.letter(day), Modifier.padding(top = 6.dp), style = small, color = if (day == c.today) colors.primary else colors.onSurfaceVariant)
                    }
                }
            }
        }
        RelationsCard(c, setOf(RelationKind.GYM_BEDTIME, RelationKind.GYM_SLEEP, RelationKind.LIVELY_SLEEP, RelationKind.WALK_SLEEP, RelationKind.SLEEP_STEPS))
        if (!c.settings.numbers) Foot(stringResource(R.string.sleep_note))
    }
}

/** The pulse while asleep, this week against the three before. */
private fun pulseShift(body: BodyView): Int? {
    val p = body.raw.nightPulse
    val now = p.filterKeys { it > body.today.minusDays(7) }.values
    val before = p.filterKeys { it <= body.today.minusDays(7) && it > body.today.minusDays(28) }.values
    return if (now.size < 3 || before.size < 5) null else (now.average() - before.average()).toInt()
}

@Composable
fun pulseWords(c: Now): String {
    val last = c.body.raw.nightPulse.maxByOrNull { it.key }
    if (c.settings.numbers && last != null) return stringResource(R.string.pulse_asleep_number, last.value)
    val shift = pulseShift(c.body)
    return stringResource(when {
        shift == null -> R.string.pulse_asleep
        shift <= -3 -> R.string.pulse_calmer
        shift >= 3 -> R.string.pulse_livelier
        else -> R.string.pulse_same
    })
}

@Composable
fun PulsePage(c: Now, nav: Nav) {
    val say = rememberSay()
    val nights = remember(c.body) { c.body.raw.nightPulse.toSortedMap().filterKeys { it > c.today.minusDays(35) }.toList() }
    val last = c.body.raw.nightPulse.maxByOrNull { it.key }
    Page(stringResource(R.string.pulse), stringResource(R.string.pulse_asleep), nav::back) {
        if (last != null) GlassCard {
            val name = if (last.key == c.today) stringResource(R.string.night_last) else say.near(last.key, c.today)
            Text(name.replaceFirstChar { it.titlecase(say.locale) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(last.value.toString(), Modifier.alignByBaseline(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.beats), Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyMedium)
            }
            if (nights.size > 2) Graph(
                nights.map { (day, v) -> day to v.toDouble() }, Modifier.padding(top = 12.dp),
                marks = remember(nights, say) { monthMarks(nights.first().first, nights.last().first, say) }, least = 12.0,
            )
        }
        c.body.raw.pulse[c.today]?.let { Stat(stringResource(R.string.pulse_range, it.low, it.high), stringResource(R.string.pulse_range_today), icon = HeartIcon) }
        RelationsCard(c, setOf(RelationKind.WALK_PULSE))
        Tip(IdeaIcon, stringResource(R.string.pulse_note))
    }
}
