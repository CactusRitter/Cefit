package com.cefit.app.data

import android.content.Context
import com.cefit.app.files.Csv
import com.cefit.app.files.Hevy
import com.cefit.app.files.Renpho
import com.cefit.app.think.DayWeight
import com.cefit.app.think.Efforts
import com.cefit.app.think.Night
import com.cefit.app.think.ScaleFit
import com.cefit.app.think.Spent
import com.cefit.app.think.Sources
import com.cefit.app.think.Weights
import com.cefit.app.think.Works
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope

/** Everything about the body exactly as it arrived, each record with the app it came from. What to believe is decided by [BodyView]. */
data class BodyData(
    val weights: List<WeighIn> = emptyList(),
    val sleeps: List<Sleep> = emptyList(),
    val workouts: List<Workout> = emptyList(),
    /** Per app, because several count the same steps. */
    val steps: Map<String, Map<LocalDate, Int>> = emptyMap(),
    val pulse: Map<LocalDate, DayPulse> = emptyMap(),
    /** The average pulse while asleep, by the day the night ends on. */
    val nightPulse: Map<LocalDate, Int> = emptyMap(),
    val waists: List<Waist> = emptyList(),
    val fit: ScaleFit? = null,
    /** By the start of the session it belongs to. */
    val efforts: Map<Long, Effort> = emptyMap(),
    /** What each exercise works, as Hevy says it, by its name. */
    val muscles: Map<String, Works> = emptyMap(),
) {
    val isEmpty: Boolean get() = weights.isEmpty() && sleeps.isEmpty() && workouts.isEmpty() && steps.isEmpty() && pulse.isEmpty() && waists.isEmpty()
}

/** What one reading of Health Connect brought, from the day [from] on. Null: that kind could not be read (no permission, an error). */
data class Fresh(
    val from: LocalDate,
    val weights: List<WeighIn>? = null,
    val sleeps: List<Sleep>? = null,
    val workouts: List<Workout>? = null,
    val steps: Map<String, Map<LocalDate, Int>>? = null,
    val pulse: Map<LocalDate, DayPulse>? = null,
)

/**
 * Puts a reading in: it replaces what Health Connect had given before (so what was corrected or deleted there changes here
 * too), of each app and only from the first thing that app still has there. Cefit is where all of this is kept: an app that
 * was removed, or a Health Connect that was emptied, takes nothing away from here. What was written by hand and what came
 * from files stay, and before [kept], the day a backup was restored, nothing is taken out.
 */
fun BodyData.with(fresh: Fresh, zone: ZoneId = ZoneId.systemDefault(), kept: LocalDate? = null): BodyData {
    fun <T> Map<LocalDate, T>.renew(new: Map<LocalDate, T>): Map<LocalDate, T> {
        val again = new.filterKeys { it >= fresh.from }
        val first = again.keys.minOrNull() ?: return this
        return filterKeys { it < first || (kept != null && it < kept) } + again
    }
    val keptUntil = kept?.atStartOfDay(zone)?.toInstant()?.toEpochMilli() ?: 0
    val since = fresh.from.atStartOfDay(zone).toInstant().toEpochMilli()
    fun <T> List<T>.renew(new: List<T>?, at: (T) -> Long, source: (T) -> String): List<T> =
        if (new == null) this else {
            val again = new.filter { at(it) >= since }
            val first = again.groupBy(source).mapValues { (_, l) -> l.minOf(at) }
            (filter { !From.healthConnect(source(it)) || at(it) < (first[source(it)] ?: Long.MAX_VALUE) || at(it) < keptUntil } + again).distinct().sortedBy(at)
        }
    return copy(
        weights = weights.renew(fresh.weights, { it.at }, { it.source }),
        // By its start, as Health Connect looks for them: the night that was already going on at the first midnight is not read again.
        sleeps = sleeps.renew(fresh.sleeps, { it.start }, { it.source }),
        workouts = workouts.renew(fresh.workouts, { it.start }, { it.source }),
        steps = fresh.steps?.let { new ->
            (steps.keys + new.keys).associateWith { app -> steps[app].orEmpty().renew(new[app].orEmpty()) }.filterValues { it.isNotEmpty() }
        } ?: steps,
        pulse = fresh.pulse?.let { pulse.renew(it) } ?: pulse,
    )
}

/** The kinds of data that may come from more than one app, for "where each thing comes from" in Settings. */
enum class Source { STEPS, SLEEP }

/** The body as it is shown: one weigh-in a day, one night a day, steps from one app and no exercise twice. */
class BodyView(val raw: BodyData, val today: LocalDate, chosen: Map<Source, String>, zone: ZoneId = ZoneId.systemDefault()) {
    val weights: List<DayWeight> = Weights.daily(raw.weights, zone)
    val nights: List<Night> = Sources.nights(raw.sleeps, today, zone, chosen[Source.SLEEP])
    val workouts: List<Workout> = Sources.workouts(raw.workouts)
    val steps: Map<LocalDate, Int> = Sources.steps(raw.steps, today, chosen[Source.STEPS])
    val gym: List<Workout> = workouts.filter { it.kind == Kind.GYM }
    val waists: List<Waist> = raw.waists.sortedBy { it.day }

