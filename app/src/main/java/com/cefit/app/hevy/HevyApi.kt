package com.cefit.app.hevy

import com.cefit.app.data.Exercise
import com.cefit.app.data.From
import com.cefit.app.data.Kind
import com.cefit.app.data.SetDone
import com.cefit.app.data.Workout
import com.cefit.app.think.Muscles
import com.cefit.app.think.Works
import java.io.IOException
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Hevy does not accept the key (mistyped, revoked, or the account has no Pro). */
class HevyKeyException : IOException("Hevy does not accept the key")

/** What changed since the last time: the workouts that are new or were corrected, and the ids of the deleted ones. */
data class HevyChanges(val updated: List<Workout>, val deleted: List<String>)

/**
 * Hevy's own service (developers.hevy.com, for whoever has Hevy Pro): it knows the workouts done on any phone, and the
 * corrected ones. Only reads.
 */
class HevyApi(private val http: OkHttpClient, private val base: HttpUrl = "https://api.hevyapp.com/".toHttpUrl(), private val pause: Long = 2_000) {
    /** How many workouts there are; the way to try a key. */
    suspend fun count(key: String): Int = read { get(key, "v1/workouts/count").getInt("workout_count") }

    /** Every workout, with [progress] (0 to 1) after each page. */
    suspend fun all(key: String, progress: (Float) -> Unit = {}): List<Workout> =
        pages(key, "v1/workouts", null, "workouts", progress).map(::workout).distinctBy { it.id }

    /** [since]: when it was last asked. A little earlier is asked for, so nothing falls between two readings; repeating is harmless. */
    suspend fun changes(key: String, since: Instant): HevyChanges {
        val updated = linkedMapOf<String, Workout>()
        val deleted = linkedSetOf<String>()
        // The newest come first: the first thing said of a workout is the last that happened to it.
        for (e in pages(key, "v1/workouts/events", since.minusSeconds(600).toString(), "events")) read {
            if (e.optString("type") == "deleted") e.getString("id").let { if (it !in updated) deleted += it }
            else e.optJSONObject("workout")?.let { workout(it) }?.let { if (it.id !in deleted) updated.putIfAbsent(it.id!!, it) }
        }
        return HevyChanges(updated.values.toList(), deleted.toList())
    }

    /** What each exercise works, by its name; also those the person made. */
    suspend fun muscles(key: String): Map<String, Works> = pages(key, "v1/exercise_templates", null, "exercise_templates", size = 100).associate { t ->
        val help = t.optJSONArray("secondary_muscle_groups")
        t.optString("title") to Works(Muscles.hevy(t.optString("primary_muscle_group")), List(help?.length() ?: 0) { help!!.optString(it) }.mapNotNull(Muscles::hevy).toSet())
    }

    private suspend fun pages(key: String, path: String, since: String?, field: String, progress: (Float) -> Unit = {}, size: Int = 10): List<JSONObject> {
        val found = mutableListOf<JSONObject>()
        var page = 1
        while (true) {
            val answer = get(key, path, "page" to "$page", "pageSize" to "$size", since?.let { "since" to it })
            val count = read { answer.getInt("page_count") }
            // Without the list, the page is not taken for an empty one.
            val list = read { answer.getJSONArray(field) }
            for (i in 0 until list.length()) found += read { list.getJSONObject(i) }
            progress(if (count <= 0) 1f else (page / count.toFloat()).coerceAtMost(1f))
            if (page++ >= count) return found
        }
    }

    private suspend fun get(key: String, path: String, vararg query: Pair<String, String>?): JSONObject {
        // Whatever else was pasted by mistake is sent nowhere.
        if (!Regex("[A-Za-z0-9-]{16,100}").matches(key)) throw HevyKeyException()
        val url = base.newBuilder().addPathSegments(path).apply { query.filterNotNull().forEach { addQueryParameter(it.first, it.second) } }.build()
        val request = Request.Builder().url(url).header("api-key", key).header("Accept", "application/json").build()
        for (attempt in 0..TRIES) {
            val (code, body) = runInterruptible(Dispatchers.IO) { http.newCall(request).execute().use { it.code to it.body.string() } }
            when {
                code in 200..299 -> return read { JSONObject(body) }
                code == 401 || code == 403 -> throw HevyKeyException()
                // Past the last page of an account without workouts.
                code == 404 && !path.endsWith("count") -> return JSONObject().put("page_count", 0).put("workouts", JSONArray()).put("events", JSONArray()).put("exercise_templates", JSONArray())
                (code == 429 || code >= 500) && attempt < TRIES -> delay(pause shl attempt)
                else -> throw IOException("Hevy answered $code")
            }
        }
        throw IOException("Hevy does not answer")
    }

    private inline fun <T> read(block: () -> T): T = try { block() } catch (e: JSONException) { throw IOException("Hevy's answer cannot be read", e) }

    private fun JSONObject.number(key: String): Double? = if (isNull(key)) null else optDouble(key).takeIf { !it.isNaN() }

    private fun workout(o: JSONObject): Workout = read {
        fun time(key: String) = if (o.isNull(key)) null else runCatching { OffsetDateTime.parse(o.getString(key)).toInstant().toEpochMilli() }.getOrNull()
        val start = time("start_time") ?: throw IOException("A workout of Hevy has no start")
        val exercises = o.optJSONArray("exercises")
        Workout(
            start, maxOf(time("end_time") ?: 0, start + 60_000), Kind.GYM, if (o.isNull("title")) null else o.getString("title").trim().ifEmpty { null },
            List(exercises?.length() ?: 0) { exercises!!.getJSONObject(it) }.map { e ->
                val sets = e.optJSONArray("sets")
                Exercise(e.optString("title"), List(sets?.length() ?: 0) { sets!!.getJSONObject(it) }.map { s ->
                    SetDone(s.number("weight_kg"), s.number("reps")?.toInt(), s.number("duration_seconds")?.toInt()?.takeIf { it > 0 }, s.number("distance_meters")?.takeIf { it > 0 }, s.optString("type") == "warmup")
                })
            },
            From.HEVY, o.getString("id"),
        )
    }

    private companion object { const val TRIES = 2 }
}
