package com.cefit.app.share

import android.content.Context
import android.net.Uri
import com.ce.kit.log.AppLog
import com.ce.kit.net.Box
import com.ce.kit.net.BoxGoneException
import com.ce.kit.net.BoxKey
import com.ce.kit.share.PhoneSecrets
import com.ce.kit.share.Secrets
import com.ce.kit.share.deviceName
import com.cefit.app.CefitApp
import com.cefit.app.data.Backup
import com.cefit.app.data.Backup.Section
import com.cefit.app.data.Json
import com.cefit.app.data.JsonStore
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONObject

/** One device writes and the others are its mirror: with a single one writing, there is never anything to put together. */
enum class Role { ALONE, WRITES, READS }

enum class ShareProblem { CONNECTION, GONE, KEY }

/** [lastAt]: when this device last sent or asked. [from] and [sentAt], for the one that reads: which device writes, and when it last sent. */
data class ShareState(
    val role: Role = Role.ALONE, val busy: Boolean = false, val lastAt: Long = 0, val problem: ShareProblem? = null, val from: String? = null, val sentAt: Long = 0,
)

/**
 * The same data on every device of the person. The one that writes puts each part, sealed, in a box of the server as soon as
 * it changes; the others take from it what is new. Nothing leaves the device unsealed, and the key only goes in the code
 * one device shows to another.
 */
