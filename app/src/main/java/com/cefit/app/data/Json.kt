package com.cefit.app.data

import com.cefit.app.think.Muscle
import com.cefit.app.think.Part
import com.cefit.app.think.ScaleFit
import com.cefit.app.think.Works
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

// How everything is written in the files and in the backups. A name that is not known (from a newer version) falls back
// to something harmless instead of losing the rest.

internal inline fun <reified E : Enum<E>> enumOr(name: String?, other: E): E = enumValues<E>().firstOrNull { it.name == name } ?: other

internal fun JSONObject.intOrNull(key: String): Int? = if (isNull(key)) null else optInt(key)
internal fun JSONObject.doubleOrNull(key: String): Double? = if (isNull(key)) null else optDouble(key).takeIf { !it.isNaN() }
internal fun JSONObject.textOrNull(key: String): String? = if (isNull(key)) null else optString(key).ifEmpty { null }
internal fun JSONObject.list(key: String): List<JSONObject> = optJSONArray(key)?.let { a -> List(a.length()) { a.getJSONObject(it) } }.orEmpty()
internal fun <T> List<T>.json(one: (T) -> JSONObject) = JSONArray().also { a -> forEach { a.put(one(it)) } }
private fun JSONObject.days(key: String): List<LocalDate> = optJSONArray(key)?.let { a -> List(a.length()) { LocalDate.parse(a.getString(it)) } }.orEmpty()
private fun JSONObject.tags() = optString("tags").split(' ').mapNotNull { n -> Tag.entries.firstOrNull { it.name == n } }.toSet()

internal object Json {
    fun body(b: BodyData): JSONObject = JSONObject()
        .put("weights", b.weights.json { JSONObject().put("at", it.at).put("kg", it.kg).putOpt("fat", it.fat).put("from", it.source) })
        .put("sleeps", b.sleeps.json {
            JSONObject().put("start", it.start).put("end", it.end).put("deep", it.deep).put("light", it.light).put("rem", it.rem)
                .put("awake", it.awake).put("wakings", it.wakings).put("from", it.source)
        })
        .put("workouts", b.workouts.json { w ->
            JSONObject().put("start", w.start).put("end", w.end).put("kind", w.kind.name).putOpt("title", w.title).put("from", w.source).putOpt("id", w.id)
                .put("exercises", w.exercises.json { e -> JSONObject().put("name", e.name).put("sets", e.sets.json(::set)) })
        })
        .put("steps", JSONObject().also { o -> b.steps.forEach { (from, days) -> o.put(from, JSONObject().also { d -> days.forEach { (day, n) -> d.put(day.toString(), n) } }) } })
        .put("pulse", JSONObject().also { o -> b.pulse.forEach { (day, p) -> o.put(day.toString(), JSONArray(listOf(p.low, p.average, p.high))) } })
        .put("nightPulse", JSONObject().also { o -> b.nightPulse.forEach { (day, p) -> o.put(day.toString(), p) } })
        .put("waists", b.waists.json { JSONObject().put("day", it.day.toString()).put("cm", it.cm) })
        .put("fit", JSONObject().also { o -> b.fit?.planes?.forEach { (part, plane) -> o.put(part.name, JSONArray(plane)) } })
        .put("efforts", JSONObject().also { o -> b.efforts.forEach { (start, e) -> o.put("$start", JSONObject().put("pulse", JSONArray(e.pulse)).put("top", e.top).putOpt("kcal", e.kcal)) } })
        .put("muscles", JSONObject().also { o -> b.muscles.forEach { (name, w) -> o.put(name, JSONObject().putOpt("main", w.main?.name).put("help", JSONArray(w.help.map { it.name }))) } })

    fun body(o: JSONObject): BodyData = BodyData(
        weights = o.list("weights").map { WeighIn(it.getLong("at"), it.getDouble("kg"), it.doubleOrNull("fat"), it.getString("from")) },
        sleeps = o.list("sleeps").map {
            Sleep(it.getLong("start"), it.getLong("end"), it.optInt("deep"), it.optInt("light"), it.optInt("rem"), it.optInt("awake"), it.optInt("wakings"), it.getString("from"))
        },
        workouts = o.list("workouts").map { w ->
            Workout(w.getLong("start"), w.getLong("end"), enumOr(w.optString("kind"), Kind.SPORT), w.textOrNull("title"),
                w.list("exercises").map { e -> Exercise(e.getString("name"), e.list("sets").map(::set)) }, w.getString("from"), w.textOrNull("id"))
        },
        steps = o.optJSONObject("steps")?.let { s -> s.keys().asSequence().associateWith { from -> s.getJSONObject(from).let { d -> d.keys().asSequence().associate { LocalDate.parse(it) to d.getInt(it) } } } }.orEmpty(),
        pulse = o.optJSONObject("pulse")?.let { p -> p.keys().asSequence().associate { day -> LocalDate.parse(day) to p.getJSONArray(day).let { DayPulse(it.getInt(0), it.getInt(1), it.getInt(2)) } } }.orEmpty(),
        nightPulse = o.optJSONObject("nightPulse")?.let { p -> p.keys().asSequence().associate { LocalDate.parse(it) to p.getInt(it) } }.orEmpty(),
        waists = o.list("waists").map { Waist(LocalDate.parse(it.getString("day")), it.getDouble("cm")) },
        fit = o.optJSONObject("fit")?.let { f ->
            Part.entries.mapNotNull { part -> f.optJSONArray(part.name)?.takeIf { it.length() == 3 }?.let { a -> part to List(3) { a.getDouble(it) } } }.toMap()
        }?.takeIf { it.isNotEmpty() }?.let(::ScaleFit),
        efforts = o.optJSONObject("efforts")?.let { all ->
            all.keys().asSequence().associate { start -> start.toLong() to all.getJSONObject(start).let { e -> Effort(e.optJSONArray("pulse")?.let { a -> List(a.length()) { a.getInt(it) } }.orEmpty(), e.optInt("top"), e.intOrNull("kcal")) } }
        }.orEmpty(),
        muscles = o.optJSONObject("muscles")?.let { all ->
            all.keys().asSequence().associateWith { name -> all.getJSONObject(name).let { w -> Works(muscle(w.optString("main")), w.optJSONArray("help")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty().mapNotNull(::muscle).toSet()) } }
        }.orEmpty(),
    )

