package com.cefit.app.think

import com.cefit.app.data.Plan
import com.cefit.app.data.Recipe
import com.cefit.app.data.ShopItem
import java.time.LocalDate
import java.util.Locale

/** A recipe of the next days that is not made yet, and how many portions are needed of it. */
data class ToCook(val recipe: Recipe, val portions: Int)

object Planning {
    /** How many days ahead the plan looks. */
    const val DAYS = 7

    /** Only from [today] on: a day that has passed is nobody's debt. */
    fun ahead(plan: Plan, today: LocalDate): Map<LocalDate, String> = plan.dinners.filterKeys { it >= today && it < today.plusDays(DAYS.toLong()) }.toSortedMap()

    /** What the plan asks to prepare: a recipe chosen for three days is cooked once, and what is already in the fridge counts. */
    fun toCook(plan: Plan, recipes: List<Recipe>, today: LocalDate): List<ToCook> =
        ahead(plan, today).values.groupingBy { it }.eachCount().mapNotNull { (id, days) ->
            val recipe = recipes.firstOrNull { it.id == id } ?: return@mapNotNull null
            val needed = days - recipe.left
            if (needed <= 0) null else ToCook(recipe, maxOf(recipe.portions, needed))
        }

    /** The ingredients of [recipe] for so many [portions]. Headings ("For the sauce:") are nothing to buy. */
    fun ingredients(recipe: Recipe, portions: Int): List<Ingredient> =
        recipe.ingredients.lines().filter { it.isNotBlank() && !it.trim().endsWith(":") }.map { Ingredients.times(Ingredients.read(it), portions / recipe.portions.toDouble()) }

    /**
     * [new] things on the shopping [list]: what is there already and not bought yet grows ("2 cebollas" and one more are 3),
     * the rest goes at the end. How something is cut is of no use in the shop.
     */
    fun shop(list: List<ShopItem>, new: List<Ingredient>, locale: Locale, id: () -> String): List<ShopItem> {
        val result = list.toMutableList()
        for (one in Ingredients.merge(new.map { it.copy(note = null) })) {
            val at = result.indexOfFirst { !it.done && Ingredients.merge(listOf(Ingredients.read(it.text), one)).size == 1 }
            if (at >= 0) result[at] = result[at].copy(text = Ingredients.line(Ingredients.merge(listOf(Ingredients.read(result[at].text), one)).single(), locale))
            else result += ShopItem(id(), Ingredients.line(one, locale))
        }
        return result
    }

    /** The list as a text for another app: Cenotes and others make checkboxes of it. */
    fun text(list: List<ShopItem>): String = list.joinToString("\n") { (if (it.done) "- [x] " else "- [ ] ") + it.text }
}
