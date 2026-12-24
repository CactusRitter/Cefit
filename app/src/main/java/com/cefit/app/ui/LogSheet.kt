package com.cefit.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.CameraIcon
import com.ce.kit.ui.CeRadius
import com.ce.kit.ui.CeReveal
import com.ce.kit.ui.CeSizes
import com.ce.kit.ui.CeSwap
import com.ce.kit.ui.GlassDialog
import com.ce.kit.ui.GlassDialogRow
import com.ce.kit.ui.GlassSheet
import com.ce.kit.ui.GlassTextField
import com.ce.kit.ui.ImageIcon
import com.ce.kit.ui.LocalSnack
import com.ce.kit.ui.SectionTitle
import com.ce.kit.ui.SelectableChip
import com.ce.kit.ui.TextAction
import com.ce.kit.ui.animatedFill
import com.ce.kit.ui.rememberGlassSheetController
import com.ce.kit.ui.springClickable
import com.cefit.app.R
import com.cefit.app.data.Look
import com.cefit.app.data.Meal
import com.cefit.app.data.See
import com.cefit.app.data.Tag
import com.cefit.app.think.Dish
import com.cefit.app.think.Dishes
import com.cefit.app.think.dish
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.launch

@Composable
fun tagName(tag: Tag): String = stringResource(when (tag) {
    Tag.PROTEIN -> R.string.tag_protein
    Tag.VEG -> R.string.tag_veg
    Tag.CARB -> R.string.tag_carb
    Tag.SWEET -> R.string.tag_sweet
    Tag.FULL -> R.string.tag_full
})

/** The plates Cefit comes with, for whoever has not written anything yet: everyday food, in the language of the app. */
@Composable
fun rememberStarters(): List<Dish> {
    val p = Tag.PROTEIN; val v = Tag.VEG; val c = Tag.CARB
    return listOf(
        Dish(stringResource(R.string.dish_yogurt), Look.YOGURT, setOf(p), quick = true),
        Dish(stringResource(R.string.dish_eggs), Look.EGG, setOf(p, c), quick = true),
        Dish(stringResource(R.string.dish_salad), Look.SALAD, setOf(p, v), quick = true),
        Dish(stringResource(R.string.dish_chicken), Look.CHICKEN, setOf(p, v)),
        Dish(stringResource(R.string.dish_pasta), Look.PASTA, setOf(c)),
        Dish(stringResource(R.string.dish_soup), Look.SOUP, setOf(v)),
        Dish(stringResource(R.string.dish_rice), Look.RICE, setOf(c, v)),
        Dish(stringResource(R.string.dish_lentils), Look.LENTILS, setOf(p, v)),
        Dish(stringResource(R.string.dish_fish), Look.FISH, setOf(p, v)),
        Dish(stringResource(R.string.dish_roast), Look.ROAST, setOf(p, c)),
        Dish(stringResource(R.string.dish_bread), Look.BREAD, setOf(c)),
        Dish(stringResource(R.string.dish_fruit), Look.FRUIT, emptySet()),
        Dish(stringResource(R.string.dish_sweet), Look.SWEET, setOf(Tag.SWEET)),
    )
}

private enum class Find { USUAL, RECIPES, SEARCH }