    /** The apps that have each kind of data, the one in use first. */
    val sources: Map<Source, List<String>> = mapOf(
        Source.STEPS to Sources.rank(raw.steps.mapValues { it.value.keys }, today, chosen[Source.STEPS]),
        Source.SLEEP to Sources.rank(raw.sleeps.groupBy { it.source }.mapValues { (_, l) -> l.map { Instant.ofEpochMilli(it.end).atZone(zone).toLocalDate() }.toSet() }, today, chosen[Source.SLEEP]),
    )

    fun effort(w: Workout): Effort? = raw.efforts[w.start]

    /** The calories of a session, with what one weighed then. */
    fun spent(w: Workout, age: Int?): Spent? = Efforts.spent(w, effort(w), kilos(w), age, usual[w.kind])

    private val zone = zone
    private val usual: Map<Kind, Double> by lazy { Efforts.usual(workouts, ::effort, ::kilos) }
    private fun kilos(w: Workout): Double? {
        val day = Instant.ofEpochMilli(w.start).atZone(zone).toLocalDate()
        return (weights.lastOrNull { it.day <= day } ?: weights.firstOrNull())?.kg
    }

    fun workoutsOn(day: LocalDate, zone: ZoneId = ZoneId.systemDefault()) = workouts.filter { Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() == day }
}

/** What a file brought. */
sealed interface Brought {
    class Weights(val count: Int, val from: LocalDate, val to: LocalDate, val learned: Boolean, val heightCm: Int?) : Brought
    class Workouts(val count: Int, val from: LocalDate, val to: LocalDate) : Brought
    data object Unknown : Brought
    data object Empty : Brought
}

class BodyStore(context: Context, scope: CoroutineScope) :
    JsonStore<BodyData>(File(context.filesDir, "body.json"), BodyData(), scope, Json::body, Json::body) {

    fun weigh(kg: Double, at: Long = System.currentTimeMillis()) = change { it.copy(weights = (it.weights + WeighIn(at, kg, null, From.HAND)).sortedBy { w -> w.at }) }

    /** Only what was written here can be taken out: the rest belongs to the app that wrote it. */
    fun forget(at: Long) = change { it.copy(weights = it.weights.filterNot { w -> w.at == at && w.source == From.HAND }) }

    fun measure(waist: Waist) = change { it.copy(waists = (it.waists.filter { w -> w.day != waist.day } + waist).sortedBy { w -> w.day }) }
    fun forget(waist: Waist) = change { it.copy(waists = it.waists - waist) }

    /** Everything Hevy's service has, in place of what it had given before. */
    fun hevy(all: List<Workout>) = change { it.copy(workouts = (it.workouts.filter { w -> w.source != From.HEVY } + all).sortedBy { w -> w.start }) }

    /** What was read of some sessions. Where there is nothing to read any more, what was known stays. */
    fun efforts(read: Map<Long, Effort>) = change { b ->
        b.copy(efforts = b.efforts + read.mapValues { (start, new) ->
            val old = b.efforts[start] ?: return@mapValues new
            (if (new.pulse.count { it > 0 } >= old.pulse.count { it > 0 }) new else old).copy(kcal = new.kcal ?: old.kcal)
        })
    }

    fun muscles(known: Map<String, Works>) = change { it.copy(muscles = it.muscles + known) }

    /** Only what changed there: new and corrected ones, and the ids of the deleted ones. */
    fun hevy(updated: List<Workout>, deleted: List<String>) {
        val gone = deleted.toSet() + updated.mapNotNull { it.id }
        change { it.copy(workouts = (it.workouts.filterNot { w -> w.source == From.HEVY && w.id in gone } + updated).sortedBy { w -> w.start }) }
    }

    /** A file exported by RENPHO Health or Hevy, recognised by its first line. Reading it twice adds nothing. */
    fun bring(text: String, zone: ZoneId = ZoneId.systemDefault()): Brought {
        val rows = Csv.rows(text)
        val header = rows.firstOrNull() ?: return Brought.Unknown
        fun Long.day() = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()
        return when {
            Hevy.recognises(header) -> {
                val list = Hevy.read(rows, zone)
                if (list.isEmpty()) return Brought.Empty
                change { b -> b.copy(workouts = (b.workouts.filter { w -> w.source != From.HEVY_FILE || list.none { it.start == w.start } } + list).sortedBy { it.start }) }
                Brought.Workouts(list.size, list.first().start.day(), list.last().start.day())
            }
            Renpho.recognises(header) -> {
                val file = Renpho.read(rows, zone)
                if (file.weighIns.isEmpty()) return Brought.Empty
                change { b ->
                    // Weigh-ins that Health Connect already gave (the same minute and the same weight) are not written twice.
                    val new = file.weighIns.filter { w -> b.weights.none { abs(it.at - w.at) < 120_000 && abs(it.kg - w.kg) < 0.1 } }
                    b.copy(weights = (b.weights + new).sortedBy { it.at }, fit = file.fit ?: b.fit)
                }
                Brought.Weights(file.weighIns.size, file.weighIns.first().at.day(), file.weighIns.last().at.day(), file.fit != null, file.heightCm)
            }
            else -> Brought.Unknown
        }
    }
}
