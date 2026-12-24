package com.cefit.app.think

import com.cefit.app.data.From
import com.cefit.app.data.WeighIn
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.exp

data class DayWeight(val day: LocalDate, val kg: Double, val fat: Double?, val at: Long, val source: String)

/** Where the weight is going. It is said in words, never as a mark. */
enum class Way { DOWN, DOWN_SLOW, STEADY, UP_SLOW, UP }

/** A time in which this person lost [kilos] although the scale went up [ups] of the days. [rose] has one entry per day. */
data class LossStory(val from: LocalDate, val to: LocalDate, val kilos: Double, val rose: List<Boolean>) {
    val ups: Int get() = rose.count { it }
    val weeks: Int get() = ((ChronoUnit.DAYS.between(from, to) + 3) / 7).toInt()
}

/** A time in which this person's weight hardly moved. */
data class SteadyStory(val from: LocalDate, val to: LocalDate) {
    val months: Int get() = ((ChronoUnit.DAYS.between(from, to) + 15) / 30).toInt()
}

object Weights {
    /** The four weeks everything is looked at. */
    const val SPAN = 28

    /** The apps of the scales themselves, and what their files bring. */
    private val scales = setOf(From.RENPHO_FILE, "com.renpho.health", "com.withings.wiscale2")

    /**
     * Once a scale's own app is there, only it is believed, along with what is written by hand here: what other apps say
     * of the weight is a copy, often late or wrong.
     */
    fun trusted(all: List<WeighIn>): List<WeighIn> =
        if (all.none { it.source in scales }) all else all.filter { it.source in scales || it.source == From.HAND }

    /**
     * One weigh-in a day: the first of the morning (before breakfast is when days can be compared), or the first of the day.
     * The same weigh-in often arrives twice (Health Connect and the scale's file), and somebody else in the house may
     * step on the scale: what is far from all its neighbours is left out.
     */
    fun daily(all: List<WeighIn>, zone: ZoneId = ZoneId.systemDefault()): List<DayWeight> {
        val days = trusted(all).filter { it.kg > 0 }.sortedBy { it.at }
            .groupBy { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() }
            .map { (day, list) ->
                val first = list.firstOrNull { Instant.ofEpochMilli(it.at).atZone(zone).hour in 4..11 } ?: list.first()
                val fat = first.fat ?: list.firstOrNull { it.fat != null && abs(it.at - first.at) < 10 * 60_000 }?.fat
                DayWeight(day, first.kg, fat, first.at, first.source)
            }
        return days.filterIndexed { i, d ->
            val near = (days.subList(maxOf(0, i - 5), i) + days.subList(i + 1, minOf(days.size, i + 6)))
                .filter { abs(ChronoUnit.DAYS.between(it.day, d.day)) <= 45 }.map { it.kg }.sorted()
            near.size < 3 || near[near.size / 2].let { abs(d.kg - it) / it <= 0.08 }
        }
    }

    private fun List<DayWeight>.between(from: LocalDate, to: LocalDate) = filter { it.day >= from && it.day <= to }

    /**
     * Kilos per day along [days], or null if they are few or too close together: the middle one of the slopes between every
     * two days (Theil-Sen), which a single odd day cannot move.
     */
    private fun slope(days: List<DayWeight>): Double? {
        if (days.size < 5 || ChronoUnit.DAYS.between(days.first().day, days.last().day) < 10) return null
        val slopes = days.indices.flatMap { i -> (i + 1..days.lastIndex).map { j -> (days[j].kg - days[i].kg) / ChronoUnit.DAYS.between(days[i].day, days[j].day) } }.sorted()
        return slopes[slopes.size / 2]
    }

    /**
     * Where the weight goes, looking at the last [span] days and not at today. Null when there is too little to say.
     * Less than 0.6 % in four weeks is staying: a glass of water weighs more than that.
     */
    fun way(days: List<DayWeight>, today: LocalDate, span: Int = SPAN): Way? {
        val seen = days.between(today.minusDays(span - 1L), today)
        if (seen.isEmpty() || seen.last().day < today.minusDays(14)) return null
        val perDay = slope(seen) ?: return null
        val percent = perDay * SPAN / seen.map { it.kg }.average() * 100
        return when {
            percent <= -2 -> Way.DOWN
            percent <= -0.6 -> Way.DOWN_SLOW
            percent < 0.6 -> Way.STEADY
            percent < 2 -> Way.UP_SLOW
            else -> Way.UP
        }
    }

    /** The average of the seven days that end on [today]; null without a weigh-in in them. */
    fun week(days: List<DayWeight>, today: LocalDate): Double? =
        days.between(today.minusDays(6), today).takeIf { it.isNotEmpty() }?.map { it.kg }?.average()

    /** This week's average minus last week's; both need two weigh-ins or it would be comparing two single days. */
    fun change(days: List<DayWeight>, today: LocalDate): Double? {
        val now = days.between(today.minusDays(6), today)
        val before = days.between(today.minusDays(13), today.minusDays(7))
        if (now.size < 2 || before.size < 2) return null
        return now.map { it.kg }.average() - before.map { it.kg }.average()
    }

