package com.cefit.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.CeReveal
import com.ce.kit.ui.GlassDialog
import com.ce.kit.ui.GlassDialogRow
import com.ce.kit.ui.GlassTextField
import com.ce.kit.ui.PlainIconButton
import com.ce.kit.ui.RemoveIcon
import com.ce.kit.ui.SegmentedControl
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.TextAction
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.rememberGlassSheetController
import com.cefit.app.R
import com.cefit.app.data.See
import com.cefit.app.data.Waist
import com.cefit.app.files.Csv
import com.cefit.app.think.Body
import com.cefit.app.think.DayWeight
import com.cefit.app.think.Part
import com.cefit.app.think.ScaleFit
import com.cefit.app.think.Way
import com.cefit.app.think.Weights
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlinx.coroutines.delay

@Composable
fun BodyTab(c: Now, nav: Nav, top: Dp) {
    val say = rememberSay()
    val rests = c.settings.weightRestsUntil?.takeIf { c.settings.weightRests(c.today) }
    val wentUp = remember(c.body.weights, c.today) { Weights.weekWentUp(c.body.weights, c.today) }
    Cards(top) {
        if (rests != null) card("rests") {
            GlassCard {
                Text(stringResource(R.string.weight_rests_title), style = MaterialTheme.typography.titleMedium)
                Quiet(stringResource(R.string.weight_rests_body, say.day(rests, c.today)), Modifier.padding(top = 4.dp, bottom = 10.dp))
                if (!c.reads) SoftButton(stringResource(R.string.weight_rests_undo), { c.app.settings.restWeight(null) })
            }
        } else {
            card("weight") {
                if (c.body.weights.isEmpty()) GlassCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.weight_yours), style = MaterialTheme.typography.titleMedium)
                        Quiet(stringResource(R.string.weight_empty))
                        if (!c.reads && !c.sync.connected) SoftButton(stringResource(R.string.welcome_connect), { nav.settings(SettingsRoute.DATA) })
                    }
                } else if (c.settings.numbers) WeightGraph(c, nav) else TwoMonths(c, nav)
            }
            if (wentUp) card("went_up") { WentUpLine(nav) }
        }
        val goal = c.settings.goalKg
        if (c.settings.goalOn && goal != null && rests == null) card("goal") {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.goal_yours), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(stringResource(R.string.kg, say.kilos(goal.toDouble())), style = MaterialTheme.typography.titleMedium)
                    }
                    if (!c.reads) TextAction(stringResource(R.string.goal_remove), { c.app.settings.setGoal(false) })
                }
            }
        }
        if (!c.reads || c.body.waists.isNotEmpty()) card("waist") { WaistCard(c, nav, say) }
        card("more") {
            val rows = buildList<@Composable () -> Unit> {
                if (c.body.weights.isNotEmpty() && rests == null) add { Line(stringResource(R.string.scale_all), stringResource(R.string.scale_all_body), { nav.open("scale") }) { Bubble(ScaleIcon) } }
                if (c.body.nights.isNotEmpty()) add { Line(stringResource(R.string.sleep), sleepWords(c, say), { nav.open("sleep") }) { Bubble(MoonIcon) } }
                if (c.body.raw.nightPulse.isNotEmpty()) add { Line(stringResource(R.string.pulse), pulseWords(c), { nav.open("pulse") }) { Bubble(HeartIcon) } }
            }
            if (rows.isNotEmpty()) RowsCard(rows) { it() }
        }
        if (!c.settings.numbers && c.body.weights.isNotEmpty() && !c.settings.goalOn) card("note") { Foot(stringResource(R.string.body_note)) }
    }
}

