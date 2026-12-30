package com.cefit.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.CalendarCheckbox
import com.ce.kit.ui.CeReveal
import com.ce.kit.ui.CeSizes
import com.ce.kit.ui.GlassDialog
import com.ce.kit.ui.GlassTextField
import com.ce.kit.ui.HairlineDivider
import com.ce.kit.ui.LocalSnack
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.Stepper
import com.ce.kit.ui.TextAction
import com.ce.kit.ui.animatedFill
import com.ce.kit.ui.fadingSides
import com.ce.kit.ui.glass.GlassIconButton
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.PillAction
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.rememberGlassSheetController
import com.ce.kit.ui.settings.SettingsSwitchRow
import com.ce.kit.ui.springClickable
import com.cefit.app.R
import com.cefit.app.data.Look
import com.cefit.app.data.Recipe
import com.cefit.app.data.See
import com.cefit.app.data.Tag
import com.cefit.app.think.Cooking
import com.cefit.app.think.Ingredient
import com.cefit.app.think.Ingredients
import com.cefit.app.think.Planning
import com.cefit.app.think.dish
import java.time.LocalDate
import java.util.UUID

/** The shelves of the book. */
private enum class Shelf(val title: Int, val holds: (Recipe) -> Boolean) {
    ALL(R.string.shelf_all, { true }),
    QUICK(R.string.shelf_quick, { it.quick || (it.minutes ?: 999) <= 20 }),
    BATCH(R.string.shelf_batch, { it.portions >= 3 }),
    TRY(R.string.shelf_try, { it.toTry }),
}

/** The person's own recipes; the book starts empty. */
@Composable
fun RecipesTab(c: Now, nav: Nav, top: Dp) {
    var shelf by rememberSaveable { mutableStateOf(Shelf.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    val words = query.trim()
    val shown = c.recipes.filter { shelf.holds(it) && (words.isEmpty() || it.name.contains(words, true) || it.ingredients.contains(words, true)) }
        .sortedWith(compareByDescending<Recipe> { it.left > 0 }.thenBy { it.name.lowercase() })
    Cards(top, width = 156.dp) {
        if (c.recipes.isEmpty()) card("empty", wide = true) {
            GlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.recipes_empty_title), style = MaterialTheme.typography.titleMedium)
                    if (!c.reads) Quiet(stringResource(R.string.recipes_empty_body))
                    if (!c.reads) AccentButton(stringResource(R.string.recipe_new), { nav.sheet { close -> RecipeSheet(null, close) { nav.open("web") } } })
                    if (!c.reads) SoftButton(stringResource(R.string.recipes_bring), { nav.settings(SettingsRoute.BACKUP) })
                }
            }
            return@card
        }
        if (c.recipes.isEmpty()) return@Cards
        card("plan", wide = true) { PlanDoor(c, nav) }
        // With a handful of recipes one sees them all at once.
        if (c.recipes.size > 4) card("shelves", wide = true) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val scroll = rememberScrollState()
                Row(Modifier.fadingSides(scroll).horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectableChip(stringResource(R.string.log_search), searching, { searching = !searching; query = "" }, role = Role.Checkbox, leading = { Icon(Icons.Filled.Search, null, Modifier.width(CeSizes.iconSmall)) })
                    Shelf.entries.forEach { one -> if (one == Shelf.ALL || c.recipes.any(one.holds)) SelectableChip(stringResource(one.title), shelf == one, { shelf = one }) }
                }
                CeReveal(searching) { GlassTextField(query, { query = it }, placeholder = stringResource(R.string.recipes_search_hint), singleLine = true) }
            }
        }
        shown.forEach { recipe -> card(recipe.id) { RecipeTile(c, recipe) { nav.open("recipe:${recipe.id}") } } }
        if (shown.isEmpty()) card("none", wide = true) { Foot(stringResource(R.string.recipes_none)) }
    }
}

