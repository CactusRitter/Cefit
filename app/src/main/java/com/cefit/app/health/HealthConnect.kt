package com.cefit.app.health

import android.content.Context
import android.content.Intent
import android.health.connect.HealthConnectException
import android.health.connect.HealthConnectManager
import android.health.connect.ReadRecordsRequestUsingFilters
import android.health.connect.ReadRecordsResponse
import android.health.connect.TimeInstantRangeFilter
import android.health.connect.datatypes.StepsRecord as PlatformSteps
import android.net.Uri
import android.os.Build
import android.os.OutcomeReceiver
import androidx.annotation.RequiresApi
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.ce.kit.log.AppLog
import com.cefit.app.data.DayPulse
import com.cefit.app.data.Effort
import com.cefit.app.data.Fresh
import com.cefit.app.data.From
import com.cefit.app.data.Kind
import com.cefit.app.data.Sleep
import com.cefit.app.data.WeighIn
import com.cefit.app.data.Workout
import com.cefit.app.files.Hevy
import com.cefit.app.think.Burn
import com.cefit.app.think.Efforts
import com.cefit.app.think.Night
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Period
import java.time.ZoneId
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.reflect.KClass
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine

enum class HealthStatus { READY, NEEDS_UPDATE, MISSING }

/** Health Connect, the place of Android where the watch, the scale and Hevy leave their data. Cefit only reads. */
class HealthConnect(private val context: Context) {
    fun status(): HealthStatus = when (HealthConnectClient.getSdkStatus(context)) {
        HealthConnectClient.SDK_AVAILABLE -> HealthStatus.READY
        HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> HealthStatus.NEEDS_UPDATE
        else -> HealthStatus.MISSING
    }

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    /** What is asked for: the kinds of data and, where this phone has it, what is older than 30 days. */
    fun wanted(): Set<String> = kinds + setOfNotNull(HISTORY.takeIf { hasHistory() })

    /** To read with Cefit closed, for the device that sends to the others. Null where Android does not have it. */
    fun background(): String? = BACKGROUND.takeIf {
        status() == HealthStatus.READY && client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
    }

