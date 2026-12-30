package com.cefit.app.data

import java.time.LocalDate

/** Where something came from when it was not another app of the phone: written here, or read from a file. */
object From {
    const val HAND = "hand"
    const val RENPHO_FILE = "file:renpho"
    const val HEVY_FILE = "file:hevy"
    /** Hevy's own service, with the person's key. */
    const val HEVY = "api:hevy"

    /** True for what Health Connect gave: only that is read again and replaced. */
    fun healthConnect(source: String) = source != HAND && !source.startsWith("file:") && !source.startsWith("api:")
}

/** One time on the scale. [source] is the package of the app that wrote it, or one of [From]. */
data class WeighIn(val at: Long, val kg: Double, val fat: Double?, val source: String)

/** A stretch of sleep as an app wrote it; the minutes of each phase are 0 when that app does not tell them. */
data class Sleep(
    val start: Long, val end: Long, val deep: Int, val light: Int, val rem: Int, val awake: Int, val wakings: Int, val source: String,
) {
    val minutes: Int get() = ((end - start) / 60_000).toInt()
    val asleep: Int get() = if (deep + light + rem > 0) deep + light + rem else (minutes - awake).coerceAtLeast(0)
}

enum class Kind { GYM, WALK, RUN, BIKE, SWIM, DANCE, HIKE, STRETCH, SPORT }

/** One set of an exercise; what does not apply is null (a plank has seconds, a run has metres). */
data class SetDone(val kg: Double? = null, val reps: Int? = null, val seconds: Int? = null, val meters: Double? = null, val warmUp: Boolean = false)

data class Exercise(val name: String, val sets: List<SetDone>)

/** [id] is only known for what comes from Hevy's service: it is how a later change or deletion finds it. */
data class Workout(
    val start: Long, val end: Long, val kind: Kind, val title: String?, val exercises: List<Exercise>, val source: String, val id: String? = null,
) {
    val minutes: Int get() = ((end - start) / 60_000).toInt()
}

/** The pulse of a day: the lowest, the average and the highest that the watch saw. */
data class DayPulse(val low: Int, val average: Int, val high: Int)

data class Waist(val day: LocalDate, val cm: Double)

/**
 * What the body did in a session: the average pulse of each of its minutes (0 where the watch saw nothing), the highest beat
 * and the calories an app gave it. All empty when there is nothing, so that it is not looked for again and again.
 */
data class Effort(val pulse: List<Int> = emptyList(), val top: Int = 0, val kcal: Int? = null) {
    val average: Int? get() = pulse.filter { it > 0 }.takeIf { it.isNotEmpty() }?.average()?.let { Math.round(it).toInt() }
}

/** What a plate had, in words. Nothing here is good or bad. */
enum class Tag { PROTEIN, VEG, CARB, SWEET, FULL }

/** How a plate is drawn when there is no photo of it. */
enum class Look { CHICKEN, PASTA, LENTILS, EGG, CHILI, RICE, CHICKPEAS, ROAST, SOUP, YOGURT, FRUIT, SALAD, BREAD, FISH, SWEET }

/** Something eaten. [photo] is the name of a file of [FoodStore.photo]; [recipe] the id of the recipe it came from. */
data class Meal(
    val id: String, val at: Long, val name: String, val look: Look, val photo: String? = null, val tags: Set<Tag> = emptySet(),
    val kcal: Int? = null, val protein: Int? = null, val recipe: String? = null,
)

/** What a recipe says, in one language. A part that is empty is not known in it. */
data class Words(val name: String, val ingredients: String = "", val steps: String = "", val note: String = "")

/**
 * [ingredients] and [steps] have one per line, as they are written (see think/Ingredients and think/Cooking for how they are
 * read). [kcal] and [protein] are per portion; [left] is how many portions are already cooked and waiting.
 */
data class Recipe(
    val id: String, val name: String, val look: Look, val minutes: Int? = null, val portions: Int = 2,
    val ingredients: String = "", val steps: String = "", val tags: Set<Tag> = emptySet(),
    val kcal: Int? = null, val protein: Int? = null, val quick: Boolean = false, val left: Int = 0,
    /** Kept to try some day. */
    val toTry: Boolean = false,
    /** The page it came from. */
    val link: String? = null,
    /** The days it was cooked, the last one at the end. */
    val made: List<LocalDate> = emptyList(),
    /** Whatever is worth remembering of it: "better the next day". */
    val note: String = "",
    /** The language its words are in ("es"), when it is known, and the same words in [others]. */
    val language: String? = null,
    val others: Map<String, Words> = emptyMap(),
) {
    val words: Words get() = Words(name, ingredients, steps, note)

    /** The same recipe said in [wanted], if it knows how. What it said before goes to [others], so it can be kept like this and nothing is lost. */
    fun saidIn(wanted: String): Recipe {
        val now = language ?: return this
        val w = others[wanted]?.takeIf { wanted != now } ?: return this
        return copy(
            name = w.name.ifBlank { name }, ingredients = w.ingredients.ifBlank { ingredients }, steps = w.steps.ifBlank { steps }, note = w.note.ifBlank { note },
            language = wanted, others = others - wanted + (now to words),
        )
    }

    /** After changing [before] by hand: what was changed no longer holds in the other languages, and is said there as it was written here. */
    fun changedFrom(before: Recipe): Recipe = copy(others = others.mapValues { (_, w) ->
        Words(
            if (name == before.name) w.name else "", if (ingredients == before.ingredients) w.ingredients else "",
            if (steps == before.steps) w.steps else "", if (note == before.note) w.note else "",
        )
    })
}

/** A plate that came from a recipe is called as the recipe is now, unless it was given another name. */
fun Meal.saidWith(recipes: Map<String, Recipe>): Meal {
    val from = recipes[recipe ?: return this] ?: return this
    return if (from.name != name && from.others.values.any { it.name == name }) copy(name = from.name) else this
}

/** One thing to buy, as a line of a recipe ("800 g de pechuga de pollo") or as it was typed. */
data class ShopItem(val id: String, val text: String, val done: Boolean = false)

/**
 * What to have for dinner in the next days (the id of a recipe for each day) and what to buy. A day without a dinner is a
 * free day, and that is fine. [listed]: the recipes whose ingredients are already on the shopping list.
 */
data class Plan(val dinners: Map<LocalDate, String> = emptyMap(), val shopping: List<ShopItem> = emptyList(), val listed: Set<String> = emptySet())