/** Two months of the ribbon, or as many as there are, with words above it. */
@Composable
private fun TwoMonths(c: Now, nav: Nav) = GlassCard(onClick = { nav.open("weight") }) {
    val days = c.body.weights
    val say = rememberSay()
    val colors = MaterialTheme.colorScheme
    val start = remember(days, c.today) { Weights.ribbonStart(days, c.today, 61) }
    val long = start != null && ChronoUnit.DAYS.between(start, c.today) >= 45
    val way = remember(days, c.today, long) { Weights.way(days, c.today, if (long) 61 else Weights.SPAN) }
    var peek by remember { mutableStateOf(false) }
    val always = See.WEIGHT_NUMBER in c.settings.see
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.weight_yours), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        if (!always) TextAction(stringResource(if (peek) R.string.weight_hide else R.string.weight_peek), { peek = !peek })
    }
    val words = if (!long) wayWords(way) else when (way) {
        Way.DOWN, Way.DOWN_SLOW -> stringResource(R.string.two_months_down)
        Way.STEADY -> stringResource(R.string.two_months_steady)
        Way.UP_SLOW, Way.UP -> stringResource(R.string.two_months_up)
        null -> wayWords(null)
    }
    Text(words, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    CeReveal(peek || always) { Column(Modifier.padding(top = 8.dp)) { WeightNumber(days, c) } }
    if (way != null && start != null) {
        Ribbon(remember(days, c.today, start) { Weights.ribbon(days, start, c.today) }, Modifier.padding(top = 10.dp).clearAndSetSemantics { }, height = 116.dp)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp, start = 4.dp, end = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            val middle = start.plusDays(ChronoUnit.DAYS.between(start, c.today) / 2)
            val names = listOfNotNull(say.month(start), say.month(middle).takeIf { middle.month != start.month && middle.month != c.today.month }, stringResource(R.string.now))
            names.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
        }
    }
}

/** The weight in numbers: the average as a line and each day as a dot. A rise and a fall look the same: neither is a mark. */
@Composable
private fun WeightGraph(c: Now, nav: Nav) = GlassCard {
    val days = c.body.weights
    val say = rememberSay()
    val colors = MaterialTheme.colorScheme
    var range by rememberSaveable { mutableStateOf(1) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { WeightNumber(days, c) }
        val change = remember(days, c.today) { Weights.change(days, c.today) }
        if (change != null) Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.kg, say.signed(change)), style = MaterialTheme.typography.titleSmall, color = colors.primary)
            Text(stringResource(R.string.than_last_week), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
    }
    val from = when (range) { 0 -> c.today.minusDays(30); 1 -> c.today.minusDays(90); 2 -> c.today.minusDays(365); else -> days.first().day }
    val dots = remember(days, from) { days.filter { it.day >= from }.map { it.day to it.kg } }
    if (dots.size > 1) {
        val line = remember(dots) {
            val first = dots.first().first; val last = dots.last().first
            val length = ChronoUnit.DAYS.between(first, last)
            Weights.smooth(days, first, last, 40).mapIndexed { i, kg -> first.plusDays(length * i / 39) to kg }.distinctBy { it.first }
        }
        val marks = remember(dots, say) { monthMarks(dots.first().first, dots.last().first, say) }
        Graph(line, Modifier.padding(top = 12.dp).clearAndSetSemantics { }, dots = if (dots.size <= 200) dots else emptyList(), marks = marks)
    } else Quiet(stringResource(R.string.weight_range_empty), Modifier.padding(vertical = 14.dp))
    SegmentedControl(
        listOf(R.string.range_month, R.string.range_quarter, R.string.range_year, R.string.range_all).map { stringResource(it) },
        range, { range = it }, Modifier.fillMaxWidth().padding(top = 10.dp),
    )
    TextAction(stringResource(R.string.weight_more), { nav.open("weight") }, Modifier.align(Alignment.CenterHorizontally))
}

/** Up to four dates to write under a graph. */
fun monthMarks(from: LocalDate, to: LocalDate, say: Say): List<Pair<LocalDate, String>> {
    val length = ChronoUnit.DAYS.between(from, to)
    if (length < 45) return listOf(from, from.plusDays(length / 2), to).distinct().map { it to "${it.dayOfMonth} ${say.shortMonth(it)}" }
    val months = generateSequence(from.withDayOfMonth(1).plusMonths(1)) { it.plusMonths(1) }.takeWhile { it <= to }.toList()
    val step = (months.size + 3) / 4
    return months.filterIndexed { i, _ -> i % step == 0 }.map { it to say.shortMonth(it) }
}

@Composable
private fun WaistCard(c: Now, nav: Nav, say: Say) = GlassCard(onClick = if (c.body.waists.isEmpty()) null else ({ nav.open("waist") })) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.waist), style = MaterialTheme.typography.titleMedium)
            Text(waistWords(c, say), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!c.reads) SoftButton(stringResource(R.string.waist_measure), { nav.sheet { close -> WaistSheet(close) } })
    }
}

