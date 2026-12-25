package com.cefit.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.TextAction
import com.ce.kit.ui.fadingSides
import com.ce.kit.ui.springClickable
import com.cefit.app.R
import com.cefit.app.data.See
import com.cefit.app.data.Tag
import java.time.LocalDate

@Composable
fun weekName(today: LocalDate, back: Int, say: Say): String = when (back) {
    0 -> stringResource(R.string.week_this)
    1 -> stringResource(R.string.week_last)
    else -> weekStart(today, say).minusWeeks(back.toLong()).let { say.day(it, today) + " – " + say.day(it.plusDays(6), today) }
}

/** The plates of a week. A day without any is not there, and nobody says so. */
@Composable
fun FoodTab(c: Now, nav: Nav, top: Dp, week: MutableState<Int>) {
    val say = rememberSay()
    val start = weekStart(c.today, say).minusWeeks(week.value.toLong())
    val meals = c.meals.filter { it.at.day() in start..start.plusDays(6) }
    val days = meals.groupBy { it.at.day() }.toSortedMap()
    val earlier = c.meals.any { it.at.day() < start }
    Cards(top) {
        card("days") {
            GlassCard(padding = PaddingValues(horizontal = 17.dp, vertical = 8.dp)) {
                if (days.isEmpty()) Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.food_empty_title), style = MaterialTheme.typography.titleMedium)
                    if (!c.reads) Quiet(stringResource(R.string.food_empty_body))
                    if (!c.reads) AccentButton(stringResource(R.string.log_title), { nav.sheet { close -> LogSheet(close) } })
                }
                days.entries.forEachIndexed { i, (day, eaten) ->
                    if (i > 0) com.ce.kit.ui.HairlineDivider()
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            say.letter(day), Modifier.width(20.dp).semantics { contentDescription = say.weekday(day) }, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
                            color = if (day == c.today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            eaten.forEach { meal ->
                                PlateView(
                                    meal.look, 46.dp,
                                    Modifier.semantics { contentDescription = meal.name }
                                        .then(if (c.reads) Modifier else Modifier.springClickable(role = Role.Button, shape = CircleShape) { nav.sheet { close -> LogSheet(close, editing = meal) } }),
                                    meal.photo?.let(c.app.meals::photo),
                                )
                            }
                        }
                        val amounts = listOfNotNull(
                            eaten.sumOf { it.kcal ?: 0 }.takeIf { it > 0 && c.settings.shows(See.KCAL) }?.let { stringResource(R.string.kcal, say.whole(it)) },
                            eaten.sumOf { it.protein ?: 0 }.takeIf { it > 0 && c.settings.shows(See.PROTEIN) }?.let { stringResource(R.string.grams, say.whole(it)) },
                        )
                        if (amounts.isNotEmpty()) Text(amounts.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
                    }
                }
                if (earlier || week.value > 0) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (earlier) TextAction(stringResource(R.string.week_before), { week.value++ }) else Text("")
                    if (week.value > 0) TextAction(stringResource(R.string.week_after), { week.value-- })
                }
            }
        }
        val protein = meals.count { Tag.PROTEIN in it.tags }
        val veg = meals.count { Tag.VEG in it.tags }
        if (c.settings.shows(See.PLATE_TAGS) && protein + veg > 0) card("tags") {
            StatRow {
                if (protein > 0) Stat(pluralStringResource(R.plurals.meals_count, protein, protein), stringResource(R.string.with_protein), Modifier.weight(1f).fillMaxHeight())
                if (veg > 0) Stat(pluralStringResource(R.plurals.meals_count, veg, veg), stringResource(R.string.with_veg), Modifier.weight(1f).fillMaxHeight())
            }
        }
        if (days.isNotEmpty()) card("calm") { Tip(HeartIcon, stringResource(R.string.food_calm)) }
        if (c.recipes.isNotEmpty()) card("ideas") {
            Titled(stringResource(R.string.food_ideas)) {
                val scroll = rememberScrollState()
                Row(Modifier.fadingSides(scroll).horizontalScroll(scroll), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    c.recipes.sortedWith(compareByDescending<com.cefit.app.data.Recipe> { it.left > 0 }.thenBy { it.minutes ?: 999 }).take(8).forEach { recipe ->
                        GlassCard(Modifier.width(138.dp), { nav.open("recipe:${recipe.id}") }, PaddingValues(12.dp)) {
                            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                PlateView(recipe.look, 72.dp)
                                Text(recipe.name, Modifier.heightIn(min = 36.dp), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(recipeNote(recipe), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun recipeNote(recipe: com.cefit.app.data.Recipe): String = when {
    recipe.left > 0 -> stringResource(R.string.recipe_cooked)
    recipe.quick -> stringResource(R.string.recipe_quick)
    recipe.minutes != null -> stringResource(R.string.length_minutes, recipe.minutes)
    else -> ""
}
