package com.cefit.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.CeReveal
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.TextAction
import com.ce.kit.ui.settings.ChoiceChip
import com.cefit.app.R
import com.cefit.app.data.Kind
import com.cefit.app.data.SetDone
import com.cefit.app.data.Workout
import java.time.LocalDate

private const val HEVY = "com.hevy"

/** The most kilos of each session with [name], oldest first: how one exercise has gone. */
fun progress(gym: List<Workout>, name: String): List<Pair<LocalDate, Double>> = gym.mapNotNull { w ->
    w.exercises.filter { it.name == name }.flatMap { it.sets }.filter { !it.warmUp }.mapNotNull { it.kg }.maxOrNull()?.takeIf { it > 0 }?.let { w.start.day() to it }
}.distinctBy { it.first }

/** The exercises with kilos done in more sessions, the most usual first. */
fun usualExercises(gym: List<Workout>): List<String> =
    gym.flatMap { w -> w.exercises.filter { e -> e.sets.any { !it.warmUp && (it.kg ?: 0.0) > 0 } }.map { it.name }.distinct() }
        .groupingBy { it }.eachCount().filterValues { it >= 3 }.entries.sortedByDescending { it.value }.map { it.key }.take(12)

@Composable
fun GymTab(c: Now, nav: Nav, top: Dp) {
    val say = rememberSay()
    val gym = c.body.gym
    val others = c.body.workouts.filter { it.kind != Kind.GYM }
    val monday = weekStart(c.today, say)
    val context = LocalContext.current
    val hevy = remember { context.packageManager.getLaunchIntentForPackage(HEVY) }
    Cards(top) {
        if (gym.isEmpty() && others.isEmpty()) card("empty") {
            GlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.gym_empty_title), style = MaterialTheme.typography.titleMedium)
                    Quiet(stringResource(R.string.gym_empty_body))
                    if (!c.reads) SoftButton(stringResource(R.string.data_title), { nav.settings(SettingsRoute.DATA) })
                }
            }
        }
        val week = gym.filter { it.start.day() >= monday }
        if (week.isNotEmpty() || hevy != null) card("week") {
            GlassCard {
                // With large text the button goes under the words.
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        // A week without the gym is not mentioned: then it is only the door to Hevy.
                        Text(if (week.isEmpty()) stringResource(R.string.gym_whenever) else pluralStringResource(R.plurals.gym_sessions, week.size, week.size), style = MaterialTheme.typography.titleMedium)
                        if (week.isNotEmpty()) Text(stringResource(R.string.gym_week_time, say.length(week.sumOf { it.minutes })), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (hevy != null) AccentButton(stringResource(R.string.gym_open_hevy), { runCatching { context.startActivity(hevy) } })
                }
            }
        }
        val names = usualExercises(gym)
        if (names.isNotEmpty()) card("progress") { Progress(c, gym, names, say) }
        val month = gym.filter { it.start.day() > c.today.minusDays(28) }
        if (c.settings.numbers && month.isNotEmpty()) card("month") {
            Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                Stat(pluralStringResource(R.plurals.sessions, month.size, month.size), stringResource(R.string.gym_four_weeks), Modifier.weight(1f))
                Stat(say.length(month.map { it.minutes }.average().toInt()), stringResource(R.string.gym_average), Modifier.weight(1f))
            }
        }
        if (gym.isNotEmpty()) card("sessions") {
            Titled(stringResource(R.string.gym_last)) {
                RowsCard(gym.takeLast(8).reversed()) { w ->
                    val count = w.exercises.size
                    val below = listOfNotNull(say.near(w.start.day(), c.today), if (count > 0) pluralStringResource(R.plurals.exercises, count, count) else null, say.length(w.minutes)).joinToString(" · ")
                    Line(w.title ?: stringResource(R.string.tab_gym), below, if (count > 0) ({ nav.open("workout:${w.start}") }) else null) { Bubble(GymIcon) }
                }
            }
        }
        if (others.isNotEmpty()) card("others") {
            Titled(stringResource(R.string.gym_others)) {
                RowsCard(others.takeLast(6).reversed()) { w -> Line(kindDone(w.kind, say.length(w.minutes)), say.near(w.start.day(), c.today) + " · " + say.app(w.source)) { Bubble(MoveIcon) } }
            }
        }
    }
}

/** One exercise and how its kilos have gone. */
@Composable
private fun Progress(c: Now, gym: List<Workout>, names: List<String>, say: Say) {
    var chosen by rememberSaveable { mutableStateOf(names.first()) }
    var choosing by remember { mutableStateOf(false) }
    val name = chosen.takeIf { it in names } ?: names.first()
    val line = remember(gym, name) { progress(gym, name) }
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (names.size > 1) TextAction(stringResource(R.string.gym_other_exercise), { choosing = !choosing })
        }
        CeReveal(choosing) {
            FlowRow(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                names.forEach { one -> ChoiceChip(one, one == name) { chosen = one; choosing = false } }
            }
        }
        line.lastOrNull()?.let { (day, kg) ->
            Text(stringResource(R.string.gym_last_time, say.kilos(kg), say.near(day, c.today)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (line.size > 1) Graph(line, Modifier.padding(top = 10.dp), marks = remember(line, say) { monthMarks(line.first().first, line.last().first, say) }, knots = line.size <= 30, least = 10.0)
    }
}

@Composable
private fun setWords(s: SetDone, say: Say): String {
    val kg = s.kg?.takeIf { it > 0 }?.let { stringResource(R.string.kg, say.kilos(it)) }
    val main = when {
        s.reps != null && kg != null -> "$kg × ${s.reps}"
        s.reps != null -> pluralStringResource(R.plurals.reps, s.reps, s.reps)
        else -> listOfNotNull(kg, s.meters?.let { stringResource(R.string.km, say.kilos(it / 1000)) }, s.seconds?.let { "%d:%02d".format(it / 60, it % 60) }).joinToString(" · ")
    }
    return if (s.warmUp) stringResource(R.string.set_warm, main) else main
}

@Composable
fun WorkoutPage(c: Now, nav: Nav, start: Long) {
    val w = c.body.workouts.firstOrNull { it.start == start } ?: return
    val say = rememberSay()
    Page(w.title ?: stringResource(R.string.tab_gym), say.near(w.start.day(), c.today) + " · " + say.length(w.minutes), nav::back) {
        w.exercises.forEach { e ->
            GlassCard {
                Text(e.name, style = MaterialTheme.typography.titleSmall)
                Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    e.sets.forEach { Text(setWords(it, say), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        Foot(say.app(w.source))
    }
}
