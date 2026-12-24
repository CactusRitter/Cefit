package com.cefit.app.data

import android.util.AtomicFile
import com.ce.kit.log.AppLog
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/**
 * One file with one thing in it, held in memory. Every change is written at once and whole (a power cut leaves the old
 * file, never half of the new one). A file that cannot be read is set aside, not written over: what is in it is
 * somebody's only copy.
 */
open class JsonStore<T : Any>(private val file: File, empty: T, private val scope: CoroutineScope, private val read: (JSONObject) -> T, private val write: (T) -> JSONObject) {
    private val _state = MutableStateFlow(empty)
    val state: StateFlow<T> = _state
    private val wanted = Channel<Unit>(Channel.CONFLATED)
    private val writing = Mutex()
    private var loaded = false

    /** What is here comes from another device: only [restore] changes it. */
    @Volatile var frozen = false

    /** Call it once, off the main thread, before anything else. */
    fun load() {
        if (loaded) return
        if (file.exists() || File(file.path + ".bak").exists() || File(file.path + ".new").exists()) {
            try {
                _state.value = read(JSONObject(AtomicFile(file).readFully().toString(Charsets.UTF_8)))
            } catch (e: Exception) {
                AppLog.e("store", "${file.name} could not be read, set aside", e)
                file.renameTo(File(file.path + ".unreadable-" + System.currentTimeMillis()))
            }
        }
        loaded = true
        scope.launch(Dispatchers.IO) { for (now in wanted) flush() }
    }

    /** Some time the file could not be read: it is still there, set aside, and what goes with it must stay too. */
    val damaged: Boolean get() = file.parentFile?.list()?.any { it.startsWith(file.name + ".unreadable-") } == true

    fun change(edit: (T) -> T) {
        if (!frozen) set(edit)
    }

    private fun set(edit: (T) -> T) {
        check(loaded) { "${file.name} is not loaded yet" }
        _state.update(edit)
        wanted.trySend(Unit)
    }

    /** Writes what there is now; [change] already asks for it by itself. */
    suspend fun flush() = writing.withLock {
        val atomic = AtomicFile(file)
        val out = atomic.startWrite()
        try {
            out.write(write(_state.value).toString().toByteArray(Charsets.UTF_8))
            atomic.finishWrite(out)
        } catch (e: Exception) {
            atomic.failWrite(out)
            AppLog.e("store", "${file.name} could not be written", e)
        }
    }

    fun export(): JSONObject = write(_state.value)

    /** Puts the [json] of a backup, or of the device that writes, in place of what there is; throws, and changes nothing, if it cannot be read. */
    fun restore(json: JSONObject) { val new = read(json); set { new } }
}