    private fun hasHistory() =
        client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_HISTORY) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE

    suspend fun granted(): Set<String> = if (status() != HealthStatus.READY) emptySet() else client.permissionController.getGrantedPermissions()

    /** Health Connect's own settings, or its page in the store where it is an app that is missing or old. */
    fun openSettings() {
        val intent = if (status() == HealthStatus.READY) HealthConnectClient.getHealthConnectManageDataIntent(context)
        else Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata"))
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { AppLog.e("health", "settings did not open", it) }
    }

    /**
     * Reads everything from [from] until now. What has no permission or fails comes back as null and the rest goes on: one
     * kind that cannot be read must not empty the others.
     */
    suspend fun read(from: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Fresh {
        val allowed = granted()
        val since = from.atStartOfDay(zone).toInstant()
        val now = Instant.now()
        suspend fun <T> kind(type: KClass<out Record>, block: suspend () -> T): T? {
            if (HealthPermission.getReadPermission(type) !in allowed) return null
            return try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e("health", "${type.simpleName} could not be read", e)
                null
            }
        }
        val today = LocalDate.now(zone)
        return Fresh(
            from,
            weights = kind(WeightRecord::class) { weights(since, now, HealthPermission.getReadPermission(BodyFatRecord::class) in allowed) },
            sleeps = kind(SleepSessionRecord::class) { all(SleepSessionRecord::class, since, now).map(::sleep) },
            workouts = kind(ExerciseSessionRecord::class) { all(ExerciseSessionRecord::class, since, now).map(::workout) },
            steps = kind(StepsRecord::class) { steps(since, now, zone) },
            pulse = kind(HeartRateRecord::class) { pulse(from, today) },
        )
    }

    /** The average pulse of each night, for the nights asked for (those not known yet). */
    suspend fun nightPulse(nights: List<Night>): Map<LocalDate, Int> {
        if (nights.isEmpty() || HealthPermission.getReadPermission(HeartRateRecord::class) !in granted()) return emptyMap()
        val found = mutableMapOf<LocalDate, Int>()
        for (night in nights) {
            val range = TimeRangeFilter.between(Instant.ofEpochMilli(night.start), Instant.ofEpochMilli(night.end))
            val average = try {
                client.aggregate(AggregateRequest(setOf(HeartRateRecord.BPM_AVG), range))[HeartRateRecord.BPM_AVG]
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e("health", "pulse of a night could not be read", e)
                break
            }
            if (average != null) found[night.day] = average.toInt()
        }
        return found
    }

    /**
     * Pulse and calories of [sessions], one by one and beat by beat: the totals of a day mix the exercise with everything else.
     * Stops at the first that fails (Health Connect only answers so many questions in a while); the next reading goes on from there.
     */
    suspend fun efforts(sessions: List<Workout>): Map<Long, Effort> {
        val allowed = granted()
        fun may(type: KClass<out Record>) = HealthPermission.getReadPermission(type) in allowed
        val found = linkedMapOf<Long, Effort>()
        // Who writes calories and how many in an hour: without it nobody could tell where an odd amount comes from.
        val rates = sortedMapOf<String, MutableList<Double>>()
        for (w in sessions) {
            val from = Instant.ofEpochMilli(w.start); val to = Instant.ofEpochMilli(w.end)
            try {
                val beats = if (!may(HeartRateRecord::class)) emptyList()
                else all(HeartRateRecord::class, from, to).flatMap { r -> r.samples.map { it.time.toEpochMilli() to it.beatsPerMinute.toInt() } }.filter { it.first in w.start until w.end }
                val burns = buildList {
                    if (may(ActiveCaloriesBurnedRecord::class)) all(ActiveCaloriesBurnedRecord::class, from, to).forEach { add(Burn(it.startTime.toEpochMilli(), it.endTime.toEpochMilli(), it.energy.inKilocalories, it.metadata.dataOrigin.packageName, true)) }
                    if (may(TotalCaloriesBurnedRecord::class)) all(TotalCaloriesBurnedRecord::class, from, to).forEach { add(Burn(it.startTime.toEpochMilli(), it.endTime.toEpochMilli(), it.energy.inKilocalories, it.metadata.dataOrigin.packageName, false)) }
                }
                val pulse = Efforts.minutes(w.start, w.end, beats)
                val kcal = Efforts.kcal(w.start, w.end, burns, if (w.source == From.HEVY || w.source == From.HEVY_FILE) HEVY else w.source)
                burns.filter { it.end > it.start }.forEach { rates.getOrPut("${it.source} ${if (it.active) "active" else "total"}, pieces of ${if (it.end - it.start > (w.end - w.start) * 3) "a longer time" else "the session"}") { mutableListOf() } += it.kcal * 3_600_000 / (it.end - it.start) }
                found[w.start] = if (pulse.all { it == 0 }) Effort(kcal = kcal) else Effort(pulse, beats.maxOf { it.second }, kcal)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e("health", "a session could not be read", e)
                break
            }
        }
        rates.forEach { (who, all) -> AppLog.i("health", "calories by $who: ${all.size}, ${all.sorted()[all.size / 2].roundToInt()} kcal/h in the middle") }
        return found
    }

    /** The first day with something in Health Connect. */
    suspend fun firstDay(zone: ZoneId = ZoneId.systemDefault()): LocalDate? {
        val allowed = granted()
        suspend fun <T : Record> first(type: KClass<T>, at: (T) -> Instant): Instant? {
            if (HealthPermission.getReadPermission(type) !in allowed) return null
            return runCatching { client.readRecords(ReadRecordsRequest(type, TimeRangeFilter.after(Instant.EPOCH), pageSize = 1)).records.firstOrNull()?.let(at) }.getOrNull()
        }
        return listOfNotNull(
            first(WeightRecord::class) { it.time }, first(SleepSessionRecord::class) { it.startTime }, first(ExerciseSessionRecord::class) { it.startTime },
            first(StepsRecord::class) { it.startTime }, first(HeartRateRecord::class) { it.startTime },
        ).minOrNull()?.atZone(zone)?.toLocalDate()
    }

    /**
     * Google's library refuses a whole page when one record of it is odd (it ends when it starts, say). Then the stretch is
     * read in halves, down to the odd one, which is the only one left out.
     */
    private suspend fun <T : Record> each(type: KClass<T>, from: Instant, to: Instant, one: (T) -> Unit) {
        val found = mutableListOf<T>()
        try {
            var page: String? = null
            do {
                val answer = client.readRecords(ReadRecordsRequest(type, TimeRangeFilter.between(from, to), pageSize = 1000, pageToken = page))
                found += answer.records
                page = answer.pageToken
            } while (!page.isNullOrEmpty())
        } catch (e: IllegalArgumentException) {
            val half = Duration.between(from, to).dividedBy(2)
            if (half < Duration.ofSeconds(1)) { AppLog.e("health", "an odd ${type.simpleName} was left out", e); return }
            each(type, from, from + half, one)
            each(type, from + half, to, one)
            return
        }
        found.forEach(one)
    }

    /** Steps straight from Android, which has them inside since version 14: there are tens of thousands, and it takes the odd ones too. */
    @RequiresApi(34)
    private suspend fun eachSteps(from: Instant, to: Instant, one: (String, Instant, Int) -> Unit) {
        val manager = context.getSystemService(HealthConnectManager::class.java)
        var page = -1L
        do {
            val request = ReadRecordsRequestUsingFilters.Builder(PlatformSteps::class.java)
                .setTimeRangeFilter(TimeInstantRangeFilter.Builder().setStartTime(from).setEndTime(to).build()).setPageSize(5000)
                .apply { if (page != -1L) setPageToken(page) }.build()
            val answer = suspendCancellableCoroutine<ReadRecordsResponse<PlatformSteps>> { go ->
                manager.readRecords(request, Dispatchers.IO.asExecutor(), object : OutcomeReceiver<ReadRecordsResponse<PlatformSteps>, HealthConnectException> {
                    override fun onResult(result: ReadRecordsResponse<PlatformSteps>) = go.resume(result)
                    override fun onError(error: HealthConnectException) = go.resumeWithException(error)
                })
            }
            answer.records.forEach { r -> r.metadata.dataOrigin.packageName?.let { one(it, r.startTime, r.count.toInt()) } }
            page = answer.nextPageToken
        } while (page != -1L)
    }

    private suspend fun <T : Record> all(type: KClass<T>, from: Instant, to: Instant): List<T> = buildList { each(type, from, to) { add(it) } }

    /** Weight and fat arrive as two records of the same moment. */
    private suspend fun weights(from: Instant, to: Instant, withFat: Boolean): List<WeighIn> {
        val fats = if (withFat) all(BodyFatRecord::class, from, to).groupBy { it.metadata.dataOrigin.packageName } else emptyMap()
        return all(WeightRecord::class, from, to).map { w ->
            val app = w.metadata.dataOrigin.packageName
            fun BodyFatRecord.away() = abs(time.toEpochMilli() - w.time.toEpochMilli())
            val fat = fats[app]?.minByOrNull { it.away() }?.takeIf { it.away() < 5 * 60_000 }
            WeighIn(w.time.toEpochMilli(), (w.weight.inKilograms * 100).roundToInt() / 100.0, fat?.percentage?.value?.takeIf { it > 0 }, app)
        }
    }

    private fun sleep(r: SleepSessionRecord): Sleep {
        fun minutes(vararg kinds: Int) =
            r.stages.filter { it.stage in kinds }.sumOf { (it.endTime.toEpochMilli() - it.startTime.toEpochMilli()) / 60_000.0 }.roundToInt()
        val up = intArrayOf(SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED)
        return Sleep(
            r.startTime.toEpochMilli(), r.endTime.toEpochMilli(),
            deep = minutes(SleepSessionRecord.STAGE_TYPE_DEEP),
            light = minutes(SleepSessionRecord.STAGE_TYPE_LIGHT, SleepSessionRecord.STAGE_TYPE_SLEEPING),
            rem = minutes(SleepSessionRecord.STAGE_TYPE_REM),
            awake = minutes(*up),
            // Turning over is not waking up.
            wakings = r.stages.count { it.stage in up && it.endTime.epochSecond - it.startTime.epochSecond >= 5 * 60 },
            source = r.metadata.dataOrigin.packageName,
        )
    }

    private fun workout(r: ExerciseSessionRecord): Workout {
        val exercises = r.notes?.let(Hevy::notes).orEmpty()
        return Workout(
            r.startTime.toEpochMilli(), r.endTime.toEpochMilli(), if (exercises.isNotEmpty()) Kind.GYM else kind(r.exerciseType),
            r.title?.trim()?.ifEmpty { null }, exercises, r.metadata.dataOrigin.packageName,
        )
    }

    /**
     * Steps of each day and each app, apart: which one counts is decided later ([com.cefit.app.think.Sources]). Added up
     * here and not by Health Connect, whose totals leave out the apps that are not in its own list of priorities.
     */
    private suspend fun steps(from: Instant, to: Instant, zone: ZoneId): Map<String, Map<LocalDate, Int>> {
        val found = mutableMapOf<String, MutableMap<LocalDate, Int>>()
        fun add(app: String, at: Instant, count: Int) { found.getOrPut(app) { mutableMapOf() }.merge(at.atZone(zone).toLocalDate(), count, Int::plus) }
        if (Build.VERSION.SDK_INT >= 34) eachSteps(from, to, ::add)
        else each(StepsRecord::class, from, to) { add(it.metadata.dataOrigin.packageName, it.startTime, it.count.toInt()) }
        return found
    }

    private suspend fun pulse(from: LocalDate, to: LocalDate): Map<LocalDate, DayPulse> =
        perDay(from, to) { AggregateGroupByPeriodRequest(setOf(HeartRateRecord.BPM_MIN, HeartRateRecord.BPM_AVG, HeartRateRecord.BPM_MAX), it, Period.ofDays(1)) }.mapNotNull { day ->
            val low = day.result[HeartRateRecord.BPM_MIN] ?: return@mapNotNull null
            day.startTime.toLocalDate() to DayPulse(low.toInt(), (day.result[HeartRateRecord.BPM_AVG] ?: low).toInt(), (day.result[HeartRateRecord.BPM_MAX] ?: low).toInt())
        }.toMap()

    /** Day by day, a year at a time: Health Connect does not answer about many more days at once. */
    private suspend fun perDay(from: LocalDate, to: LocalDate, request: (TimeRangeFilter) -> AggregateGroupByPeriodRequest) = buildList {
        var start = from
        while (start <= to) {
            val end = minOf(start.plusDays(365), to.plusDays(1))
            addAll(client.aggregateGroupByPeriod(request(TimeRangeFilter.between(start.atTime(LocalTime.MIN), end.atTime(LocalTime.MIN)))))
            start = end
        }
    }

    companion object {
        const val BACKGROUND = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND
        const val HISTORY = HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY
        /** The calories of what Hevy's service or its file brought are the ones its app writes here. */
        private const val HEVY = "com.hevy"
        val kinds: Set<String> = listOf(
            WeightRecord::class, BodyFatRecord::class, StepsRecord::class, SleepSessionRecord::class, HeartRateRecord::class, ExerciseSessionRecord::class,
            ActiveCaloriesBurnedRecord::class, TotalCaloriesBurnedRecord::class,
        ).map { HealthPermission.getReadPermission(it) }.toSet()

        internal fun kind(type: Int): Kind = when (type) {
            ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING, ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING,
            ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS -> Kind.GYM
            ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> Kind.WALK
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> Kind.RUN
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING, ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY -> Kind.BIKE
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL, ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_OPEN_WATER -> Kind.SWIM
            ExerciseSessionRecord.EXERCISE_TYPE_DANCING -> Kind.DANCE
            ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> Kind.HIKE
            ExerciseSessionRecord.EXERCISE_TYPE_YOGA, ExerciseSessionRecord.EXERCISE_TYPE_PILATES,
            ExerciseSessionRecord.EXERCISE_TYPE_STRETCHING -> Kind.STRETCH
            else -> Kind.SPORT
        }
    }
}
