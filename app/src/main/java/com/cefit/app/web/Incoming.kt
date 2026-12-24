package com.cefit.app.web

import com.ce.kit.log.AppLog
import com.ce.kit.net.CeHttp
import com.cefit.app.CefitApp
import com.cefit.app.data.Recipe
import com.cefit.app.think.Plates
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** How a recipe from the internet is getting on. */
sealed interface Arrival {
    data class Opening(val link: String) : Arrival
    /** Here it is, not kept yet. [original] is how it was before it was translated. */
    data class Here(val recipe: WebRecipe, val original: WebRecipe? = null, val translating: Boolean = false, val failed: Boolean = false) : Arrival
    data class NoRecipe(val link: String) : Arrival
    data class NoConnection(val link: String) : Arrival
    /** What was shared has no address in it. */
    data object NoLink : Arrival
}

/** The recipe that has just been shared from the browser. It lives with the app and not with a screen, so turning the phone does not open the page again. */
class Incoming(private val app: CefitApp) {
    private val _state = MutableStateFlow<Arrival?>(null)
    val state: StateFlow<Arrival?> = _state
    private var work: Job? = null

    fun bring(shared: String) {
        work?.cancel()
        val link = WebRecipes.link(shared)
        if (link == null) { _state.value = Arrival.NoLink; return }
        _state.value = Arrival.Opening(link)
        work = app.scope.launch {
            _state.value = try {
                Arrival.Here(WebRecipes.fetch(link, CeHttp.client))
            } catch (e: CancellationException) {
                throw e
            } catch (_: NoRecipeException) {
                Arrival.NoRecipe(link)
            } catch (e: IOException) {
                AppLog.e("recipe", "the page did not open", e)
                Arrival.NoConnection(link)
            } catch (e: Exception) {
                AppLog.e("recipe", "the page could not be understood", e)
                Arrival.NoRecipe(link)
            }
        }
    }

    /** Into the language [to], on the phone itself. */
    fun translate(to: String) {
        val here = _state.value as? Arrival.Here ?: return
        val from = here.recipe.language ?: return
        _state.value = here.copy(translating = true, failed = false)
        work = app.scope.launch {
            _state.value = try {
                val r = here.recipe
                val lines = Translator(app).translate(listOf(r.name) + r.ingredients + r.steps, from, to)
                val ingredients = lines.subList(1, 1 + r.ingredients.size)
                Arrival.Here(r.copy(name = lines[0], ingredients = ingredients, steps = lines.drop(1 + r.ingredients.size), language = to), original = r)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e("recipe", "could not be translated", e)
                here.copy(translating = false, failed = true)
            }
        }
    }

    /** Puts it in the book and returns its id. How it is drawn is guessed from the original: its words are the cook's own. */
    fun keep(toTry: Boolean): String? {
        val here = _state.value as? Arrival.Here ?: return null
        val r = here.recipe; val guess = here.original ?: r
        val recipe = Recipe(
            UUID.randomUUID().toString(), r.name, Plates.look(guess.name, guess.ingredients), r.minutes, (r.portions ?: 2).coerceIn(1, 20),
            r.ingredients.joinToString("\n"), r.steps.joinToString("\n"), Plates.tags(guess.name, guess.ingredients), r.kcal, r.protein, toTry = toTry, link = r.link,
        )
        app.recipes.put(recipe)
        close()
        return recipe.id
    }

    fun close() { work?.cancel(); _state.value = null }
}