/** "What did you eat?": two taps, a plate and done. [start] comes already chosen; [editing] is something written before. */
@Composable
fun LogSheet(close: () -> Unit, start: Dish? = null, editing: Meal? = null) {
    val c = LocalNow.current
    val say = rememberSay()
    val starters = rememberStarters()
    val now = remember { System.currentTimeMillis() }
    val controller = rememberGlassSheetController()
    val snack = LocalSnack.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val first = start ?: editing?.dish()
    var find by remember { mutableStateOf(Find.USUAL) }
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(first) }
    var tags by remember { mutableStateOf(first?.tags.orEmpty()) }
    var kcal by remember { mutableStateOf(first?.kcal?.toString().orEmpty()) }
    var protein by remember { mutableStateOf(first?.protein?.toString().orEmpty()) }
    // How many plates of it: only asked of whoever counts.
    var plates by remember { mutableStateOf(1.0) }
    var yesterday by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    fun pick(dish: Dish) {
        // Tapped again, it lets go of it.
        if (picked?.name == dish.name && picked?.recipe == dish.recipe) { picked = null; tags = emptySet(); kcal = ""; protein = ""; return }
        // A photo just taken stays: choosing a plate then only says what is in it.
        val taken = picked?.takeIf { it.name.isEmpty() }?.photo
        plates = 1.0
        picked = if (taken != null) dish.copy(photo = taken) else dish
        tags = dish.tags; kcal = dish.kcal?.toString().orEmpty(); protein = dish.protein?.toString().orEmpty()
    }
    fun many(count: Double) {
        plates = count
        picked?.kcal?.let { kcal = Math.round(it * count).toString() }
        picked?.protein?.let { protein = Math.round(it * count).toString() }
    }
    val unnamed = stringResource(R.string.dish_unnamed)
    val noPhoto = stringResource(R.string.photo_failed)
    val keep: (Uri) -> Unit = { uri ->
        scope.launch {
            val name = c.app.meals.keepPhoto(uri)
            if (name == null) snack.show(noPhoto) else picked = (picked ?: Dish("", Look.SALAD)).copy(photo = name)
        }
    }
    val shot = remember { File(context.cacheDir, "camera").apply { mkdirs() }.let { File(it, "plate.jpg") } }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken -> if (taken) keep(Uri.fromFile(shot)) }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) keep(uri) }

    fun done() {
        val dish = picked ?: return
        val at = when {
            editing != null -> editing.at
            yesterday -> LocalDateTime.now().minusDays(1).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            else -> System.currentTimeMillis()
        }
        val meal = Meal(editing?.id ?: UUID.randomUUID().toString(), at, dish.name.trim().ifEmpty { unnamed }, dish.look, dish.photo, tags, kcal.toIntOrNull(), protein.toIntOrNull(), dish.recipe)
        if (editing != null) c.app.meals.put(meal) else {
            c.app.meals.add(meal)
            if (dish.recipe != null) c.app.recipes.eat(dish.recipe)
        }
        snack.show(context, if (editing != null) R.string.log_changed else R.string.log_done)
        controller.close()
    }

    GlassSheet(onDismissed = close, controller = controller, paneTitle = stringResource(R.string.log_title)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(if (editing == null) R.string.log_title else R.string.log_edit), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                if (editing != null) TextAction(stringResource(R.string.delete), { c.app.meals.remove(editing.id); controller.close() }, color = MaterialTheme.colorScheme.error)
            }
            if (editing == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                fun turn(to: Find) { find = if (find == to) Find.USUAL else to }
                if (c.recipes.isNotEmpty()) FindButton(BookIcon, stringResource(R.string.log_recipe), find == Find.RECIPES, Modifier.weight(1f)) { turn(Find.RECIPES) }
                FindButton(PhotoIcon, stringResource(R.string.log_photo), false, Modifier.weight(1f)) { asking = true }
                FindButton(Icons.Filled.Search, stringResource(R.string.log_search), find == Find.SEARCH, Modifier.weight(1f)) { turn(Find.SEARCH) }
            }
            val withPhoto = picked?.takeIf { it.photo != null || editing != null }
            if (withPhoto != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PlateView(withPhoto.look, 86.dp, photo = withPhoto.photo?.let(c.app.meals::photo))
                GlassTextField(withPhoto.name, { picked = withPhoto.copy(name = it) }, Modifier.weight(1f), placeholder = stringResource(R.string.dish_name), singleLine = true)
            }
            if (editing == null) CeSwap(find) { how ->
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when (how) {
                        Find.USUAL -> {
                            SectionTitle(R.string.log_usual)
                            val usual = remember(c.meals) { Dishes.usual(c.meals, starters, now, 6) }
                            // One that came chosen from elsewhere (a recipe) goes first, so it is seen.
                            DishGrid((listOfNotNull(first) + usual).distinctBy { it.name.lowercase() }.take(6), picked, ::pick)
                        }
                        Find.RECIPES -> DishGrid(c.recipes.sortedByDescending { it.left }.map { it.dish() }, picked, ::pick)
                        Find.SEARCH -> {
                            GlassTextField(query, { query = it }, placeholder = stringResource(R.string.log_search_hint), singleLine = true)
                            val found = remember(query, c.meals, c.recipes) { Dishes.search(query, c.meals, c.recipes, starters, now).take(9) }
                            DishGrid(found, picked, ::pick)
                            val new = query.trim()
                            if (new.isNotEmpty() && found.none { it.name.equals(new, true) }) {
                                val dish = Dish(new.replaceFirstChar { it.titlecase(say.locale) }, Look.SALAD)
                                SelectableChip(stringResource(R.string.log_new, dish.name), picked?.name == dish.name, { pick(dish) })
                            }
                        }
                    }
                }
            }
            CeReveal(picked != null) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (c.settings.shows(See.PLATE_TAGS)) {
                        SectionTitle(R.string.log_had)
                        TagChips(tags) { tags = it }
                    }
                    AmountFields(c, kcal, { kcal = it }, protein, { protein = it })
                    if ((c.settings.shows(See.KCAL) && picked?.kcal != null) || (c.settings.shows(See.PROTEIN) && picked?.protein != null)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0.5 to "½", 1.0 to "1", 1.5 to "1½", 2.0 to "2").forEach { (count, text) -> SelectableChip(text, plates == count, { many(count) }) }
                    }
                    if (editing == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectableChip(stringResource(R.string.day_today_title), !yesterday, { yesterday = false })
                        SelectableChip(stringResource(R.string.day_yesterday_title), yesterday, { yesterday = true })
                    }
                }
            }
            if (!c.settings.shows(See.KCAL)) Text(stringResource(R.string.log_calm), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AccentButton(stringResource(R.string.done), ::done, Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp), enabled = picked != null)
    }
    GlassDialog(asking, stringResource(R.string.log_photo), "", null, {}, { asking = false }) {
        Column {
            GlassDialogRow(CameraIcon, stringResource(R.string.photo_take), {
                asking = false
                runCatching { camera.launch(FileProvider.getUriForFile(context, context.packageName + ".photos", shot)) }.onFailure { snack.show(noPhoto) }
            })
            GlassDialogRow(ImageIcon, stringResource(R.string.photo_choose), {
                asking = false
                gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            })
        }
    }
}