@Composable
private fun RecipeTile(c: Now, recipe: Recipe, onClick: () -> Unit) = GlassCard(onClick = onClick, padding = PaddingValues(horizontal = 10.dp, vertical = 14.dp)) {
    val say = rememberSay()
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PlateView(recipe.look, 92.dp)
        Text(recipe.name, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val below = listOfNotNull(
            recipe.minutes?.takeIf { recipe.left == 0 && !recipe.quick }?.let { stringResource(R.string.length_minutes, it) } ?: recipeNote(recipe).ifEmpty { null },
            recipe.kcal?.takeIf { c.settings.shows(See.KCAL) }?.let { stringResource(R.string.kcal, say.whole(it)) },
            recipe.protein?.takeIf { c.settings.shows(See.PROTEIN) }?.let { stringResource(R.string.protein_grams, say.whole(it)) },
        )
        Text(below.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/** A few words in a small pill that is not a button. */
@Composable
fun Label(text: String) = Text(
    text, Modifier.glass(CircleShape, GlassKind.Card).padding(horizontal = 12.dp, vertical = 6.dp),
    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface,
)

@Composable
fun RecipePage(c: Now, nav: Nav, id: String) {
    val now = c.recipes.firstOrNull { it.id == id }
    // Deleted: the page leaves with what it showed.
    var last by remember(id) { mutableStateOf(now) }
    if (now != null) last = now
    LaunchedEffect(now == null) { if (now == null) nav.back("recipe:$id") }
    val recipe = last ?: return
    val say = rememberSay()
    val context = LocalContext.current
    val snack = LocalSnack.current
    var portions by rememberSaveable(id) { mutableStateOf(recipe.portions) }
    // What is ticked is at home; it is only for this visit, so nothing of it is kept.
    var have by rememberSaveable(id) { mutableStateOf(emptyList<Int>()) }
    val lines = remember(recipe.ingredients) { recipe.ingredients.lines().filter { it.isNotBlank() }.map { Ingredients.read(it) } }
    val steps = remember(recipe.steps) { Cooking.steps(recipe.steps) }
    val factor = portions / recipe.portions.toDouble()
    fun edit() = nav.sheet { close -> RecipeSheet(recipe, close) }
    // With room, what goes in it on one side and what to do on the other: nobody scrolls back with floury hands.
    val two = LocalConfiguration.current.screenWidthDp >= 840 && lines.isNotEmpty() && steps.isNotEmpty()
    Page(recipe.name, madeWords(recipe, c.today, say), { nav.back("recipe:$id") }, end = { if (!c.reads) GlassIconButton(Icons.Filled.Edit, stringResource(R.string.recipe_edit), ::edit) }, actions = {
        if (steps.isNotEmpty()) PillAction(PotIcon, stringResource(R.string.recipe_cook), { nav.open("cook:$id:$portions") }, iconTint = MaterialTheme.colorScheme.primary)
        if (!c.reads) PillAction(FoodIcon, stringResource(R.string.recipe_eat), { nav.sheet { close -> LogSheet(close, recipe.dish()) } })
        if (!c.reads) PillAction(PlanIcon, stringResource(R.string.recipe_plan), { nav.sheet { close -> PickDaySheet(recipe, close) } })
        if (!c.reads && lines.isNotEmpty()) PillAction(CartIcon, stringResource(R.string.recipe_shop), {
            val wanted = Planning.ingredients(recipe, portions).filterNot { one -> have.any { lines.getOrNull(it)?.name == one.name } }
            c.app.plan.buy(wanted, say.locale, setOf(recipe.id).takeIf { have.isEmpty() }.orEmpty())
            snack.show(context.resources.getQuantityString(R.plurals.shop_added, wanted.size, wanted.size))
        })
    }, width = if (two) 1100.dp else CeSizes.maxFormWidth) {
        val inside: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PlateView(recipe.look, 156.dp)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (recipe.toTry) Label(stringResource(R.string.shelf_try))
                recipe.minutes?.let { Label(stringResource(R.string.length_minutes, it)) }
                Tag.entries.filter { it in recipe.tags }.forEach { Label(tagName(it)) }
                recipe.kcal?.takeIf { c.settings.shows(See.KCAL) }?.let { Label(stringResource(R.string.kcal, say.whole(it))) }
                recipe.protein?.takeIf { c.settings.shows(See.PROTEIN) }?.let { Label(stringResource(R.string.protein_grams, say.whole(it))) }
            }
            if (recipe.note.isNotBlank()) Foot(recipe.note)
        }
        if (!c.reads) GlassCard(padding = PaddingValues(horizontal = 17.dp, vertical = 10.dp)) {
            CountRow(stringResource(R.string.recipe_have), stringResource(R.string.recipe_have_body), recipe.left, 0..20) { c.app.recipes.put(recipe.copy(left = it)) }
        }
        if (lines.isNotEmpty()) Titled(stringResource(R.string.recipe_ingredients_title)) {
            GlassCard(padding = PaddingValues(horizontal = 17.dp, vertical = 10.dp)) {
                CountRow(stringResource(R.string.recipe_portions), null, portions, 1..20) { portions = it }
                HairlineDivider(Modifier.padding(top = 8.dp, bottom = 2.dp))
                lines.forEachIndexed { i, line ->
                    if (line.amount == null && line.name.endsWith(":")) Text(line.name, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleSmall)
                    else IngredientRow(Ingredients.times(line, factor), i in have, say) { on -> have = if (on) have + i else have - i }
                }
            }
            if (!c.reads) Foot(stringResource(R.string.recipe_tick))
        }
        }
        val todo: @Composable ColumnScope.() -> Unit = {
        if (steps.isNotEmpty()) Titled(stringResource(R.string.recipe_steps)) {
            GlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    steps.forEachIndexed { i, step ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("${i + 1}", Modifier.width(18.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(step.text, style = MaterialTheme.typography.bodyMedium)
                                step.why?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                        }
                    }
                }
            }
        }
        recipe.link?.let { link ->
            TextAction(stringResource(R.string.recipe_page, host(link)), { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) } }, Modifier.align(Alignment.CenterHorizontally))
        }
        }
        if (two) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column(Modifier.weight(0.8f), verticalArrangement = Arrangement.spacedBy(11.dp), content = inside)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(11.dp), content = todo)
        } else {
            inside(); todo()
        }
    }
}

