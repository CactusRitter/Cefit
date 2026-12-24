package com.cefit.app.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.CalendarCheckbox
import com.ce.kit.ui.CeReveal
import com.ce.kit.ui.GlassDialog
import com.ce.kit.ui.GlassDialogRow
import com.ce.kit.ui.GlassTextField
import com.ce.kit.ui.HairlineDivider
import com.ce.kit.ui.PlainIconButton
import com.ce.kit.ui.RemoveIcon
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.TextAction
import com.ce.kit.ui.rememberGlassSheetController
import com.cefit.app.R
import com.cefit.app.data.Recipe
import com.cefit.app.think.Ingredients
import com.cefit.app.think.Planning
import com.cefit.app.think.ToCook
import com.cefit.app.think.dish
import java.time.LocalDate

/** "Hoy", "Mañana", "Viernes". */
@Composable
fun planDay(day: LocalDate, today: LocalDate, say: Say): String = when (day) {
    today -> stringResource(R.string.day_today_title)
    today.plusDays(1) -> stringResource(R.string.day_tomorrow_title)
    else -> say.weekday(day).replaceFirstChar { it.titlecase(say.locale) }
}

/** The way into the plan from the recipes: the next dinners, or what the plan is for. */
@Composable
fun PlanDoor(c: Now, nav: Nav) = GlassCard(onClick = { nav.open("plan") }) {
    val next = Planning.ahead(c.plan, c.today).values.distinct().mapNotNull { id -> c.recipes.firstOrNull { it.id == id } }
    val toBuy = c.plan.shopping.count { !it.done }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stringResource(R.string.plan_title), style = MaterialTheme.typography.titleMedium)
            val below = if (toBuy > 0) pluralStringResource(R.plurals.shop_count, toBuy, toBuy) else if (next.isEmpty()) stringResource(R.string.plan_door) else next.joinToString(", ") { it.name }
            Text(below, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
        Plates(next.take(3))
    }
}

/** A few plates, each one a little over the one before. */
@Composable
private fun Plates(recipes: List<Recipe>) = Row { recipes.forEachIndexed { i, r -> Box(Modifier.offset(x = (-12 * i).dp)) { PlateView(r.look, 46.dp) } } }

/** The dinners of the next days and what to buy for them. A day without anything is a free day. */
@Composable
fun PlanPage(c: Now, nav: Nav) {
    val say = rememberSay()
    val cook = remember(c.plan, c.recipes, c.today) { Planning.toCook(c.plan, c.recipes, c.today) }
    Page(stringResource(R.string.plan_title), stringResource(R.string.plan_subtitle), { nav.back("plan") }) {
        val real = cook.filterNot { it.recipe.quick }
        if (real.isNotEmpty()) GlassCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(pluralStringResource(R.plurals.plan_cook, real.size, real.size), style = MaterialTheme.typography.titleMedium)
                    val portions = real.sumOf { it.portions }
                    val time = real.mapNotNull { it.recipe.minutes }.sum().takeIf { it > 0 }
                    Text(listOfNotNull(time?.let { say.length(it) }, pluralStringResource(R.plurals.plan_portions, portions, portions)).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Plates(real.map { it.recipe }.take(3))
            }
        }
        GlassCard(padding = PaddingValues(vertical = 4.dp)) {
            repeat(Planning.DAYS) { i ->
                val day = c.today.plusDays(i.toLong())
                val recipe = c.plan.dinners[day]?.let { id -> c.recipes.firstOrNull { it.id == id } }
                if (i > 0) HairlineDivider(Modifier.padding(horizontal = 17.dp))
                val below = if (recipe == null) stringResource(R.string.plan_free) else listOfNotNull(planDay(day, c.today, say), recipeNote(recipe).ifEmpty { null }).joinToString(" · ")
                Line(recipe?.name ?: planDay(day, c.today, say), below, if (!c.reads) ({ nav.sheet { close -> DayDialog(day, recipe, nav, close) } }) else recipe?.let { r -> { nav.open("recipe:${r.id}") } }) {
                    if (recipe != null) PlateView(recipe.look, 42.dp) else Bubble(PlanIcon)
                }
            }
        }
        if (!c.reads || c.plan.shopping.isNotEmpty()) Shopping(c, cook, say)
    }
}