    private fun muscle(name: String) = Muscle.entries.firstOrNull { it.name == name }

    private fun set(s: SetDone) = JSONObject().putOpt("kg", s.kg).putOpt("reps", s.reps).putOpt("s", s.seconds).putOpt("m", s.meters).also { if (s.warmUp) it.put("warm", true) }
    private fun set(o: JSONObject) = SetDone(o.doubleOrNull("kg"), o.intOrNull("reps"), o.intOrNull("s"), o.doubleOrNull("m"), o.optBoolean("warm"))

    fun meals(list: List<Meal>): JSONObject = JSONObject().put("meals", list.json { m ->
        JSONObject().put("id", m.id).put("at", m.at).put("name", m.name).put("look", m.look.name).putOpt("photo", m.photo)
            .put("tags", m.tags.joinToString(" ") { it.name }).putOpt("kcal", m.kcal).putOpt("protein", m.protein).putOpt("recipe", m.recipe)
    })

    fun meals(o: JSONObject): List<Meal> = o.list("meals").map {
        Meal(it.getString("id"), it.getLong("at"), it.getString("name"), enumOr(it.optString("look"), Look.SALAD), it.textOrNull("photo"), it.tags(),
            it.intOrNull("kcal"), it.intOrNull("protein"), it.textOrNull("recipe"))
    }

    fun recipes(list: List<Recipe>): JSONObject = JSONObject().put("recipes", list.json { r ->
        JSONObject().put("id", r.id).put("name", r.name).put("look", r.look.name).putOpt("minutes", r.minutes).put("portions", r.portions)
            .put("ingredients", r.ingredients).put("steps", r.steps).put("tags", r.tags.joinToString(" ") { it.name })
            .putOpt("kcal", r.kcal).putOpt("protein", r.protein).put("quick", r.quick).put("left", r.left)
            .put("toTry", r.toTry).putOpt("link", r.link).put("made", JSONArray(r.made.map { it.toString() })).put("note", r.note)
            .putOpt("language", r.language).also { o ->
                if (r.others.isNotEmpty()) o.put("others", JSONObject().also { all ->
                    r.others.forEach { (language, w) -> all.put(language, JSONObject().put("name", w.name).put("ingredients", w.ingredients).put("steps", w.steps).put("note", w.note)) }
                })
            }
    })

    fun recipes(o: JSONObject): List<Recipe> = o.list("recipes").map {
        Recipe(it.getString("id"), it.getString("name"), enumOr(it.optString("look"), Look.SALAD), it.intOrNull("minutes"), it.optInt("portions", 2).coerceIn(1, 20),
            it.optString("ingredients"), it.optString("steps"), it.tags(), it.intOrNull("kcal"), it.intOrNull("protein"), it.optBoolean("quick"), it.optInt("left").coerceIn(0, 20),
            it.optBoolean("toTry"), it.textOrNull("link"), it.days("made"), it.optString("note"), it.textOrNull("language"),
            it.optJSONObject("others")?.let { all ->
                all.keys().asSequence().associateWith { key -> all.getJSONObject(key).let { w -> Words(w.optString("name"), w.optString("ingredients"), w.optString("steps"), w.optString("note")) } }
            }.orEmpty())
    }

    fun plan(p: Plan): JSONObject = JSONObject()
        .put("dinners", JSONObject().also { o -> p.dinners.forEach { (day, recipe) -> o.put(day.toString(), recipe) } })
        .put("shopping", p.shopping.json { JSONObject().put("id", it.id).put("text", it.text).put("done", it.done) })
        .put("listed", JSONArray(p.listed.toList()))

    fun plan(o: JSONObject): Plan = Plan(
        dinners = o.optJSONObject("dinners")?.let { d -> d.keys().asSequence().associate { LocalDate.parse(it) to d.getString(it) } }.orEmpty(),
        shopping = o.list("shopping").map { ShopItem(it.getString("id"), it.getString("text"), it.optBoolean("done")) },
        listed = o.optJSONArray("listed")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty().toSet(),
    )
}
