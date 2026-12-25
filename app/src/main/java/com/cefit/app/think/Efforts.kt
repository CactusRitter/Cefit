package com.cefit.app.think

import com.cefit.app.data.Effort
import com.cefit.app.data.Kind
import com.cefit.app.data.Workout
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** How lively the heart was, from quiet to vigorous. Said with words: there is no zone one ought to be in. */
enum class Zone { GENTLE, MODERATE, STRONG }

/** The calories of a session; [own] when Cefit worked them out because no app gave an amount that can be, and [learned] if it was from other sessions of the same person. */
data class Spent(val kcal: Int, val own: Boolean, val learned: Boolean = false)

/** Calories an app wrote for a stretch of time; [active] when what the body spends at rest is left out. */
data class Burn(val start: Long, val end: Long, val kcal: Double, val source: String, val active: Boolean)

object Efforts {
    /** A gap between two beats seen that is still taken for one stretch: out of an exercise, watches look every ten minutes. */
    private const val GAP = 12
    /** Less than this in an hour is what anybody spends sitting down: it says nothing of an exercise. */
    private const val SITTING = 90
    private val watches = setOf("com.sec.android.app.shealth", "com.fitbit.FitbitMobile", "com.garmin.android.apps.connectmobile", "com.google.android.apps.fitness")

    fun age(born: LocalDate, today: LocalDate): Int = ChronoUnit.YEARS.between(born, today).toInt()

    /** The most a heart usually reaches at an age (Tanaka, 2001). A person's own may be ten beats away: it is only for the zones. */
    fun most(age: Int): Double = 208 - 0.7 * age

    /** The limits the American College of Sports Medicine gives: moderate from 64 % of the most, vigorous from 77 %. */
    fun zone(pulse: Int, age: Int): Zone = when {
        pulse >= most(age) * 0.77 -> Zone.STRONG
        pulse >= most(age) * 0.64 -> Zone.MODERATE
        else -> Zone.GENTLE
    }

    /** The pulse of each minute of a session, from its beats ([at] to beats). 0 where nothing was seen. */
    fun minutes(start: Long, end: Long, beats: List<Pair<Long, Int>>): List<Int> {
        val size = ((end - start + 59_999) / 60_000).toInt().coerceIn(0, 24 * 60)
        val sum = IntArray(size); val count = IntArray(size)
        beats.forEach { (at, bpm) -> val i = ((at - start) / 60_000).toInt(); if (at in start until end && i < size && bpm in 25..250) { sum[i] += bpm; count[i]++ } }
        return List(size) { if (count[it] == 0) 0 else (sum[it] + count[it] / 2) / count[it] }
    }

    /** The same with the short gaps joined by a straight line. */
    fun joined(pulse: List<Int>): List<Int> {
        val out = pulse.toMutableList()
        var last = -1
        pulse.forEachIndexed { i, bpm ->
            if (bpm == 0) return@forEachIndexed
            if (last >= 0 && i - last in 2..GAP) for (k in last + 1 until i) out[k] = pulse[last] + (bpm - pulse[last]) * (k - last) / (i - last)
            last = i
        }
        return out
    }

    /** Minutes in each zone; empty when the watch saw less than a third of the session, which would say little of it. */
    fun zones(effort: Effort?, age: Int): Map<Zone, Int> {
        val seen = effort?.pulse.orEmpty().let(::joined)
        val known = seen.filter { it > 0 }
        return if (known.isEmpty() || known.size * 3 < seen.size) emptyMap() else known.groupingBy { zone(it, age) }.eachCount()
    }

    /**
     * The calories of a session. Apps cut time as they like (one record for the session, one every quarter of an hour, one
     * for the day): each gives the part that falls inside, and only one app is believed: [own], the one that wrote the session, and then the one of a watch. A record
     * far longer than the session says nothing of it.
     */
    fun kcal(start: Long, end: Long, all: List<Burn>, own: String? = null): Int? {
        val length = (end - start).coerceAtLeast(1)
        fun Burn.inside() = (minOf(end, this.end) - maxOf(start, this.start)).coerceAtLeast(0)
        val options = all.filter { it.end > it.start && it.inside() > 0 && it.end - it.start <= length * 3 }.groupBy { it.source to it.active }.mapValues { (_, list) ->
            // The same stretch written twice counts once.
            val once = list.distinctBy { it.start to it.end }
            once.sumOf { it.kcal * it.inside() / (it.end - it.start) } to once.sumOf { it.inside() }
        }.filterValues { (kcal, covered) -> kcal >= 1 && covered * 10 >= length * 6 }
        val best = options.entries.sortedWith(compareByDescending<Map.Entry<Pair<String, Boolean>, Pair<Double, Long>>> { it.value.first * 3_600_000 / length >= SITTING }.thenByDescending { it.key.first == own }.thenByDescending { it.key.first in watches }.thenByDescending { it.key.second }.thenByDescending { it.value.second }).firstOrNull()
        return best?.value?.first?.let { Math.round(it).toInt() }
    }

