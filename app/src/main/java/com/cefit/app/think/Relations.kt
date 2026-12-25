package com.cefit.app.think

import com.cefit.app.data.BodyView
import com.cefit.app.data.Meal
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.random.Random

/** Two kinds of data put together. Each one is worded in the screens; none of them blames anybody. */
enum class RelationKind {
    /** Minutes later that one falls asleep on the evenings of gym. */
    GYM_BEDTIME,
    /** Minutes more (or less) of sleep after an evening of gym. */
    GYM_SLEEP,
    /** Minutes more of sleep after the days that one walks more than usual. */
    WALK_SLEEP,
    /** Steps more on the days after a longer night than usual. */
    SLEEP_STEPS,
    /** Beats less while asleep after the days that one walks more than usual. */
    WALK_PULSE,
    /** Minutes more of sleep after the days with a lively heart for a while, whatever the exercise was. */
    LIVELY_SLEEP,
}

/**
 * [difference] is what was seen (minutes, steps or beats); 0 means that, with plenty of days to compare, it is the same,
 * which is worth saying too. [days] and [others] are how many days are on each side.
 */
data class Relation(val kind: RelationKind, val difference: Int, val days: Int, val others: Int)

object Relations {
    private const val DAYS = 120L
    private const val LEAST = 10
    private const val SHUFFLES = 2000
    /** Minutes of moderate or vigorous pulse that make a day a lively one. */
    private const val LIVELY = 20
    /** Several relations are tried at once: each one alone has to be this unlikely to be chance for all together to stay under one in twenty. */
    private const val CHANCE = 0.008

    /** One day: whether it is on the side looked at, its [value], and the days it may be compared with. */
    private class Sample(val block: String, var on: Boolean, var value: Double)

    /** What can honestly be said, the clearest first. Empty with few days or when nothing stands out from chance. */
    fun find(body: BodyView, meals: List<Meal>, zone: ZoneId = ZoneId.systemDefault(), age: Int? = null): List<Relation> {
        val since = body.today.minusDays(DAYS)
        val nights = body.nights.filter { it.day > since }
        // Weekdays with weekdays and only within the same four weeks: people go to bed later on Fridays, and everything drifts with the seasons.
        fun block(day: LocalDate, free: Set<DayOfWeek>) = "${(body.today.toEpochDay() - day.toEpochDay()) / 28}:${day.dayOfWeek in free}"
        val lateNights = setOf(DayOfWeek.FRIDAY, DayOfWeek.SATURDAY); val weekend = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
        val gym = body.gym.map { Instant.ofEpochMilli(it.end).atZone(zone) }.filter { it.hour >= 17 }.map { it.toLocalDate() }.toSet()
        fun afterGym(value: (Night) -> Double) = nights.map { Sample(block(it.day.minusDays(1), lateNights), it.day.minusDays(1) in gym, value(it)) }
        fun afterWalking(value: (Night) -> Double?) = nights.mapNotNull { n ->
            val steps = body.steps[n.day.minusDays(1)] ?: return@mapNotNull null
            Triple(block(n.day.minusDays(1), lateNights), steps.toDouble(), value(n) ?: return@mapNotNull null)
        }.split()
        // Which days were lively is only known with the age, and since the first session with a pulse.
        val lively = if (age == null) emptyMap() else body.workouts.filter { (body.effort(it)?.top ?: 0) > 0 }.groupBy { Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() }
            .mapValues { (_, all) -> all.sumOf { w -> Efforts.zones(body.effort(w), age!!).filterKeys { it != Zone.GENTLE }.values.sum() } }
        val afterLively = lively.keys.minOrNull()?.let { first -> nights.filter { it.day > first }.map { Sample(block(it.day.minusDays(1), lateNights), (lively[it.day.minusDays(1)] ?: 0) >= LIVELY, it.asleep.toDouble()) } }.orEmpty()
        return listOfNotNull(
            tell(RelationKind.LIVELY_SLEEP, afterLively, 10.0, 12.0, 5),
            tell(RelationKind.GYM_BEDTIME, afterGym { (it.start - it.day.minusDays(1).atTime(18, 0).atZone(zone).toInstant().toEpochMilli()) / 60_000.0 }, 10.0, 12.0, 5),
            tell(RelationKind.GYM_SLEEP, afterGym { it.asleep.toDouble() }, 10.0, 12.0, 5),
            tell(RelationKind.WALK_SLEEP, afterWalking { it.asleep.toDouble() }, 10.0, 12.0, 5),
            // Today's steps are not finished.
            tell(RelationKind.SLEEP_STEPS, nights.filter { it.day < body.today }.mapNotNull { n -> body.steps[n.day]?.let { Triple(block(n.day, weekend), n.asleep.toDouble(), it.toDouble()) } }.split(), 700.0, 500.0, 100),
            tell(RelationKind.WALK_PULSE, afterWalking { body.raw.nightPulse[it.day]?.let { p -> -p.toDouble() } }, 2.0, 1.2, 1),
        ).sortedByDescending { (_, clear) -> clear }.map { it.first }
    }