/** Calories and protein of one portion, only for whoever sees them. */
@Composable
fun AmountFields(c: Now, kcal: String, onKcal: (String) -> Unit, protein: String, onProtein: (String) -> Unit) {
    val withKcal = c.settings.shows(See.KCAL); val withProtein = c.settings.shows(See.PROTEIN)
    if (!withKcal && !withProtein) return
    val digits = { text: String -> text.filter(Char::isDigit).take(4) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val keys = KeyboardOptions(keyboardType = KeyboardType.Number)
        if (withKcal) GlassTextField(kcal, { onKcal(digits(it)) }, Modifier.weight(1f), label = stringResource(R.string.kcal_label), singleLine = true, keyboardOptions = keys)
        if (withProtein) GlassTextField(protein, { onProtein(digits(it)) }, Modifier.weight(1f), label = stringResource(R.string.protein_label), singleLine = true, keyboardOptions = keys)
    }
}

@Composable
fun TagChips(tags: Set<Tag>, among: List<Tag> = Tag.entries, onChange: (Set<Tag>) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    among.forEach { tag ->
        val on = tag in tags
        SelectableChip(tagName(tag), on, { onChange(if (on) tags - tag else tags + tag) }, role = Role.Checkbox, leading = if (!on) null else {
            { Icon(Icons.Filled.Check, null, Modifier.size(CeSizes.iconSmall), tint = MaterialTheme.colorScheme.primary) }
        })
    }
}

@Composable
private fun FindButton(icon: ImageVector, text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = rounded(CeRadius.tile)
    Column(
        modifier.springClickable(role = Role.Button, shape = shape, onClick = onClick)
            .background(if (on) colors.primary else colors.primaryContainer.copy(alpha = 0.85f), shape)
            .padding(horizontal = 6.dp, vertical = 10.dp).semantics { selected = on },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        val ink = if (on) colors.onPrimary else colors.primary
        Icon(icon, null, Modifier.size(CeSizes.icon), tint = ink)
        Text(text, style = MaterialTheme.typography.labelLarge, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Plates three by three; the chosen one stands on the accent. */
@Composable
private fun DishGrid(dishes: List<Dish>, picked: Dish?, onPick: (Dish) -> Unit) {
    val c = LocalNow.current
    val colors = MaterialTheme.colorScheme
    dishes.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { dish ->
                val on = picked != null && picked.name == dish.name && picked.recipe == dish.recipe
                val shape = rounded(CeRadius.tile)
                Column(
                    Modifier.weight(1f).springClickable(role = Role.Button, shape = shape) { onPick(dish) }
                        .background(animatedFill(colors.primaryContainer.takeIf { on }), shape).padding(horizontal = 4.dp, vertical = 8.dp).semantics { selected = on },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    PlateView(dish.look, 72.dp, photo = dish.photo?.let(c.app.meals::photo))
                    Text(dish.name, Modifier.heightIn(min = 34.dp), style = MaterialTheme.typography.labelMedium, color = colors.onSurface, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            repeat(3 - row.size) { Box(Modifier.weight(1f)) }
        }
    }
}
