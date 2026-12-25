package com.cefit.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.health.connect.client.PermissionController
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.CeSizes
import com.ce.kit.ui.TextAction
import com.ce.kit.ui.ChevronRightIcon
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.glass.GlassProgressBar
import com.ce.kit.ui.springClickable
import com.cefit.app.R
import com.cefit.app.data.Effort
import com.cefit.app.data.Kind
import com.cefit.app.data.See
import com.cefit.app.data.Workout
import com.cefit.app.think.Active
import com.cefit.app.think.Efforts
import com.cefit.app.think.Muscle
import com.cefit.app.think.Muscles
import com.cefit.app.think.Zone
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.launch

private const val HEVY = "com.hevy"
private const val WEEKS = 8
private const val SESSIONS = 8

/** "Activity": all the exercise and what it does for the body. Each set and its kilos are Hevy's business, not Cefit's. */
@Composable
fun ActivityTab(c: Now, nav: Nav, top: Dp) {
    val say = rememberSay()
    val all = c.body.workouts
    val context = LocalContext.current
    val hevy = remember { context.packageManager.getLaunchIntentForPackage(HEVY) }
    val trained = remember(c.body) { c.body.gym.filter { it.exercises.isNotEmpty() }.takeLast(SESSIONS) }
    val muscles = remember(trained) { Muscles.work(trained, c.body.raw.muscles) }
    Cards(top) {
        if (all.isEmpty()) card("empty") {
            GlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.gym_empty_title), style = MaterialTheme.typography.titleMedium)
                    Quiet(stringResource(R.string.gym_empty_body))
                    if (!c.reads) SoftButton(stringResource(R.string.data_title), { nav.settings(SettingsRoute.DATA) })
                }
            }
        }
        if (all.isNotEmpty()) {
            if (c.sync.connected && !c.sync.calories && !c.reads && !c.settings.caloriesLater && c.settings.shows(See.EXERCISE_KCAL)) card("allow") { AllowCalories(c) }
            card("month") { MonthCard(c, nav, say) }
            card("weeks") { WeeksCard(c, nav, say) }
        }
        if (muscles.isNotEmpty()) card("muscles") {
            GlassCard {
                Text(stringResource(R.string.muscles_title), style = MaterialTheme.typography.titleMedium)
                Text(pluralStringResource(R.plurals.muscles_when, trained.size, trained.size, say.day(trained.first().start.day(), c.today)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MuscleBars(c, muscles, say, Modifier.padding(top = 12.dp))
            }
        }
        if (all.isNotEmpty()) card("sessions") { Titled(stringResource(R.string.gym_last)) { Sessions(c, nav, all.takeLast(SESSIONS).reversed(), say) } }
        if (hevy != null) card("hevy") { WideAction(stringResource(R.string.gym_open_hevy)) { runCatching { context.startActivity(hevy) } } }
    }
}

