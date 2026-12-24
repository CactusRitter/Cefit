package com.cefit.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.floor

/** A soft curve through [points]. */
private fun curve(points: List<Offset>): Path = Path().apply {
    moveTo(points.first().x, points.first().y)
    val slopes = slopes(points)
    for (i in 0 until points.lastIndex) {
        val a = points[i]; val b = points[i + 1]; val third = (b.x - a.x) / 3
        cubicTo(a.x + third, a.y + third * slopes[i], b.x - third, b.y - third * slopes[i + 1], b.x, b.y)
    }
}

/**
 * How steep the curve is at each point. It never goes back in time nor above or below the two points it joins, however
 * uneven the days are (Fritsch and Butland's way).
 */
internal fun slopes(points: List<Offset>): List<Float> {
    val wide = points.zipWithNext { a, b -> (b.x - a.x).coerceAtLeast(0.001f) }
    val steep = points.zipWithNext { a, b -> b.y - a.y }.mapIndexed { i, rise -> rise / wide[i] }
    return points.indices.map { i ->
        val before = steep.getOrNull(i - 1); val after = steep.getOrNull(i)
        when {
            before == null -> after ?: 0f
            after == null -> before
            before * after <= 0f -> 0f
            else -> {
                val p = 2 * wide[i] + wide[i - 1]; val q = wide[i] + 2 * wide[i - 1]
                (p + q) / (p / before + q / after)
            }
        }
    }
}

/**
 * The ribbon: where the weight goes, with no numbers. [heights] from 0 (top) to 1 (bottom); the wide band says that the
 * ups and downs of the days are part of the way.
 */
@Composable
fun Ribbon(heights: List<Float>, modifier: Modifier = Modifier, height: Dp = 92.dp, band: Dp = 26.dp) {
    if (heights.size < 2) return
    val color = MaterialTheme.colorScheme.primary
    val dot = MaterialTheme.colorScheme.surface.copy(alpha = 1f)
    Canvas(modifier.fillMaxWidth().height(height)) {
        val wide = band.toPx(); val margin = wide / 2 + 2.dp.toPx()
        val points = heights.mapIndexed { i, h -> Offset(margin + (size.width - 2 * margin) * i / heights.lastIndex, margin + (size.height - 2 * margin) * h.coerceIn(0f, 1f)) }
        val line = curve(points)
        drawPath(line, Brush.horizontalGradient(listOf(color.copy(alpha = 0.12f), color.copy(alpha = 0.34f))), style = Stroke(wide, cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawPath(line, color, style = Stroke(3.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        drawCircle(dot, 9.dp.toPx(), points.last())
        drawCircle(color, 6.dp.toPx(), points.last())
    }
}

/**
 * A graph with numbers: a [line] and, faint behind it, the [dots] of each day. The scale is chosen by itself; [marks] are
 * the dates written below, with their text.
 */
@Composable
fun Graph(
    line: List<Pair<LocalDate, Double>>,
    modifier: Modifier = Modifier,
    dots: List<Pair<LocalDate, Double>> = emptyList(),
    marks: List<Pair<LocalDate, String>> = emptyList(),
    /** Each point of the line gets a dot of its own (sessions at the gym). */
    knots: Boolean = false,
    height: Dp = 170.dp,
    /** The least the scale covers, so that a small change does not look like a cliff. */
    least: Double = 3.0,
) {
    if (line.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val small = MaterialTheme.typography.bodySmall.copy(color = colors.onSurfaceVariant)
    val scale = remember(line, dots, least) { scaleOf((line + dots).map { it.second }, least) }
    val surface = colors.surface.copy(alpha = 1f)
    Canvas(modifier.fillMaxWidth().height(height)) {
        val texts = scale.map { it to measurer.measure(if (it % 1.0 == 0.0) it.toInt().toString() else it.toString(), small) }
        val left = texts.maxOf { it.second.size.width } + 12.dp.toPx()
        val foot = if (marks.isEmpty()) 8.dp.toPx() else 26.dp.toPx()
        val head = 10.dp.toPx(); val right = 10.dp.toPx()
        val low = scale.first(); val high = scale.last()
        val first = minOf(line.first().first, dots.firstOrNull()?.first ?: line.first().first)
        val days = ChronoUnit.DAYS.between(first, maxOf(line.last().first, dots.lastOrNull()?.first ?: line.last().first)).coerceAtLeast(1)
        fun x(day: LocalDate) = left + (size.width - left - right) * ChronoUnit.DAYS.between(first, day) / days
        fun y(v: Double) = (head + (size.height - head - foot) * (1 - (v - low) / (high - low))).toFloat()
        texts.forEach { (v, text) ->
            drawLine(colors.outlineVariant, Offset(left, y(v)), Offset(size.width, y(v)), 1.dp.toPx())
            drawText(text, topLeft = Offset(0f, y(v) - text.size.height / 2))
        }
        dots.forEach { (day, v) -> drawCircle(colors.primary.copy(alpha = 0.32f), 3.dp.toPx(), Offset(x(day), y(v))) }
        val points = line.map { (day, v) -> Offset(x(day), y(v)) }
        if (points.size > 1) drawPath(curve(points), colors.primary, style = Stroke(3.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (knots) points.forEach { drawCircle(colors.primary, 3.6.dp.toPx(), it) }
        drawCircle(surface, 8.dp.toPx(), points.last()); drawCircle(colors.primary, 5.6.dp.toPx(), points.last())
        marks.forEach { (day, text) ->
            val t = measurer.measure(text, small)
            drawText(t, topLeft = Offset((x(day) - t.size.width / 2).coerceIn(left, (size.width - t.size.width).coerceAtLeast(left)), size.height - t.size.height))
        }
    }
}

/** Three to five round values that hold all of [values]. */
internal fun scaleOf(values: List<Double>, least: Double): List<Double> {
    val middle = (values.min() + values.max()) / 2
    val low = minOf(values.min(), middle - least / 2); val high = maxOf(values.max(), middle + least / 2)
    val step = listOf(0.5, 1.0, 2.0, 5.0, 10.0, 20.0, 25.0, 50.0, 100.0).firstOrNull { ceil(high / it) - floor(low / it) <= 4 } ?: 200.0
    val start = floor(low / step).toInt(); val end = maxOf(ceil(high / step).toInt(), start + 2)
    return (start..end).map { it * step }
}

/** Shades of the accent for the phases of sleep: the deeper, the darker. */
@Composable
fun phaseColors(): List<Color> {
    val c = MaterialTheme.colorScheme.primary
    return listOf(androidx.compose.ui.graphics.lerp(c, Color.Black, 0.35f), androidx.compose.ui.graphics.lerp(c, Color.White, 0.12f), androidx.compose.ui.graphics.lerp(c, Color.White, 0.6f))
}