/** Less than some months ago is worth saying; anything else is only when it was measured. */
@Composable
private fun waistWords(c: Now, say: Say): String {
    val last = c.body.waists.lastOrNull() ?: return stringResource(R.string.waist_empty)
    val before = c.body.waists.lastOrNull { it.day <= last.day.minusDays(25) } ?: c.body.waists.first().takeIf { it != last }
    val less = before?.let { it.cm - last.cm } ?: 0.0
    return if (c.settings.numbers) stringResource(R.string.waist_now, say.kilos(last.cm), say.near(last.day, c.today))
    else if (before != null && less >= 0.5) stringResource(R.string.waist_less, say.kilos(less), say.day(before.day, c.today))
    else stringResource(R.string.waist_measured, say.near(last.day, c.today))
}

@Composable
fun WaistPage(c: Now, nav: Nav) = Page(stringResource(R.string.waist), null, nav::back) {
    val say = rememberSay()
    val list = c.body.waists
    if (list.size > 1) GlassCard { Graph(list.map { it.day to it.cm }, marks = remember(list, say) { monthMarks(list.first().day, list.last().day, say) }, knots = true) }
    if (!c.reads) SoftButton(stringResource(R.string.waist_measure), { nav.sheet { close -> WaistSheet(close) } }, Modifier.fillMaxWidth())
    if (list.isNotEmpty()) RowsCard(list.reversed()) { one ->
        Row(Modifier.fillMaxWidth().padding(start = 17.dp, end = if (c.reads) 17.dp else 4.dp, top = if (c.reads) 12.dp else 0.dp, bottom = if (c.reads) 12.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(say.day(one.day, c.today), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.cm, say.kilos(one.cm)), style = MaterialTheme.typography.titleSmall)
            if (!c.reads) PlainIconButton(RemoveIcon, stringResource(R.string.delete), { c.app.body.forget(one) })
        }
    }
}

private class ScaleLine(val name: Int, val unit: String, val whole: Boolean, val of: (DayWeight) -> Double?)

private fun lines(fit: ScaleFit?, heightCm: Int?): List<ScaleLine> {
    fun part(part: Part): (DayWeight) -> Double? = { d -> d.fat?.let { fit?.of(part, d.kg, it) } }
    return listOf(
        ScaleLine(R.string.scale_weight, "kg", false) { it.kg },
        ScaleLine(R.string.scale_fat, "%", false) { it.fat },
        ScaleLine(R.string.scale_water, "%", false, part(Part.WATER)),
        ScaleLine(R.string.scale_muscle, "%", false, part(Part.MUSCLE)),
        ScaleLine(R.string.scale_bone, "%", false, part(Part.BONE)),
        ScaleLine(R.string.scale_protein, "%", false, part(Part.PROTEIN)),
        ScaleLine(R.string.scale_visceral, "", true, part(Part.VISCERAL)),
        ScaleLine(R.string.scale_bmi, "", false) { d -> heightCm?.let { Body.bmi(d.kg, it.toDouble()) } },
        ScaleLine(R.string.scale_resting, "kcal", true) { d -> d.fat?.let { Body.resting(d.kg, it) } },
    )
}