    /** More than usual, or less: each day against the middle of the days it is compared with. */
    private fun List<Triple<String, Double, Double>>.split(): List<Sample> = groupBy { it.first }.flatMap { (block, days) ->
        val middle = days.map { it.second }.sorted().let { it[it.size / 2] }
        days.map { Sample(block, it.second > middle, it.third) }
    }

    /** [notable]: less than this nobody would feel, so it is not said. [alike]: within this it is the same. Null: nothing honest to say. */
    private fun tell(kind: RelationKind, all: List<Sample>, notable: Double, alike: Double, step: Int): Pair<Relation, Double>? {
        // A stretch with only one kind of day compares nothing.
        val blocks = all.groupBy { it.block }.values.filter { b -> b.any { it.on } && b.any { !it.on } }
        val samples = blocks.flatten()
        val on = samples.count { it.on }; val off = samples.size - on
        if (minOf(on, off) < LEAST) return null
        // Each day against its own stretch, and an odd one (a flight, a party) held back so that it does not decide.
        for (b in blocks) { val m = b.map { it.value }.sorted().let { it[it.size / 2] }; b.forEach { it.value -= m } }
        val spread = samples.map { abs(it.value) }.sorted().let { it[it.size / 2] } * 4
        samples.forEach { it.value = it.value.coerceIn(-spread, spread) }
        val values = blocks.map { b -> b.map { it.value }.toDoubleArray() }; val sides = blocks.map { b -> b.map { it.on }.toBooleanArray() }
        // Within each stretch and then together, weighted by what each can say.
        fun difference(v: List<DoubleArray>, s: List<BooleanArray>): Double {
            var sum = 0.0; var weight = 0.0
            for (b in v.indices) {
                var x = 0.0; var y = 0.0; var n = 0; var m = 0
                for (i in v[b].indices) if (s[b][i]) { x += v[b][i]; n++ } else { y += v[b][i]; m++ }
                if (n == 0 || m == 0) continue
                val w = n * m / (n + m).toDouble()
                sum += (x / n - y / m) * w; weight += w
            }
            return if (weight == 0.0) 0.0 else sum / weight
        }
        val seen = difference(values, sides)
        // Always the same shuffles: the answer must not change each time the screen opens.
        val random = Random(7)
        val chance = List(SHUFFLES) { abs(difference(values, sides.map { it.copyOf().also { s -> s.shuffle(random) } })) }
        val unlikely = (chance.count { it >= abs(seen) } + 1) / (SHUFFLES + 1.0)
        // What chance alone would move it: about twice this is how wrong the difference may be.
        val error = chance.sorted()[(SHUFFLES * 0.95).toInt()]
        val shown = (Math.round(seen / step) * step).toInt()
        return when {
            unlikely <= CHANCE && abs(seen) >= notable -> if (seen > 0 || kind == RelationKind.GYM_BEDTIME) Relation(kind, shown, on, off) to abs(seen) / error else null
            minOf(on, off) >= 2 * LEAST && abs(seen) + error <= alike -> Relation(kind, 0, on, off) to 0.5
            else -> null
        }
    }
}
