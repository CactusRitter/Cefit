package com.cefit.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.LocalSnack
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.glass.PillAction
import com.cefit.app.R
import com.cefit.app.think.Cooking
import com.cefit.app.think.Plates
import com.cefit.app.web.Arrival
import com.cefit.app.web.Translator
import com.cefit.app.web.WebRecipe
import java.util.Locale

/** A recipe that has just come from the internet: what it is, before it goes into the book. */
@Composable
fun WebRecipePage(c: Now, nav: Nav) {
    val app = c.app
    val snack = LocalSnack.current
    val context = LocalContext.current
    val now by app.incoming.state.collectAsStateWithLifecycle()
    // Kept, or closed: the page leaves with what it showed.
    var last by remember { mutableStateOf(now) }
    if (now != null) last = now
    LaunchedEffect(now == null) { if (now == null) nav.back("web") }
    val leave = { app.incoming.close(); nav.back("web") }
    val arrival = last ?: return
    val here = arrival as? Arrival.Here
    val known = here?.let { h -> c.recipes.firstOrNull { it.link == h.recipe.link } }
    val keep = { toTry: Boolean ->
        app.incoming.keep(toTry)?.let { id -> snack.show(context, R.string.web_kept); nav.turnInto("recipe:$id") }
        Unit
    }
    Page(
        stringResource(R.string.recipe_new), here?.let { host(it.recipe.link) }, leave,
        actions = if (here == null || here.translating) null else ({
            PillAction(BookIcon, stringResource(R.string.shelf_try), { keep(true) })
            PillAction(Icons.Filled.Check, stringResource(R.string.save), { keep(false) }, selected = true)
        }),
    ) {
        when (arrival) {
            is Arrival.Opening -> GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Quiet(stringResource(R.string.web_opening, host(arrival.link)))
                }
            }
            is Arrival.NoRecipe -> Sorry(R.string.web_none_title, stringResource(R.string.web_none_body)) { SoftButton(stringResource(R.string.web_by_hand), { leave(); nav.sheet { close -> RecipeSheet(null, close) } }) }
            is Arrival.NoConnection -> Sorry(R.string.web_offline_title, stringResource(R.string.web_offline_body, host(arrival.link))) { AccentButton(stringResource(R.string.web_again), { app.incoming.bring(arrival.link) }) }
            Arrival.NoLink -> Sorry(R.string.web_none_title, stringResource(R.string.web_no_link)) { SoftButton(stringResource(R.string.web_by_hand), { leave(); nav.sheet { close -> RecipeSheet(null, close) } }) }
            is Arrival.Here -> {
                Found(arrival.recipe, arrival.original)
                if (known != null) GlassCard { Line(stringResource(R.string.web_known), known.name, { leave(); nav.open("recipe:${known.id}") }) { PlateView(known.look, 42.dp) } }
                Translation(c, arrival)
                val r = arrival.recipe
                if (r.ingredients.isNotEmpty()) Titled(stringResource(R.string.recipe_ingredients_title)) {
                    GlassCard { Column(verticalArrangement = Arrangement.spacedBy(7.dp)) { r.ingredients.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) } } }
                }
                val steps = remember(r.steps) { Cooking.steps(r.steps.joinToString("\n")) }
                if (steps.isNotEmpty()) Titled(stringResource(R.string.recipe_steps)) {
                    GlassCard {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            steps.forEachIndexed { i, step ->
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("${i + 1}", Modifier.width(18.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                                    Text(step.text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (arrival !is Arrival.Here) Tip(IdeaIcon, stringResource(R.string.web_how))
    }
    // Left by any other way (the menu, another tab), nothing is kept half open.
    DisposableEffect(Unit) { onDispose { if ((context as? android.app.Activity)?.isChangingConfigurations != true) app.incoming.close() } }
}

@Composable
private fun Sorry(title: Int, body: String, action: @Composable () -> Unit) = GlassCard {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        Quiet(body)
        action()
    }
}

@Composable
private fun Found(r: WebRecipe, original: WebRecipe?) = GlassCard {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        val guess = original ?: r
        PlateView(remember(guess) { Plates.look(guess.name, guess.ingredients) }, 92.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(r.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            val first = listOfNotNull(r.minutes?.let { stringResource(R.string.length_minutes, it) }, r.portions?.let { pluralStringResource(R.plurals.plan_portions, it, it) })
            val second = listOfNotNull(
                r.ingredients.size.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.web_ingredients, it, it) },
                r.steps.size.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.web_steps, it, it) },
            )
            listOf(first, second).filter { it.isNotEmpty() }.forEach { Text(it.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** A recipe in another language can be translated on the phone; it says first that the language has to be downloaded once. */
@Composable
private fun Translation(c: Now, here: Arrival.Here) {
    val say = rememberSay()
    val to = say.locale.language
    val from = here.recipe.language
    val translator = remember { Translator(c.app) }
    if (here.original != null) { Foot(stringResource(R.string.web_translated, languageName(here.original.language.orEmpty(), say.locale))); return }
    if (from == null || from == to || !translator.knows(from, to)) return
    val ready by produceState(true, from, to) { value = runCatching { translator.ready(from, to) }.getOrDefault(false) }
    GlassCard {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.web_language, languageName(from, say.locale)), style = MaterialTheme.typography.titleMedium)
            Quiet(stringResource(if (here.failed) R.string.web_translate_failed else if (ready) R.string.web_translate_body else R.string.web_translate_download))
            if (here.translating) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 3.dp)
                Quiet(stringResource(R.string.web_translating))
            } else AccentButton(stringResource(R.string.web_translate, languageName(to, say.locale)), { c.app.incoming.translate(to) }, Modifier.fillMaxWidth())
        }
    }
}

private fun languageName(code: String, locale: Locale): String = Locale.forLanguageTag(code).getDisplayLanguage(locale)