class Share(private val app: CefitApp, private val http: OkHttpClient, private val base: String, private val appKey: String, private val keys: Secrets = PhoneSecrets(app, "cefit_share", "share_key"), private val plan: (Boolean) -> Unit = { ShareWorker.plan(app, it) }) {
    private val prefs = app.getSharedPreferences("share", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(told())
    val state: StateFlow<ShareState> = _state
    private val one = Mutex()
    /** What was here before this device became a mirror; it comes back when it stops being one. */
    private val own = File(app.filesDir, "own-before-reading.zip")
    private val stores: List<JsonStore<*>> get() = listOf(app.body, app.meals, app.recipes, app.plan)

    /** False in a build without the server's address. */
    val possible: Boolean get() = base.isNotEmpty() && appKey.isNotEmpty()
    val reads: Boolean get() = state.value.role == Role.READS

    init { freeze() }

    private fun told() = ShareState(
        Role.entries.firstOrNull { it.name == prefs.getString(ROLE, null) } ?: Role.ALONE,
        lastAt = prefs.getLong(LAST, 0), from = prefs.getString(FROM, null), sentAt = prefs.getLong(SENT_AT, 0),
    )

    /** On a mirror nothing is written, whatever the screens may let through. */
    private fun freeze() { val still = prefs.getString(ROLE, null) == Role.READS.name; stores.forEach { it.frozen = still } }

    private fun key(): BoxKey? = keys.load(KEY)?.let { BoxKey.of(it, APP) }
    private fun box(key: BoxKey) = Box(http, base, appKey, key, keys.load(WRITER))

    /** What another device scans to read from this one. */
    suspend fun code(): String? = withContext(Dispatchers.IO) { key()?.code(APP) }

    /** This device is the one that writes: makes the box and sends everything. False if it could not. */
    suspend fun write(): Boolean {
        app.awaitReady()
        one.withLock {
            if (state.value.role != Role.ALONE) return@withLock
            working {
                val key = BoxKey.new(); val writer = BoxKey.encode(BoxKey.random(32))
                Box(http, base, appKey, key, writer).create()
                keys.save(KEY, key.code(APP)); keys.save(WRITER, writer)
                begin(Role.WRITES)
            }
        }
        if (state.value.role == Role.WRITES) { sync(); plan(true) }
        return state.value.role == Role.WRITES
    }

    /** This device becomes a mirror of the one that showed [code]. What it had is set aside. False if [code] is not one of ours. */
    suspend fun read(code: String): Boolean {
        val key = BoxKey.of(code, APP) ?: return false
        app.awaitReady()
        one.withLock {
            if (state.value.role != Role.ALONE) return@withLock
            working {
                // Before anything is touched: is it there, and can it be opened?
                val box = Box(http, base, appKey, key)
                box.list(); box.get(ABOUT)
                app.backup.export(Uri.fromFile(own), Section.entries.toSet())
                keys.save(KEY, key.code(APP))
                app.settings.setReminder(false)
                begin(Role.READS)
            }
        }
        if (reads) sync()
        return true
    }

    private fun begin(role: Role) {
        prefs.edit().clear().putString(ROLE, role.name).commit()
        freeze()
        _state.value = told().copy(busy = true)
    }

    /** Stops sharing. The one that writes empties the box for everybody ([BoxGoneException] is as good); a mirror gets back what it had. */
    suspend fun stop() {
        one.withLock {
            val was = state.value.role
            val key = withContext(Dispatchers.IO) { key() }
            var done = was == Role.ALONE
            working {
                if (was == Role.WRITES && key != null) try { box(key).erase() } catch (_: BoxGoneException) { }
                done = true
            }
            if (!done) return
            keys.clear(KEY); keys.clear(WRITER)
            prefs.edit().clear().commit()
            freeze()
            _state.value = told()
            plan(false)
            if (was == Role.READS && own.exists()) {
                try {
                    app.backup.import(Uri.fromFile(own), Section.entries.toSet() - Section.SETTINGS)
                    stores.forEach { it.flush() }
                    own.delete()
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    AppLog.e("share", "what was here before could not be put back", e)
                }
            }
        }
        app.refresh()
    }

    /** Sends or brings what is new. Returns false when it should be tried again later. */
    suspend fun sync(): Boolean {
        app.awaitReady()
        return one.withLock {
            val role = state.value.role
            if (role == Role.ALONE) return@withLock true
            var done = false
            working {
                val key = key() ?: throw NoKey()
                if (role == Role.WRITES) send(box(key), key) else bring(box(key), key)
                val now = System.currentTimeMillis()
                prefs.edit().putLong(LAST, now).commit()
                done = true
            }
            done || state.value.problem != ShareProblem.CONNECTION
        }
    }

    private suspend fun send(box: Box, key: BoxKey) {
        // The photos before the meals that show them; what is no longer used goes last.
        val photos = app.meals.state.value.mapNotNull { it.photo }.distinct().filter { app.meals.photo(it).exists() }
        photos.filter { !prefs.contains(MARK + PHOTO + it) }.forEach { box.put(PHOTO + it, app.meals.photo(it).readBytes()); mark(PHOTO + it, "sent") }
        var sent = 0
        for (section in Section.entries) {
            val data = content(section).toString().toByteArray()
            val print = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
            if (prefs.getString(MARK + section.file, null) == print) continue
            box.put(section.file, data)
            mark(section.file, print)
            sent++
        }
        val used = (Section.entries.map { it.file } + ABOUT + photos.map { PHOTO + it }).map(key::name).toSet()
        box.list().keys.filter { it !in used }.forEach { box.remove(it) }
        prefs.all.keys.filter { it.startsWith(MARK + PHOTO) && it.removePrefix(MARK + PHOTO) !in photos }.takeIf { it.isNotEmpty() }?.let { old -> prefs.edit().apply { old.forEach(::remove) }.commit() }
        box.put(ABOUT, JSONObject().put("device", deviceName(app)).put("at", System.currentTimeMillis()).toString().toByteArray())
        if (sent > 0) AppLog.i("share", "sent $sent parts")
    }

    private suspend fun bring(box: Box, key: BoxKey) {
        val there = box.list()
        var brought = 0
        for (section in Section.entries) {
            val tag = there[key.name(section.file)] ?: continue
            if (prefs.getString(MARK + section.file, null) == tag) continue
            val json = JSONObject(box.get(section.file).toString(Charsets.UTF_8))
            if (section == Section.MEALS) Json.meals(json).mapNotNull { it.photo }.distinct().forEach { photo(it, there, box, key) }
            put(section, json)
            mark(section.file, tag)
            brought++
        }
        val about = JSONObject(box.get(ABOUT).toString(Charsets.UTF_8))
        prefs.edit().putString(FROM, about.optString("device")).putLong(SENT_AT, about.optLong("at")).commit()
        if (brought > 0) AppLog.i("share", "brought $brought parts")
    }

    private suspend fun photo(name: String, there: Map<String, String>, box: Box, key: BoxKey) {
        // The name becomes a file here: only one made by Cefit.
        if (!PhotoName.matches(name) || app.meals.photo(name).exists() || key.name(PHOTO + name) !in there) return
        val bytes = box.get(PHOTO + name)
        val half = File(app.cacheDir, "photo-$name")
        half.writeBytes(bytes)
        if (!half.renameTo(app.meals.photo(name))) { half.copyTo(app.meals.photo(name), overwrite = true); half.delete() }
    }

    private fun content(section: Section): JSONObject = if (section == Section.SETTINGS) app.settings.exportShared() else app.backup.data(section)

    /** On disk before the mark is: closed halfway, it is brought again. */
    private suspend fun put(section: Section, json: JSONObject) = when (section) {
        Section.BODY -> { app.body.restore(json); app.body.flush() }
        Section.MEALS -> { app.meals.restore(json); app.meals.flush() }
        Section.RECIPES -> { app.recipes.restore(json); app.recipes.flush() }
        Section.PLAN -> { app.plan.restore(json); app.plan.flush() }
        Section.SETTINGS -> app.settings.importShared(json)
    }

    private fun mark(name: String, value: String) { prefs.edit().putString(MARK + name, value).commit() }

    private class NoKey : IOException("the key of the box is not on this device")

    private suspend fun working(block: suspend () -> Unit) {
        _state.value = _state.value.copy(busy = true, problem = null)
        var problem: ShareProblem? = null
        try {
            withContext(Dispatchers.IO) { block() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e("share", "could not be done", e)
            problem = when (e) { is BoxGoneException -> ShareProblem.GONE; is NoKey -> ShareProblem.KEY; else -> ShareProblem.CONNECTION }
        } finally {
            _state.value = told().copy(problem = problem)
        }
    }

    private companion object {
        const val APP = "cefit"
        const val KEY = "key"
        const val WRITER = "writer"
        const val ROLE = "role"
        const val LAST = "last"
        const val FROM = "from"
        const val SENT_AT = "sent_at"
        const val MARK = "mark_"
        const val PHOTO = "photo/"
        const val ABOUT = "about"
        val PhotoName = Regex("[A-Za-z0-9-]{1,64}\\.jpg")
    }
}