/** An update may read something more, and Android says nothing of it: said here once, until it is allowed or put away. */
@Composable
private fun AllowCalories(c: Now) {
    val permissions = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { c.app.scope.launch { c.app.read() } }
    GlassCard {
        Text(stringResource(R.string.calories_allow_title), style = MaterialTheme.typography.titleMedium)
        Quiet(stringResource(R.string.calories_allow_body), Modifier.padding(top = 4.dp, bottom = 10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AccentButton(stringResource(R.string.calories_allow), { permissions.launch(c.app.health.wanted()) })
            TextAction(stringResource(R.string.welcome_later), c.app.settings::caloriesLater)
        }
    }
}

/** The word goes with every amount: a watch only guesses them. */
@Composable
fun about(kcal: Int, say: Say): String = stringResource(R.string.about_kcal, say.whole(kcal))

@Composable
private fun sessionName(w: Workout, say: Say): String = w.title ?: kindDone(w.kind, say.length(w.minutes))

@Composable
private fun Sessions(c: Now, nav: Nav, list: List<Workout>, say: Say) = RowsCard(list) { w ->
    val kcal = c.body.spent(w, ageOf(c))?.kcal?.takeIf { c.settings.shows(See.EXERCISE_KCAL) }
    // Without a title of its own, its name already says how long it was.
    val below = listOfNotNull(say.near(w.start.day(), c.today), if (w.title != null) say.length(w.minutes) else null, kcal?.let { about(it, say) }).joinToString(" · ")
    Line(sessionName(w, say), below, { nav.open("workout:${w.start}") }) { Bubble(kindIcon(w.kind)) }
}

/** A month with the days of exercise marked. A day without a mark is only a day. */
@Composable
private fun MonthCard(c: Now, nav: Nav, say: Say) {
    var back by rememberSaveable { mutableIntStateOf(0) }
    val month = YearMonth.from(c.today).minusMonths(back.toLong())
    val days = remember(c.body) { c.body.workouts.groupBy { it.start.day() } }
    val oldest = remember(days) { YearMonth.from(days.keys.min()) }
    val colors = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.bodySmall
    val first = weekStart(month.atDay(1), say)
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(say.monthYear(month.atDay(1)).replaceFirstChar { it.titlecase(say.locale) }, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            MonthArrow(stringResource(R.string.month_before), true, month > oldest) { back++ }
            MonthArrow(stringResource(R.string.month_after), false, back > 0) { back-- }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp).clearAndSetSemantics { }) {
            for (i in 0L..6L) Text(say.letter(first.plusDays(i)), Modifier.weight(1f), style = small, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        var week = first
        while (week <= month.atEndOfMonth()) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                for (i in 0L..6L) {
                    val day = week.plusDays(i)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { if (YearMonth.from(day) == month) DayMark(day, days[day].orEmpty(), day == c.today, nav, say) }
                }
            }
            week = week.plusWeeks(1)
        }
        val mine = days.filterKeys { YearMonth.from(it) == month }
        if (mine.isNotEmpty()) {
            val done = mine.values.flatten()
            val kcal = if (c.settings.shows(See.EXERCISE_KCAL)) done.sumOf { c.body.spent(it, ageOf(c))?.kcal ?: 0 } else 0
            Text(
                listOfNotNull(pluralStringResource(R.plurals.active_days, mine.size, mine.size), say.length(done.sumOf { it.minutes }), if (kcal > 0) about(kcal, say) else null).joinToString(" · "),
                Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium,
            )
            FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (done.any { it.kind == Kind.GYM }) Key(colors.primary, stringResource(R.string.gym))
                if (done.any { it.kind != Kind.GYM }) Key(colors.primary.copy(alpha = OTHER), stringResource(R.string.other_exercise))
            }
        }
    }
}

private const val OTHER = 0.3f