/** What can be done with a day: with a dinner, open it, change it or leave the day free; without one, choose. */
@Composable
private fun DayDialog(day: LocalDate, recipe: Recipe?, nav: Nav, close: () -> Unit) {
    val c = LocalNow.current
    val say = rememberSay()
    val choose = { nav.sheet { end -> PickRecipeSheet(day, end) } }
    if (recipe == null) { LaunchedEffect(Unit) { choose() }; return }
    GlassDialog(true, recipe.name, planDay(day, c.today, say), null, {}, close) {
        Column {
            GlassDialogRow(BookIcon, stringResource(R.string.plan_open), { close(); nav.open("recipe:${recipe.id}") })
            GlassDialogRow(FoodIcon, stringResource(R.string.recipe_eat), { nav.sheet { end -> LogSheet(end, recipe.dish()) } })
            GlassDialogRow(PlanIcon, stringResource(R.string.plan_change), choose)
            GlassDialogRow(MoonIcon, stringResource(R.string.plan_leave_free), { c.app.plan.dinner(day, null); close() })
        }
    }
}

@Composable
private fun PickRecipeSheet(day: LocalDate, close: () -> Unit) {
    val c = LocalNow.current
    val say = rememberSay()
    val controller = rememberGlassSheetController()
    FormSheet(planDay(day, c.today, say), close, expandable = true, controller = controller) {
        if (c.recipes.isEmpty()) Quiet(stringResource(R.string.recipes_empty_body))
        Column {
            c.recipes.sortedWith(compareByDescending<Recipe> { it.left > 0 }.thenBy { it.name.lowercase() }).forEachIndexed { i, recipe ->
                if (i > 0) HairlineDivider()
                Line(recipe.name, recipeNote(recipe), { c.app.plan.dinner(day, recipe.id); controller.close() }) { PlateView(recipe.look, 42.dp) }
            }
        }
    }
}

/** The shopping list: it comes from the plan and the recipes, or is typed; and it goes to another app as a list with boxes. */
@Composable
private fun Shopping(c: Now, cook: List<ToCook>, say: Say) = GlassCard(padding = PaddingValues(horizontal = 17.dp, vertical = 12.dp)) {
    val context = LocalContext.current
    val items = c.plan.shopping
    val waiting = items.count { !it.done }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(if (waiting > 0) pluralStringResource(R.plurals.shop_title, waiting, waiting) else stringResource(R.string.shop), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if (items.isNotEmpty()) TextAction(stringResource(R.string.shop_send), {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TITLE, context.getString(R.string.shop)).putExtra(Intent.EXTRA_TEXT, Planning.text(items.filterNot { it.done }.ifEmpty { items }))
            runCatching { context.startActivity(Intent.createChooser(send, context.getString(R.string.shop))) }
        })
    }
    val new = cook.filter { it.recipe.id !in c.plan.listed && it.recipe.ingredients.isNotBlank() }
    CeReveal(!c.reads && new.isNotEmpty()) {
        AccentButton(stringResource(R.string.shop_from_plan), {
            c.app.plan.buy(new.flatMap { Planning.ingredients(it.recipe, it.portions) }, say.locale, new.map { it.recipe.id }.toSet())
        }, Modifier.fillMaxWidth().padding(vertical = 8.dp))
    }
    items.sortedBy { it.done }.forEach { item ->
        key(item.id) {
            Row(Modifier.fillMaxWidth().padding(vertical = if (c.reads) 10.dp else 0.dp), verticalAlignment = Alignment.CenterVertically) {
                val read = remember(item.text) { Ingredients.read(item.text) }
                val ink = if (item.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                if (!c.reads) CalendarCheckbox(item.done, { c.app.plan.check(item.id, it) }, MaterialTheme.colorScheme.primary, item.text)
                Ingredients.amount(read, say.locale)?.let { Text(it, Modifier.width(108.dp).padding(start = 4.dp, end = 8.dp), style = MaterialTheme.typography.titleSmall, color = ink) }
                Text(read.name, Modifier.weight(1f).padding(start = 4.dp), style = MaterialTheme.typography.bodyMedium, color = ink)
                if (!c.reads) PlainIconButton(RemoveIcon, stringResource(R.string.delete), { c.app.plan.remove(item.id) })
            }
        }
    }
    if (c.reads) return@GlassCard
    var typed by rememberSaveable { mutableStateOf("") }
    fun add() { if (typed.isNotBlank()) c.app.plan.buy(typed.lines().filter { it.isNotBlank() }.map { Ingredients.read(it) }, say.locale); typed = "" }
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GlassTextField(
            typed, { typed = it }, Modifier.weight(1f), placeholder = stringResource(R.string.shop_add), singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { add() }),
        )
        CeReveal(typed.isNotBlank()) { SoftButton(stringResource(R.string.shop_put), ::add) }
    }
    if (items.any { it.done }) TextAction(stringResource(R.string.shop_clear), c.app.plan::clearDone)
}
