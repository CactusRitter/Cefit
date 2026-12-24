package com.cefit.app.think

import com.cefit.app.data.Look
import com.cefit.app.data.Meal
import com.cefit.app.data.Recipe
import com.cefit.app.data.Tag
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Something that can be written down with a tap: what was eaten before, a recipe or one of the plates Cefit comes with. */
data class Dish(
    val name: String, val look: Look, val tags: Set<Tag> = emptySet(), val kcal: Int? = null, val protein: Int? = null,
    val recipe: String? = null, val photo: String? = null, val quick: Boolean = false,
)

fun Recipe.dish() = Dish(name, look, tags, kcal, protein, id, quick = quick)
fun Meal.dish() = Dish(name, look, tags, kcal, protein, recipe, photo)

object Dishes {
    private fun key(name: String) = name.trim().lowercase()

    /** "The usual": what was eaten most in the last three months, the latest first when they tie, and then plates to start with. */
    fun usual(meals: List<Meal>, starters: List<Dish>, now: Long, count: Int): List<Dish> {
        val since = now - 90L * 24 * 3_600_000
        val mine = meals.filter { it.at >= since && it.name.isNotBlank() }.groupBy { key(it.name) }.values
            .sortedWith(compareByDescending<List<Meal>> { it.size }.thenByDescending { l -> l.maxOf { it.at } }).map { l -> l.maxBy { it.at }.dish() }
        return (mine + starters.filter { s -> mine.none { key(it.name) == key(s.name) } }).take(count)
    }

    /** Everything known whose name has [words] in it, what is eaten most first. */
    fun search(words: String, meals: List<Meal>, recipes: List<Recipe>, starters: List<Dish>, now: Long): List<Dish> {
        val wanted = key(words)
        if (wanted.isEmpty()) return emptyList()
        val all = usual(meals.filter { key(it.name).contains(wanted) }.map { it.copy(at = now) }, emptyList(), now, Int.MAX_VALUE) + recipes.map { it.dish() } + starters
        return all.filter { key(it.name).contains(wanted) }.distinctBy { key(it.name) }
    }

    /** Dinners without cooking: first what is already cooked, then the quick ones. */
    fun withoutCooking(recipes: List<Recipe>, starters: List<Dish>, count: Int = 3): List<Dish> =
        (recipes.filter { it.left > 0 } + recipes.filter { it.quick && it.left == 0 }).map { it.dish() }
            .let { mine -> (mine + starters.filter { s -> s.quick && mine.none { key(it.name) == key(s.name) } }).take(count) }

    /** A recipe for the day, another one each day, leaving alone what was eaten in the last few days. */
    fun forToday(recipes: List<Recipe>, meals: List<Meal>, today: LocalDate, now: Long): Recipe? {
        val recent = meals.filter { it.at > now - 4L * 24 * 3_600_000 }.mapNotNull { it.recipe }.toSet()
        val free = recipes.filter { it.id !in recent }.ifEmpty { recipes }
        return free.sortedBy { it.id }.getOrNull((today.toEpochDay() % free.size.coerceAtLeast(1)).toInt())
    }
}

/** One small idea a week at the most, and only when it is asked for. */
object Ideas {
    fun next(current: Int?, day: LocalDate?, today: LocalDate, count: Int): Int =
        if (current != null && current < count && day != null && ChronoUnit.DAYS.between(day, today) in 0..6) current else ((current ?: -1) + 1) % count
}
