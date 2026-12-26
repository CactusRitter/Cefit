package com.cefit.app.health

import java.time.ZoneId
import java.time.Instant
import android.content.Context
import com.ce.kit.log.AppLog
import com.cefit.app.data.BodyStore
import com.cefit.app.data.with
import com.cefit.app.think.Sources
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** [allowed]: how many of the kinds of data Cefit may read. */
data class SyncState(val status: HealthStatus = HealthStatus.READY, val allowed: Int = 0, val history: Boolean = false, val background: Boolean = false, val calories: Boolean = false, val reading: Boolean = false, val lastAt: Long = 0) {
    val connected: Boolean get() = status == HealthStatus.READY && allowed > 0
}

/** Brings what is new in Health Connect: the last weeks every time (something may be corrected late), everything the first time. */
class HealthSync(context: Context, private val health: HealthConnect, private val body: BodyStore) {
    // Of this phone only: a backup restored on another one must read that one's Health Connect from the beginning.
    private val prefs = context.getSharedPreferences("health_sync", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(SyncState(lastAt = prefs.getLong(LAST, 0)))
    val state: StateFlow<SyncState> = _state
    private val one = Mutex()

    /** Android only lets Health Connect be read with Cefit on screen, unless it was allowed to do so in the background. */
    private fun mayRead(closed: Boolean, granted: Set<String>) = !closed || HealthConnect.BACKGROUND in granted

    /** [closed]: asked for without Cefit on screen. */
    suspend fun run(closed: Boolean = false) = one.withLock {
        val status = health.status()
        val granted = runCatching { health.granted() }.getOrDefault(emptySet())
        val history = HealthConnect.HISTORY in granted
        val allowed = granted.intersect(HealthConnect.kinds)
        _state.value = _state.value.copy(status = status, allowed = allowed.size, history = history, background = HealthConnect.BACKGROUND in granted, calories = allowed.any { it.endsWith("CALORIES_BURNED") })
        if (status != HealthStatus.READY || allowed.isEmpty() || !mayRead(closed, granted)) return@withLock
        _state.value = _state.value.copy(reading = true)
        try {
            val today = LocalDate.now()
            // Read whole again when something more may be read than the last time.
            val key = (allowed + setOfNotNull(HealthConnect.HISTORY.takeIf { history })).sorted().joinToString()
            val whole = prefs.getString(WHOLE, null) != key
            val from = (if (whole) health.firstDay() else null) ?: today.minusDays(RECENT)
            // Not opened for months: from the last time on, so that no day is left out.
            val last = prefs.getLong(LAST, 0).takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().minusDays(3) } ?: today
            val fresh = health.read(minOf(from, today.minusDays(RECENT), last))
            val kept = prefs.getLong(KEPT, 0).takeIf { it > 0 }?.let(LocalDate::ofEpochDay)
            body.change { it.with(fresh, kept = kept) }
            val known = body.state.value
            // Last night may still have been going on when it was read.
            val nights = Sources.nights(known.sleeps, today).filter { it.day > today.minusDays(if (whole) FIRST_NIGHTS else RECENT) && (it.day !in known.nightPulse || it.day >= today.minusDays(1)) }
            val pulse = health.nightPulse(nights)
            if (pulse.isNotEmpty()) body.change { it.copy(nightPulse = it.nightPulse + pulse) }
            val read = listOf(fresh.weights, fresh.sleeps, fresh.workouts, fresh.steps, fresh.pulse).count { it != null }
            // Fat goes with the weight and calories with each session: they are not readings of their own.
            val asked = allowed.count { !it.endsWith("BODY_FAT") && !it.endsWith("CALORIES_BURNED") }
            val now = System.currentTimeMillis()
            // Nothing could be read: the last time is still the one before, or the days between would be left out.
            if (read > 0) prefs.edit().putLong(LAST, now).apply { if (whole && read >= asked) putString(WHOLE, key) }.apply()
            if (read > 0) _state.value = _state.value.copy(lastAt = now)
            AppLog.i("health", "read from $from: ${fresh.weights?.size} weights, ${fresh.sleeps?.size} sleeps, ${fresh.workouts?.size} workouts, ${fresh.steps?.size} step sources, ${fresh.pulse?.size} days of pulse")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e("health", "could not be read", e)
        } finally {
            _state.value = _state.value.copy(reading = false)
        }
    }

    /**
     * Pulse and calories of the sessions, once it is known which there are (Hevy's too). The last days every time, because the
     * watch may arrive late; the rest once, from the newest back, some at each reading.
     */
    suspend fun efforts(closed: Boolean = false) = one.withLock {
        try {
            if (health.status() != HealthStatus.READY) return@withLock
            val all = health.granted()
            if (!mayRead(closed, all)) return@withLock
            val granted = all.filter { it.endsWith("HEART_RATE") || it.endsWith("CALORIES_BURNED") || it == HealthConnect.HISTORY }
            if (granted.none { it != HealthConnect.HISTORY }) return@withLock
            // With something more allowed, all are looked at again.
            val key = granted.sorted().joinToString() + CHOOSING
            if (prefs.getString(EFFORTS, null) != key) prefs.edit().putString(EFFORTS, key).remove(BACK_TO).apply()
            val backTo = prefs.getLong(BACK_TO, Long.MAX_VALUE)
            val recent = System.currentTimeMillis() - 3 * 86_400_000L
            val known = body.state.value
            val pending = Sources.workouts(known.workouts).filter { it.start < backTo || it.start > recent || it.start !in known.efforts }.sortedByDescending { it.start }.take(AT_ONCE)
            if (pending.isEmpty()) return@withLock
            val read = health.efforts(pending)
            if (read.isEmpty()) return@withLock
            body.efforts(read)
            prefs.edit().putLong(BACK_TO, minOf(backTo, read.keys.min())).apply()
            AppLog.i("health", "${read.size} sessions looked at, ${read.count { it.value.top > 0 }} with pulse, ${read.count { it.value.kcal != null }} with calories")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e("health", "the sessions could not be looked at", e)
        }
    }

    /** Puts back the body of a backup with [put]; the next reading is of everything, and only adds to what the backup brought. */
    suspend fun restoring(put: () -> Unit) = one.withLock {
        prefs.edit().remove(WHOLE).remove(BACK_TO).putLong(KEPT, LocalDate.now().plusDays(1).toEpochDay()).commit()
        put()
    }

    private companion object {
        /** As far back as the relations between data look. */
        const val FIRST_NIGHTS = 120L
        const val AT_ONCE = 200
        const val EFFORTS = "efforts"
        /** Changes with the way of choosing among what the apps wrote, so that all is looked at again. */
        const val CHOOSING = " 2"
        /** The start of the oldest session already looked at. */
        const val BACK_TO = "efforts_back_to"
        const val KEPT = "kept"
        const val RECENT = 35L
        const val LAST = "last"
        const val WHOLE = "whole"
    }
}