@Composable
private fun MonthArrow(label: String, left: Boolean, on: Boolean, onClick: () -> Unit) {
    val tint = MaterialTheme.colorScheme.onSurface
    Box(
        Modifier.size(CeSizes.touchTarget).then(if (on) Modifier.springClickable(role = Role.Button, shape = rounded(24.dp), onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) { Icon(ChevronRightIcon, if (on) label else null, Modifier.size(CeSizes.icon).rotate(if (left) 180f else 0f), tint = if (on) tint else tint.copy(alpha = 0.25f)) }
}

@Composable
private fun DayMark(day: LocalDate, done: List<Workout>, today: Boolean, nav: Nav, say: Say) {
    val colors = MaterialTheme.colorScheme
    val gym = done.any { it.kind == Kind.GYM }
    val shape = rounded(18.dp)
    val spoken = say.longDay(day) + ": " + pluralStringResource(R.plurals.sessions, done.size, done.size)
    Box(
        Modifier.size(36.dp)
            .then(if (done.isEmpty()) Modifier else Modifier.clip(shape).background(if (gym) colors.primary else colors.primary.copy(alpha = OTHER)))
            .then(if (today) Modifier.border(1.5.dp, if (gym) colors.onSurface else colors.primary, shape) else Modifier)
            .then(if (done.isEmpty()) Modifier else Modifier.semantics { contentDescription = spoken }.springClickable(role = Role.Button, shape = shape) { nav.open(if (done.size == 1) "workout:${done[0].start}" else "day:$day") }),
        contentAlignment = Alignment.Center,
    ) {
        Text("${day.dayOfMonth}", style = MaterialTheme.typography.bodyMedium, maxLines = 1, color = if (gym) colors.onPrimary else if (done.isEmpty()) colors.onSurfaceVariant else colors.onSurface)
    }
}

/** What a colour means. */
@Composable
private fun Key(color: Color, text: String) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
    Box(Modifier.size(10.dp).clip(rounded(5.dp)).background(color))
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun zoneName(zone: Zone) = stringResource(when (zone) { Zone.GENTLE -> R.string.zone_gentle; Zone.MODERATE -> R.string.zone_moderate; Zone.STRONG -> R.string.zone_strong })

/** The livelier, the further from the background: darker by day and lighter by night. */
@Composable
private fun zoneColors(): Map<Zone, Color> {
    val c = MaterialTheme.colorScheme.primary
    val night = MaterialTheme.colorScheme.onSurface.luminance() > 0.5f
    return if (night) mapOf(Zone.GENTLE to lerp(c, Color.Black, 0.28f), Zone.MODERATE to c, Zone.STRONG to lerp(c, Color.White, 0.8f))
    else mapOf(Zone.GENTLE to lerp(c, Color.White, 0.6f), Zone.MODERATE to lerp(c, Color.White, 0.15f), Zone.STRONG to lerp(c, Color.Black, 0.45f))
}

@Composable
fun ageOf(c: Now): Int? = c.settings.born?.let { Efforts.age(it, c.today) }

/** The time of exercise of the last weeks and how lively the heart was in it. */
@Composable
private fun WeeksCard(c: Now, nav: Nav, say: Say) {
    val age = ageOf(c)
    val now = weekStart(c.today, say)
    val weeks = remember(c.body, age, now) { Active.weeks(c.body.workouts, c.body.raw.efforts, now, WEEKS, age) { it.day() } }
    // Nothing in two months: the calendar already shows when there was.
    val most = weeks.maxOf { it.minutes }.takeIf { it > 0 } ?: return
    val colors = MaterialTheme.colorScheme
    val small = MaterialTheme.typography.bodySmall
    val shades = zoneColors()
    val sums = Zone.entries.associateWith { zone -> weeks.sumOf { it.zones[zone] ?: 0 } }.filterValues { it > 0 }
    val plain = if (sums.isEmpty()) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.13f)
    GlassCard {
        Text(stringResource(R.string.weeks_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.weeks_most, say.length(most)), style = small, color = colors.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().padding(top = 12.dp).height(132.dp), horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.Bottom) {
            weeks.forEach { week ->
                val spoken = say.day(week.from, c.today) + ": " + say.length(week.minutes)
                Column(Modifier.weight(1f).then(if (week.minutes > 0) Modifier.semantics { contentDescription = spoken } else Modifier).height((132 * week.minutes / most).dp).clip(RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp))) {
                    val parts = listOf(week.unseen to plain) + Zone.entries.reversed().map { (week.zones[it] ?: 0) to shades.getValue(it) }
                    parts.filter { it.first > 0 }.forEach { (minutes, color) -> Box(Modifier.fillMaxWidth().weight(minutes.toFloat()).background(color)) }
                }
            }
        }
        // One date every two weeks: all of them would not fit.
        Row(Modifier.fillMaxWidth().padding(top = 6.dp).clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            weeks.forEachIndexed { i, week -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { if (i % 2 == 1) Text(say.shortDay(week.from), Modifier.wrapContentWidth(unbounded = true), style = small, color = colors.onSurfaceVariant, maxLines = 1, softWrap = false) } }
        }
        if (sums.isNotEmpty()) FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            sums.forEach { (zone, minutes) -> Key(shades.getValue(zone), zoneName(zone) + ", " + say.length(minutes)) }
            if (weeks.any { it.unseen > 0 }) Key(plain, stringResource(R.string.zone_unseen))
        } else if (age == null && !c.reads && c.body.raw.efforts.values.any { it.top > 0 }) {
            Quiet(stringResource(R.string.zones_need_birthday), Modifier.padding(top = 10.dp))
            SoftButton(stringResource(R.string.birthday_add), { nav.settings(SettingsRoute.PROFILE) }, Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
fun muscleName(muscle: Muscle): String = stringResource(when (muscle) {
    Muscle.CHEST -> R.string.muscle_chest
    Muscle.BACK -> R.string.muscle_back
    Muscle.SHOULDERS -> R.string.muscle_shoulders
    Muscle.BICEPS -> R.string.muscle_biceps
    Muscle.TRICEPS -> R.string.muscle_triceps
    Muscle.FOREARMS -> R.string.muscle_forearms
    Muscle.CORE -> R.string.muscle_core
    Muscle.GLUTES -> R.string.muscle_glutes
    Muscle.LEGS -> R.string.muscle_legs
})

/** Name, bar and, if it says something, an amount: the same row for muscles and zones. */
@Composable
private fun BarRow(name: String, part: Float, amount: String?) = Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(name, Modifier.weight(1.2f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    GlassProgressBar(part, Modifier.weight(1.5f).clearAndSetSemantics { })
    if (amount != null) Text(amount, Modifier.weight(0.6f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, maxLines = 1)
}

/** Only the muscles that worked: one that did not is not on the list, and that is all. */
@Composable
private fun MuscleBars(c: Now, muscles: List<Pair<Muscle, Double>>, say: Say, modifier: Modifier = Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(9.dp)) {
    val most = muscles.first().second
    muscles.forEach { (muscle, sets) -> BarRow(muscleName(muscle), (sets / most).toFloat(), if (c.settings.numbers) say.kilos(sets) else null) }
    if (c.settings.numbers) Text(stringResource(R.string.muscles_sets), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** The sessions of one day, when there was more than one. */
@Composable
fun DayPage(c: Now, nav: Nav, day: LocalDate) {
    val say = rememberSay()
    Page(say.longDay(day), null, nav::back) { Sessions(c, nav, c.body.workoutsOn(day), say) }
}

/** One session: how long, the heart, the calories and the muscles. */
@Composable
fun WorkoutPage(c: Now, nav: Nav, start: Long) {
    val w = c.body.workouts.firstOrNull { it.start == start } ?: return
    val say = rememberSay()
    val effort = c.body.effort(w)
    val context = LocalContext.current
    val hevy = remember { context.packageManager.getLaunchIntentForPackage(HEVY) }
    Page(sessionName(w, say), say.near(w.start.day(), c.today) + ", " + stringResource(R.string.from_to, say.time(w.start), say.time(w.end)), nav::back) {
        val spent = c.body.spent(w, ageOf(c))?.takeIf { c.settings.shows(See.EXERCISE_KCAL) }
        StatRow {
            Stat(say.length(w.minutes), stringResource(R.string.session_length), Modifier.weight(1f).fillMaxHeight(), TimerIcon)
            if (spent != null) Stat(about(spent.kcal, say), stringResource(R.string.session_kcal), Modifier.weight(1f).fillMaxHeight(), PulseIcon)
        }
        if (spent?.own == true) Foot(stringResource(if (spent.learned) R.string.session_kcal_usual else R.string.session_kcal_own))
        if (effort != null && effort.top > 0) HeartCard(c, nav, w, effort, say)
        val muscles = remember(w, c.body.raw.muscles) { Muscles.work(listOf(w), c.body.raw.muscles) }
        if (muscles.isNotEmpty()) GlassCard {
            Text(stringResource(R.string.muscles_title), style = MaterialTheme.typography.titleMedium)
            MuscleBars(c, muscles, say, Modifier.padding(top = 12.dp))
        }
        if (w.exercises.isNotEmpty()) GlassCard {
            Text(stringResource(R.string.session_exercises), style = MaterialTheme.typography.titleMedium)
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                w.exercises.forEach { e ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(e.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text(pluralStringResource(R.plurals.sets, e.sets.size, e.sets.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (w.exercises.isNotEmpty() && hevy != null) WideAction(stringResource(R.string.gym_open_hevy)) { runCatching { context.startActivity(hevy) } }
        Foot(say.app(w.source))
    }
}

/** The pulse of a session, minute by minute, and the time in each zone. */
@Composable
private fun HeartCard(c: Now, nav: Nav, w: Workout, effort: Effort, say: Say) {
    val line = remember(effort) { pulseLine(effort.pulse) }
    GlassCard {
        Text(stringResource(R.string.pulse), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.pulse_session, effort.average ?: effort.top, effort.top), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // The graph counts days; here each "day" is a minute of the session.
        if (line.size > 2) Graph(
            line.map { (minute, bpm) -> LocalDate.ofEpochDay(minute.toLong()) to bpm }, Modifier.padding(top = 10.dp), height = 150.dp, least = 30.0,
            marks = listOf(line.first().first, (line.first().first + line.last().first) / 2, line.last().first).map { LocalDate.ofEpochDay(it.toLong()) to say.time(w.start + it * 60_000L) },
        )
        val age = ageOf(c)
        val zones = if (age == null) emptyMap() else Efforts.zones(effort, age)
        if (zones.isNotEmpty()) Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            val whole = zones.values.sum().toFloat()
            Zone.entries.forEach { zone -> zones[zone]?.let { BarRow(zoneName(zone), it / whole, stringResource(R.string.length_minutes, it)) } }
            Text(stringResource(R.string.zones_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (age == null && !c.reads) SoftButton(stringResource(R.string.birthday_add), { nav.settings(SettingsRoute.PROFILE) }, Modifier.padding(top = 10.dp))
    }
}

/** At most some sixty points, each the average of a few minutes: more than that is only trembling. */
internal fun pulseLine(pulse: List<Int>): List<Pair<Int, Double>> {
    val step = (pulse.size + 59) / 60
    if (step == 0) return emptyList()
    return pulse.chunked(step).mapIndexedNotNull { i, few -> few.filter { it > 0 }.takeIf { it.isNotEmpty() }?.let { i * step to it.average() } }
}