    /**
     * How many times what is spent at rest, from the Compendium of Physical Activities (2011). With weights it goes from 3.5
     * to 6 with how hard one works, which the pulse says.
     */
    private fun times(kind: Kind): Double = when (kind) {
        Kind.GYM, Kind.WALK -> 3.5; Kind.RUN -> 8.0; Kind.BIKE, Kind.SWIM -> 5.8; Kind.DANCE, Kind.SPORT -> 5.0; Kind.HIKE -> 6.0; Kind.STRETCH -> 2.3
    }

    /**
     * What an app wrote, if it can be: some write what the body spends lying down. If not, or if nobody wrote anything,
     * it is worked out from the time, the weight (one kcal for each kilo and hour at rest) and [usual], what this person
     * spends in that kind of exercise, or else what people do.
     */
    fun spent(w: Workout, effort: Effort?, kg: Double?, age: Int?, usual: Double? = null): Spent? {
        written(w, effort, kg ?: 60.0)?.let { return Spent(it, false) }
        val hours = hours(w)
        if (kg == null || hours <= 0 || hours > 12) return null
        val zones = if (w.kind != Kind.GYM || age == null) emptyMap() else zones(effort, age)
        val seen = zones.values.sum()
        val many = usual ?: if (seen == 0) times(w.kind) else ((zones[Zone.GENTLE] ?: 0) * 3.5 + (zones[Zone.MODERATE] ?: 0) * 5.0 + (zones[Zone.STRONG] ?: 0) * 6.0) / seen
        val kcal = kg * many * hours
        return if (kcal < 5) null else Spent((Math.round(kcal / 5) * 5).toInt(), true, usual != null)
    }

    private fun hours(w: Workout) = (w.end - w.start) / 3_600_000.0

    /** What an app wrote, if somebody of [kg] can have spent it. */
    private fun written(w: Workout, effort: Effort?, kg: Double): Int? = effort?.kcal?.takeIf { hours(w) > 0 && it / (kg * hours(w)) in 1.5..20.0 }

    /** What this person spends in each kind of exercise, in times what is spent at rest: the middle of their last sessions with an amount that can be. */
    fun usual(all: List<Workout>, effort: (Workout) -> Effort?, kg: (Workout) -> Double?): Map<Kind, Double> = all.groupBy { it.kind }.mapNotNull { (kind, list) ->
        val times = list.filter { it.minutes >= 15 }.sortedByDescending { it.start }.asSequence()
            .mapNotNull { w -> kg(w)?.let { weight -> written(w, effort(w), weight)?.let { it / (weight * hours(w)) } } }.take(20).sorted().toList()
        if (times.size < 3) null else kind to times[times.size / 2]
    }.toMap()
}

/** One week of moving: minutes in each zone and those without a pulse. */
data class ActiveWeek(val from: LocalDate, val zones: Map<Zone, Int>, val unseen: Int, val sessions: Int) {
    val minutes: Int get() = zones.values.sum() + unseen
}

object Active {
    /** The last [count] weeks that start on [thisWeek] and before it, the oldest first. Without an [age] there are no zones. */
    fun weeks(all: List<Workout>, efforts: Map<Long, Effort>, thisWeek: LocalDate, count: Int, age: Int?, day: (Long) -> LocalDate): List<ActiveWeek> =
        (count - 1 downTo 0).map { back ->
            val from = thisWeek.minusWeeks(back.toLong())
            val mine = all.filter { day(it.start) in from..from.plusDays(6) }
            val zones = Zone.entries.associateWith { 0 }.toMutableMap()
            var unseen = 0
            mine.forEach { w ->
                val z = if (age == null) emptyMap() else Efforts.zones(efforts[w.start], age)
                z.forEach { (zone, m) -> zones.merge(zone, m, Int::plus) }
                unseen += (w.minutes - z.values.sum()).coerceAtLeast(0)
            }
            ActiveWeek(from, zones.filterValues { it > 0 }, unseen, mine.size)
        }
}
