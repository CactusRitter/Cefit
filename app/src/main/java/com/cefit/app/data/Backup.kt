package com.cefit.app.data

import kotlinx.coroutines.launch
import android.net.Uri
import com.ce.kit.backup.BackupFormat
import com.ce.kit.backup.NotABackupException
import com.ce.kit.log.AppLog
import com.cefit.app.BuildConfig
import com.cefit.app.CefitApp
import java.io.BufferedInputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Cefit's backup: one .zip with `manifest.json` (the common container, see CeKit `BackupFormat`) and up to five sections:
 * `body.json` (weight, waist, sleep, exercise, steps, pulse), `meals.json` with the photos in `photos/`, `recipes.json`,
 * `plan.json` (the next dinners and the shopping list) and `settings.json`. Hevy's key goes in none of them. A file with only recipes is also how a recipe book made elsewhere comes in.
 */
class Backup(private val app: CefitApp) {
    enum class Section(val file: String) { BODY("body"), MEALS("meals"), RECIPES("recipes"), PLAN("plan"), SETTINGS("settings") }

    /** What went in or came back; null for what did not. */
    data class Result(val body: Boolean, val meals: Int?, val recipes: Int?, val plan: Boolean, val settings: Boolean)

    suspend fun export(uri: Uri, sections: Set<Section>): Result = withContext(Dispatchers.IO) {
        require(sections.isNotEmpty()) { "Nothing to back up" }
        val meals = app.meals.state.value
        val recipes = app.recipes.state.value
        val out = app.contentResolver.openOutputStream(uri, "wt") ?: error("Could not write the file")
        ZipOutputStream(out.buffered()).use { zip ->
            BackupFormat.putJson(zip, BackupFormat.MANIFEST, BackupFormat.manifest(APP, BuildConfig.VERSION_NAME, sections.map { it.file }))
            sections.forEach { BackupFormat.putJson(zip, "${it.file}.json", JSONObject().put("app", APP).put("data", data(it))) }
            if (Section.MEALS in sections) meals.mapNotNull { it.photo }.distinct().forEach { name ->
                val photo = app.meals.photo(name)
                if (photo.exists()) {
                    zip.putNextEntry(ZipEntry(PHOTOS + name))
                    photo.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
        AppLog.i("backup", "exported $sections")
        Result(Section.BODY in sections, meals.size.takeIf { Section.MEALS in sections }, recipes.size.takeIf { Section.RECIPES in sections }, Section.PLAN in sections, Section.SETTINGS in sections)
    }

    internal fun data(section: Section): JSONObject = when (section) {
        Section.BODY -> app.body.export()
        Section.MEALS -> app.meals.export()
        Section.RECIPES -> app.recipes.export()
        Section.PLAN -> app.plan.export()
        Section.SETTINGS -> app.settings.exportValues()
    }

    /** Looks inside the file and says what it carries. Throws [NotABackupException] for anything that is not a Cefit backup. */
    suspend fun inspect(uri: Uri): Set<Section> = withContext(Dispatchers.IO) { read(uri, null).keys.ifEmpty { throw NotABackupException() } }

    /** Restores the chosen sections in place of what is here; what the file does not carry is left alone. */
    suspend fun import(uri: Uri, sections: Set<Section>): Result = withContext(Dispatchers.IO) {
        val photos = File(app.cacheDir, "restore").apply { deleteRecursively(); mkdirs() }
        try {
            val files = read(uri, photos.takeIf { Section.MEALS in sections }).filterKeys { it in sections }
            // Everything is understood before anything is changed: a damaged file must not leave half a restore.
            files[Section.BODY]?.let { Json.body(it) }
            files[Section.MEALS]?.let { Json.meals(it) }
            files[Section.RECIPES]?.let { Json.recipes(it) }
            files[Section.PLAN]?.let { Json.plan(it) }
            files[Section.SETTINGS]?.let(app.settings::importValues)
            files[Section.BODY]?.let { app.sync.restoring { app.body.restore(it) }; app.hevy.again() }
            files[Section.RECIPES]?.let { if (it.optBoolean(TEACHES)) app.recipes.teach(Json.recipes(it)) else app.recipes.restore(it) }
            files[Section.PLAN]?.let(app.plan::restore)
            files[Section.MEALS]?.let { json ->
                photos.listFiles()?.forEach { it.copyTo(app.meals.photo(it.name), overwrite = true) }
                app.meals.restore(json)
                val used = app.meals.state.value.mapNotNull { it.photo }.toSet()
                app.meals.photos.listFiles()?.filter { it.name !in used }?.forEach { it.delete() }
            }
            AppLog.i("backup", "restored ${files.keys}")
            if (Section.BODY in files) app.scope.launch { app.refresh() }
            Result(
                Section.BODY in files, app.meals.state.value.size.takeIf { Section.MEALS in files },
                app.recipes.state.value.size.takeIf { Section.RECIPES in files }, Section.PLAN in files, Section.SETTINGS in files,
            )
        } finally {
            photos.deleteRecursively()
        }
    }

    /** Changes when anything that goes in the backup changes. */
    suspend fun signature(): String = withContext(Dispatchers.IO) {
        val digest = MessageDigest.getInstance("SHA-256")
        // Health Connect brings new steps all day long: they do not make another copy by themselves, what is written here does.
        val body = app.body.state.value.copy(steps = emptyMap(), pulse = emptyMap(), nightPulse = emptyMap(), efforts = emptyMap(), muscles = emptyMap())
        listOf(Json.body(body), app.meals.export(), app.recipes.export(), app.plan.export()).forEach { digest.update(it.toString().toByteArray()) }
        // In a fixed order: Android gives the settings in whatever order it has them.
        val values = app.settings.exportValues()
        values.keys().asSequence().sorted().forEach { digest.update("$it=${values[it]};".toByteArray()) }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun isEmpty(): Boolean = app.body.state.value.isEmpty && app.meals.state.value.isEmpty() && app.recipes.state.value.isEmpty()

    /** The sections of the file, in one pass over the zip; the photos go to [photos] when it is given. */
    private fun read(uri: Uri, photos: File?): Map<Section, JSONObject> {
        val found = mutableMapOf<Section, JSONObject>()
        var manifest: JSONObject? = null
        BufferedInputStream(app.contentResolver.openInputStream(uri) ?: error("Could not read the file")).use { input ->
            ZipInputStream(input).use { zip ->
                var entries = 0
                while (true) {
                    val entry = zip.nextEntry ?: break
                    BackupFormat.checkEntryCount(++entries)
                    val name = entry.name
                    val section = Section.entries.firstOrNull { "${it.file}.json" == name }
                    if (section != null || name == BackupFormat.MANIFEST) {
                        val json = runCatching { JSONObject(BackupFormat.readLimited(zip).toString(Charsets.UTF_8)) }.getOrNull()
                        if (section == null) manifest = json
                        else if (json != null && json.optString("app").equals(APP, ignoreCase = true)) json.optJSONObject("data")?.let { found[section] = it }
                    } else if (photos != null && name.startsWith(PHOTOS)) {
                        val file = name.removePrefix(PHOTOS)
                        if (BackupFormat.SafeName.matches(file) && !file.startsWith(".")) File(photos, file).outputStream().use { BackupFormat.copyLimited(zip, it) }
                    }
                    zip.closeEntry()
                }
            }
        }
        BackupFormat.checkManifest(manifest, APP)
        return found
    }

    companion object {
        const val APP = "Cefit"
        private const val PHOTOS = "photos/"

        /** Marks a file that only brings recipes in other languages: it adds to the book instead of taking its place. */
        const val TEACHES = "teaches"
    }
}