/** Everything the scale says, today and a month ago. No "high", "low" or colours: they are data, not a mark. */
@Composable
fun ScalePage(c: Now, nav: Nav) {
    val say = rememberSay()
    val colors = MaterialTheme.colorScheme
    val days = c.body.weights
    // The last one with fat, if it is of these days: a weigh-in by hand must not empty the table.
    val last = days.lastOrNull { it.fat != null }?.takeIf { it.day >= days.last().day.minusDays(7) } ?: days.lastOrNull() ?: return
    fun away(d: DayWeight) = abs(ChronoUnit.DAYS.between(d.day, last.day) - 30)
    val before = days.filter { away(it) <= 10 }.minByOrNull(::away)
    Page(stringResource(R.string.scale_title), say.app(last.source) + " · " + say.near(last.day, c.today) + ", " + say.time(last.at), nav::back) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 17.dp), horizontalArrangement = Arrangement.End) {
            Text(say.near(last.day, c.today), style = MaterialTheme.typography.bodySmall, color = onBackdrop(colors.onSurfaceVariant))
            if (before != null) Text(stringResource(R.string.scale_month_ago), Modifier.width(100.dp), style = MaterialTheme.typography.bodySmall, color = onBackdrop(colors.onSurfaceVariant), textAlign = TextAlign.End)
        }
        RowsCard(lines(c.body.raw.fit, c.settings.heightCm).mapNotNull { line -> line.of(last)?.let { line to it } }) { (line, value) ->
            fun text(v: Double) = if (line.whole) say.whole(v) else say.one(v)
            Row(Modifier.fillMaxWidth().padding(horizontal = 17.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(line.name), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text((text(value) + " " + line.unit).trim(), style = MaterialTheme.typography.titleSmall)
                if (before != null) Text(line.of(before)?.let(::text).orEmpty(), Modifier.width(74.dp), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, textAlign = TextAlign.End)
            }
        }
        if (!c.reads && c.settings.heightCm == null) GlassCard(padding = PaddingValues(vertical = 4.dp)) {
            Line(stringResource(R.string.height), stringResource(R.string.height_why), { nav.sheet { close -> HeightSheet(close) } }) { Bubble(ScaleIcon) }
        }
        if (last.fat != null) {
            if (c.body.raw.fit != null) Tip(IdeaIcon, stringResource(R.string.scale_learned))
            else if (!c.reads) GlassCard(padding = PaddingValues(vertical = 4.dp)) { Line(stringResource(R.string.scale_teach), stringResource(R.string.scale_teach_body), { nav.settings(SettingsRoute.DATA) }) { Bubble(IdeaIcon) } }
        }
        Foot(stringResource(R.string.scale_note))
    }
}

/** "+" in Body: a weigh-in or the waist, by hand. */
@Composable
fun BodyAddDialog(nav: Nav, close: () -> Unit) = GlassDialog(true, stringResource(R.string.body_add), "", null, {}, close) {
    Column {
        GlassDialogRow(ScaleIcon, stringResource(R.string.weigh_title), { nav.sheet { end -> WeighSheet(end) } }, stringResource(R.string.weigh_body))
        GlassDialogRow(WaistIcon, stringResource(R.string.waist_measure_title), { nav.sheet { end -> WaistSheet(end) } })
    }
}

/** One number and "Save". */
@Composable
fun NumberSheet(
    title: String, body: String?, label: String, start: String, range: ClosedFloatingPointRange<Double>, close: () -> Unit, whole: Boolean = false, onSave: (Double) -> Unit,
) {
    val controller = rememberGlassSheetController()
    var text by remember { mutableStateOf(start) }
    val value = Csv.number(text)?.takeIf { it in range }
    val focus = remember { FocusRequester() }
    // Once the sheet has come up, so the keyboard does not fight its animation.
    LaunchedEffect(Unit) { delay(350); runCatching { focus.requestFocus() } }
    FormSheet(title, close, controller = controller) {
        if (body != null) Quiet(body)
        GlassTextField(
            text, { text = it.filter { ch -> ch.isDigit() || (!whole && (ch == ',' || ch == '.')) }.take(6) }, Modifier.focusRequester(focus), label = label, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = if (whole) KeyboardType.Number else KeyboardType.Decimal),
        )
        AccentButton(stringResource(R.string.save), { value?.let(onSave); controller.close() }, Modifier.fillMaxWidth(), enabled = value != null)
    }
}

@Composable
fun WeighSheet(close: () -> Unit) {
    val c = LocalNow.current
    NumberSheet(stringResource(R.string.weigh_title), null, stringResource(R.string.kg_label), "", 20.0..400.0, close) { c.app.body.weigh(it) }
}

@Composable
fun WaistSheet(close: () -> Unit) {
    val c = LocalNow.current
    NumberSheet(stringResource(R.string.waist_measure_title), stringResource(R.string.waist_how), stringResource(R.string.cm_label), "", 40.0..250.0, close) { c.app.body.measure(Waist(c.today, it)) }
}

@Composable
fun HeightSheet(close: () -> Unit) {
    val c = LocalNow.current
    NumberSheet(stringResource(R.string.height), stringResource(R.string.height_why), stringResource(R.string.cm_label), c.settings.heightCm?.toString().orEmpty(), 100.0..230.0, close, whole = true) { c.app.settings.setHeight(it.toInt()) }
}