    /** This week went up while the four weeks do not: the moment to explain that it is normal. */
    fun weekWentUp(days: List<DayWeight>, today: LocalDate): Boolean {
        val change = change(days, today) ?: return false
        val now = week(days, today) ?: return false
        return change / now > 0.0025 && way(days, today).let { it != Way.UP && it != Way.UP_SLOW }
    }

    /**
     * The ribbon: [points] heights from 0 (top) to 1 (bottom), smoothed so that one day does not show. A quiet month is
     * drawn quiet: the drawing never covers less than 3 % of the weight.
     */
    fun ribbon(days: List<DayWeight>, from: LocalDate, to: LocalDate, points: Int = 24): List<Float> {
        val kilos = smooth(days, from, to, points)
        if (kilos.isEmpty()) return emptyList()
        val low = kilos.min(); val high = kilos.max()
        val range = maxOf(high - low, kilos.average() * 0.03)
        val middle = (high + low) / 2
        return kilos.map { (0.5 - (it - middle) / range).toFloat() }
    }

    fun smooth(days: List<DayWeight>, from: LocalDate, to: LocalDate, points: Int): List<Double> {
        val seen = days.between(from.minusDays(10), to)
        if (seen.size < 2 || from >= to) return emptyList()
        val start = maxOf(from, seen.first().day).toEpochDay().toDouble()
        val end = to.toEpochDay().toDouble()
        if (end <= start) return emptyList()
        // Wider for a longer time: a year is not drawn with the detail of a month.
        val width = maxOf(4.0, (end - start) / 24)
        return List(points) { i ->
            val x = start + (end - start) * i / (points - 1)
            val nearest = seen.minOf { abs(it.day.toEpochDay() - x) }
            var sum = 0.0; var weight = 0.0
            for (d in seen) {
                val far = abs(d.day.toEpochDay() - x)
                // Measured from the nearest one, so a gap of weeks still has a height.
                val w = exp(-(far * far - nearest * nearest) / (2 * width * width))
                sum += d.kg * w; weight += w
            }
            sum / weight
        }
    }

    /** The first day the ribbon of [span] days shows. */
    fun ribbonStart(days: List<DayWeight>, today: LocalDate, span: Int): LocalDate? =
        days.between(today.minusDays(span - 1L), today).firstOrNull()?.day

    /** The best 6 to 12 weeks of this person's own history, not counting the last two. Null if there are none to tell. */
    fun lossStory(days: List<DayWeight>, today: LocalDate): LossStory? {
        val old = days.filter { it.day <= today.minusDays(14) }
        var best: LossStory? = null
        for (i in old.indices) {
            // The averages of the first and last three, so that it does not hang on one odd day.
            if (i + 3 > old.size) break
            val start = old.subList(i, i + 3).map { it.kg }.average()
            for (j in i + 20 until old.size) {
                val length = ChronoUnit.DAYS.between(old[i].day, old[j].day)
                if (length < 42) continue
                if (length > 84) break
                if (j - i + 1 < length * 0.5) continue
                val lost = start - old.subList(j - 2, j + 1).map { it.kg }.average()
                if (lost / start < 0.025 || lost <= (best?.kilos ?: 0.0)) continue
                val rose = (i + 1..j).map { old[it].kg - old[it - 1].kg > 0.04 }
                best = LossStory(old[i].day, old[j].day, lost, rose)
            }
        }
        return best?.takeIf { it.ups >= 5 }
    }

    /** The longest time (two months or more) with the weight hardly moving, before these last four weeks. */
    fun steadyStory(days: List<DayWeight>, today: LocalDate): SteadyStory? {
        val old = days.filter { it.day <= today.minusDays(SPAN.toLong()) }
        var best: SteadyStory? = null
        var bestLength = 55L
        for (i in old.indices) {
            var low = Double.MAX_VALUE; var high = 0.0
            for (j in i until old.size) {
                if (j > i && ChronoUnit.DAYS.between(old[j - 1].day, old[j].day) > 14) break
                // Seven weigh-ins at a time: a single day may jump and it is still the same weight.
                val around = old.subList(maxOf(i, j - 6), j + 1).map { it.kg }.average()
                low = minOf(low, around); high = maxOf(high, around)
                if ((high - low) / low > 0.02) break
                val length = ChronoUnit.DAYS.between(old[i].day, old[j].day)
                if (length > bestLength) { bestLength = length; best = SteadyStory(old[i].day, old[j].day) }
            }
        }
        return best
    }

    /** Whether there was a clearly higher weight before: only then staying is also "not getting it back". */
    fun hasLost(days: List<DayWeight>, today: LocalDate): Boolean {
        val now = week(days, today) ?: days.lastOrNull()?.kg ?: return false
        val before = days.filter { it.day < today.minusDays(SPAN.toLong()) }
        return before.size >= 7 && before.windowed(7).any { w -> w.map { it.kg }.average() > now * 1.025 }
    }
}