fun host(link: String): String = Uri.parse(link).host.orEmpty().removePrefix("www.")

/** "La hiciste el 10 de diciembre", or where it came from. Nothing about how long ago: it is no debt. */
@Composable
private fun madeWords(recipe: Recipe, today: LocalDate, say: Say): String? =
    recipe.made.lastOrNull()?.let { stringResource(R.string.recipe_made, say.near(it, today)) } ?: recipe.link?.let { host(it) }

@Composable
private fun CountRow(title: String, below: String?, value: Int, range: IntRange, onChange: (Int) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        if (below != null) Text(below, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Stepper(value, onChange, range, value.toString())
}

/** An ingredient to tick: how much of it and what it is. */
@Composable
private fun IngredientRow(ingredient: Ingredient, have: Boolean, say: Say, onHave: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    val colors = MaterialTheme.colorScheme
    val ink = if (have) colors.onSurfaceVariant else colors.onSurface
    CalendarCheckbox(have, onHave, colors.primary, Ingredients.line(ingredient, say.locale))
    Ingredients.amount(ingredient, say.locale)?.let { Text(it, Modifier.width(108.dp).padding(start = 4.dp, end = 8.dp), style = MaterialTheme.typography.titleSmall, color = ink) }
    Column(Modifier.weight(1f).padding(start = 4.dp)) {
        Text(ingredient.name, style = MaterialTheme.typography.bodyMedium, color = ink)
        ingredient.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
    }
}

/** Which day to have it: the next ones, with what there is already on each. */
@Composable
fun PickDaySheet(recipe: Recipe, close: () -> Unit) {
    val c = LocalNow.current
    val say = rememberSay()
    val snack = LocalSnack.current
    val controller = rememberGlassSheetController()
    val saved = stringResource(R.string.plan_saved)
    FormSheet(stringResource(R.string.plan_which_day), close, controller = controller) {
        Column {
            repeat(Planning.DAYS) { i ->
                val day = c.today.plusDays(i.toLong())
                val there = c.plan.dinners[day]?.let { id -> c.recipes.firstOrNull { it.id == id } }
                if (i > 0) HairlineDivider()
                Line(planDay(day, c.today, say), there?.name ?: stringResource(R.string.plan_free), {
                    c.app.plan.dinner(day, recipe.id); snack.show(saved); controller.close()
                }) { if (there != null) PlateView(there.look, 38.dp) else Bubble(PlanIcon) }
            }
        }
    }
}

/** Writing a recipe or changing one. Only the name is needed. [onArrival]: a link was given and its page is being opened. */
@Composable
fun RecipeSheet(recipe: Recipe?, close: () -> Unit, onArrival: () -> Unit = {}) {
    val c = LocalNow.current
    val controller = rememberGlassSheetController()
    var r by remember { mutableStateOf(recipe ?: Recipe(UUID.randomUUID().toString(), "", Look.CHICKEN)) }
    var kcal by remember { mutableStateOf(r.kcal?.toString().orEmpty()) }
    var protein by remember { mutableStateOf(r.protein?.toString().orEmpty()) }
    var link by remember { mutableStateOf("") }
    var asking by remember { mutableStateOf(false) }
    FormSheet(stringResource(if (recipe == null) R.string.recipe_new else R.string.recipe_edit), close, expandable = true, controller = controller) {
        if (recipe == null) {
            Quiet(stringResource(R.string.recipe_from_web))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassTextField(link, { link = it }, Modifier.weight(1f), placeholder = stringResource(R.string.recipe_link), singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                CeReveal(link.isNotBlank()) { SoftButton(stringResource(R.string.recipe_fetch), { c.app.incoming.bring(link); onArrival(); controller.close() }) }
            }
            HairlineDivider()
        }
        OneLineField(r.name, { r = r.copy(name = it) }, stringResource(R.string.recipe_name))
        val scroll = rememberScrollState()
        Row(Modifier.fadingSides(scroll).horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Look.entries.forEach { look ->
                val on = r.look == look
                Box(
                    Modifier.springClickable(role = Role.RadioButton, shape = CircleShape) { r = r.copy(look = look) }
                        .background(animatedFill(MaterialTheme.colorScheme.primary.takeIf { on }), CircleShape).padding(3.dp).semantics { selected = on },
                ) { PlateView(look, 54.dp) }
            }
        }
        OneLineField(r.minutes?.toString().orEmpty(), { t -> r = r.copy(minutes = t.filter(Char::isDigit).take(3).toIntOrNull()) }, stringResource(R.string.recipe_minutes), KeyboardOptions(keyboardType = KeyboardType.Number))
        CountRow(stringResource(R.string.recipe_portions), null, r.portions, 1..20) { r = r.copy(portions = it) }
        TagChips(r.tags, Tag.entries - Tag.FULL) { r = r.copy(tags = it) }
        AmountFields(c, kcal, { kcal = it }, protein, { protein = it })
        SettingsSwitchRow(stringResource(R.string.recipe_quick_title), r.quick, { r = r.copy(quick = it) }, stringResource(R.string.recipe_quick_body))
        SettingsSwitchRow(stringResource(R.string.shelf_try), r.toTry, { r = r.copy(toTry = it) }, stringResource(R.string.recipe_try_body))
        GlassTextField(r.ingredients, { r = r.copy(ingredients = it) }, label = stringResource(R.string.recipe_ingredients), minLines = 4)
        GlassTextField(r.steps, { r = r.copy(steps = it) }, label = stringResource(R.string.recipe_steps_field), minLines = 4)
        Text(stringResource(R.string.recipe_why_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OneLineField(r.note, { r = r.copy(note = it) }, stringResource(R.string.recipe_note))
        AccentButton(stringResource(R.string.save), {
            val done = r.copy(name = r.name.trim(), note = r.note.trim(), kcal = kcal.toIntOrNull(), protein = protein.toIntOrNull())
            c.app.recipes.put(if (recipe == null) done else done.changedFrom(recipe))
            controller.close()
        }, Modifier.fillMaxWidth(), enabled = r.name.isNotBlank())
        if (recipe != null) TextAction(stringResource(R.string.recipe_delete), { asking = true }, Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.error)
    }
    if (recipe != null) GlassDialog(
        asking, stringResource(R.string.recipe_delete), stringResource(R.string.recipe_delete_body), stringResource(R.string.delete),
        { asking = false; c.app.recipes.remove(recipe.id); controller.close() }, { asking = false }, destructive = true,
    )
}

/** The kit's field for one line with its name inside. */
@Composable
fun OneLineField(value: String, onChange: (String) -> Unit, label: String, keys: KeyboardOptions = KeyboardOptions.Default) =
    GlassTextField(value, onChange, label = label, singleLine = true, keyboardOptions = keys)
