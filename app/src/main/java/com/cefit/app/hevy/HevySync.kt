package com.cefit.app.hevy

import android.content.Context
import com.ce.kit.auth.TokenStore
import com.ce.kit.log.AppLog
import com.cefit.app.data.BodyStore
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class HevyProblem { KEY, CONNECTION }

/** [progress] goes from 0 to 1 during the first reading, which brings every workout; null the rest of the time. */
data class HevyState(val connected: Boolean = false, val reading: Boolean = false, val progress: Float? = null, val lastAt: Long = 0, val problem: HevyProblem? = null)

/**
 * Workouts straight from Hevy, for whoever has its Pro and a key: also those done on another phone, and the corrected ones.
 * The key stays encrypted on this phone and goes in no backup.
 */
class HevySync(context: Context, private val api: HevyApi, private val body: BodyStore) {
    private val keys = TokenStore(context, "cefit_hevy", "hevy_key")
    private val prefs = context.getSharedPreferences("hevy_sync", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(HevyState())
    val state: StateFlow<HevyState> = _state
    private val one = Mutex()

    /** Off the main thread: it opens the phone's key store. */
    fun load() { _state.value = HevyState(connected = keys.loadSecret(ACCOUNT) != null, lastAt = prefs.getLong(LAST, 0)) }

    /** Tries [key] and, if Hevy takes it, keeps it and reads everything. */
    suspend fun connect(key: String) = one.withLock {
        val clean = key.trim()
        reading {
            api.count(clean)
            keys.saveSecret(ACCOUNT, clean)
            prefs.edit().clear().apply()
            _state.value = _state.value.copy(connected = true)
            read(clean)
        }
    }

    /** What changed since the last time. Nothing happens without a key. */
    suspend fun run() = one.withLock {
        val key = keys.loadSecret(ACCOUNT) ?: return@withLock
        reading { read(key) }
    }

    /** After a backup was restored: the next time everything is read again, not only what changed since the last one. */
    suspend fun again() = one.withLock { prefs.edit().remove(LAST).apply() }

    /** Forgets the key. The workouts stay: they are the person's. */
    fun forget() {
        keys.clear(ACCOUNT)
        prefs.edit().clear().apply()
        _state.value = HevyState()
    }

    private suspend fun read(key: String) {
        // Taken before asking: what is written meanwhile is read the next time.
        val now = System.currentTimeMillis()
        val since = prefs.getLong(LAST, 0)
        if (since == 0L) {
            val all = api.all(key) { _state.value = _state.value.copy(progress = it) }
            body.hevy(all)
            AppLog.i("hevy", "read ${all.size} workouts")
        } else {
            val changes = api.changes(key, Instant.ofEpochMilli(since))
            if (changes.updated.isNotEmpty() || changes.deleted.isNotEmpty()) {
                body.hevy(changes.updated, changes.deleted)
                AppLog.i("hevy", "${changes.updated.size} changed, ${changes.deleted.size} deleted")
            }
        }
        prefs.edit().putLong(LAST, now).apply()
        muscles(key)
        _state.value = _state.value.copy(lastAt = now)
    }

    /** Asked for when there is an exercise it has not been asked about. Without it the workouts are just as good. */
    private suspend fun muscles(key: String) {
        val data = body.state.value
        val names = data.workouts.flatMap { w -> w.exercises.map { it.name } }.toSet()
        if ((names - data.muscles.keys - prefs.getStringSet(ASKED, null).orEmpty()).isEmpty()) return
        try {
            body.muscles(api.muscles(key).filterKeys { it in names })
            prefs.edit().putStringSet(ASKED, names).apply()
        } catch (e: IOException) {
            AppLog.e("hevy", "the muscles could not be read", e)
        }
    }

    private suspend fun reading(block: suspend () -> Unit) {
        _state.value = _state.value.copy(reading = true, problem = null)
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            AppLog.e("hevy", "could not be read", e)
            _state.value = _state.value.copy(problem = if (e is HevyKeyException) HevyProblem.KEY else HevyProblem.CONNECTION)
        } finally {
            _state.value = _state.value.copy(reading = false, progress = null)
        }
    }

    private companion object {
        const val ACCOUNT = "hevy"
        const val LAST = "last"
        const val ASKED = "asked_muscles"
    }
}
