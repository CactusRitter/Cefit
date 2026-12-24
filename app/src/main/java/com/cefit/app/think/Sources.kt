package com.cefit.app.think

import com.cefit.app.data.From
import com.cefit.app.data.Kind
import com.cefit.app.data.Sleep
import com.cefit.app.data.Workout
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One night, named after the day it ends on. [pulse] is the average while asleep. */
data class Night(
    val day: LocalDate, val start: Long, val end: Long, val asleep: Int, val deep: Int, val light: Int, val rem: Int, val awake: Int, val wakings: Int,
    val source: String,
)

/**
 * The same day often arrives from several apps: the watch's, the phone's own counter, another one that is not used any
 * more. Cefit never adds them up: it takes one, the same one for as long as it has data.
 */
object Sources {
    /** Apps that gather what a watch or band sees: better than the phone in a pocket when both count. */
    private val watches = listOf(
        "com.sec.android.app.shealth", "com.fitbit.FitbitMobile", "com.garmin.android.apps.connectmobile", "com.google.android.apps.fitness",
        "com.xiaomi.wearable", "com.mi.health", "com.huami.watch.hmwatchmanager", "com.withings.wiscale2", "com.ouraring.oura", "com.whoop.android",
        "com.polar.polarflow", "com.suunto.connect", "com.coros.coros",
    )

    /**
     * The sources of [days] (which days each one has), the one to believe first. [chosen] in Settings always wins; if not,
     * a watch's app that has at least half as many of the last 30 days as the best; then the one with the most of them.
     */
    fun rank(days: Map<String, Set<LocalDate>>, today: LocalDate, chosen: String? = null): List<String> {
        val since = today.minusDays(30)
        val recent = days.mapValues { (_, d) -> d.count { it > since } }
        val best = recent.values.maxOrNull() ?: 0
        fun watch(source: String) = source in watches && (recent[source] ?: 0) * 2 >= best && (recent[source] ?: 0) > 0
        return days.keys.sortedWith(
            compareByDescending<String> { it == chosen }.thenByDescending { watch(it) }.thenByDescending { recent[it] ?: 0 }
                .thenByDescending { days[it]?.size ?: 0 }.thenBy { it },
        )
    }

    /** Steps of each day, each day from one app only. */
    fun steps(all: Map<String, Map<LocalDate, Int>>, today: LocalDate, chosen: String? = null): Map<LocalDate, Int> {
        val with = all.mapValues { (_, d) -> d.filterValues { it > 0 } }
        val order = rank(with.mapValues { it.value.keys }, today, chosen)
        return with.values.flatMap { it.keys }.distinct().associateWith { day -> order.firstNotNullOf { with[it]?.get(day) } }
    }

    private fun Long.on(zone: ZoneId) = Instant.ofEpochMilli(this).atZone(zone)

    /** A sleep that starts in the middle of the day and is short: a nap, not the night. */
    private fun nap(s: Sleep, zone: ZoneId) = s.minutes < 240 && byDay(s, zone)

    private fun byDay(s: Sleep, zone: ZoneId) = s.start.on(zone).hour in 10..19

    /** The nights: pieces less than two hours apart are one night, what overlaps counts once, and naps stay out. */
    fun nights(all: List<Sleep>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault(), chosen: String? = null): List<Night> {
        val pieces = all.filter { it.end > it.start && !nap(it, zone) }
        val byDay = pieces.groupBy { it.end.on(zone).toLocalDate() }
        val order = rank(pieces.groupBy { it.source }.mapValues { (_, l) -> l.map { it.end.on(zone).toLocalDate() }.toSet() }, today, chosen)
        return byDay.mapNotNull { (day, list) ->
            val source = order.first { s -> list.any { it.source == s } }
            // The longest first: a shorter one inside it is the same sleep written twice.
            val kept = mutableListOf<Sleep>()
            list.filter { it.source == source }.sortedByDescending { it.minutes }.forEach { s ->
                if (kept.none { s.start < it.end && it.start < s.end }) kept += s
            }
            val groups = mutableListOf<MutableList<Sleep>>()
            kept.sortedBy { it.start }.forEach { s ->
                val last = groups.lastOrNull()
                if (last != null && s.start - last.last().end <= 2 * 3_600_000) last += s else groups += mutableListOf(s)
            }
            // Watches also see sleep where there was only a quiet afternoon. What starts by day is the night only when it is
            // far longer than what was slept at night (somebody who works nights), or when there is nothing else.
            val (light, dark) = groups.partition { byDay(it.first(), zone) }
            fun List<List<Sleep>>.longest() = maxByOrNull { g -> g.sumOf { it.asleep } }
            fun List<Sleep>?.minutes() = this?.sumOf { it.asleep } ?: 0
            val night = (if (light.longest().minutes() > 2 * dark.longest().minutes()) light.longest() else dark.longest()) ?: return@mapNotNull null
            // Between two pieces of a night one is awake.
            val gaps = night.zipWithNext { a, b -> ((b.start - a.end) / 60_000).toInt() }
            Night(
                day, night.first().start, night.last().end, night.sumOf { it.asleep }, night.sumOf { it.deep }, night.sumOf { it.light }, night.sumOf { it.rem },
                night.sumOf { it.awake } + gaps.sum(), night.sumOf { it.wakings } + gaps.size, source,
            )
        }.filter { it.asleep >= 60 }.sortedBy { it.day }
    }

    /**
     * Exercise without repeats: the watch and Hevy both write the same hour at the gym, and Hevy's file repeats what
     * Health Connect already had. Of those that share more than half of the shorter one, the one with sets stays.
     */
    fun workouts(all: List<Workout>): List<Workout> {
        val kept = mutableListOf<Workout>()
        val better = compareByDescending<Workout> { w -> w.exercises.sumOf { it.sets.size } }
            .thenByDescending { it.source == From.HEVY }.thenByDescending { it.kind == Kind.GYM }.thenByDescending { it.title != null }.thenByDescending { it.minutes }
        all.filter { it.end > it.start }.sortedWith(better).forEach { w ->
            val same = kept.any { k -> minOf(w.end, k.end) - maxOf(w.start, k.start) > minOf(w.end - w.start, k.end - k.start) / 2 }
            if (!same) kept += w
        }
        return kept.sortedBy { it.start }
    }
}
