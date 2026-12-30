package com.cefit.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import com.ce.kit.log.AppLog
import com.cefit.app.think.Ingredient
import com.cefit.app.think.Planning
import java.io.File
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MealStore(private val context: Context, scope: CoroutineScope) :
    JsonStore<List<Meal>>(File(context.filesDir, "meals.json"), emptyList(), scope, Json::meals, Json::meals) {

    val photos = File(context.filesDir, "photos").apply { mkdirs() }

    fun add(meal: Meal) = change { (it + meal).sortedBy { m -> m.at } }
    fun put(meal: Meal) = change { list -> list.map { if (it.id == meal.id) meal else it }.sortedBy { it.at } }
    fun remove(id: String) {
        val photo = state.value.firstOrNull { it.id == id }?.photo
        change { list -> list.filterNot { it.id == id } }
        // The same photo may serve again for a plate eaten another day.
        if (photo != null && state.value.none { it.photo == photo }) File(photos, photo).delete()
    }

    fun photo(name: String) = File(photos, name)

    /** Photos taken for something that was not written down in the end; the ones of today may still be waiting for their "Done". */
    fun tidy(now: Long = System.currentTimeMillis()) {
        if (damaged) return
        val used = state.value.mapNotNull { it.photo }.toSet()
        photos.listFiles()?.filter { it.name !in used && now - it.lastModified() > 24 * 3_600_000 }?.forEach { it.delete() }
    }

    /** Keeps a small copy of a photo (a plate is shown small) and returns its name, or null if it cannot be read. */
    suspend fun keepPhoto(from: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val bitmap = readPhoto(context, from, SIDE)
            val name = UUID.randomUUID().toString() + ".jpg"
            File(photos, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            name
        } catch (e: Exception) {
            AppLog.e("photo", "could not be read", e)
            null
        }
    }

    private companion object { const val SIDE = 640 }
}

/** The photo at [from], no bigger than [side] on its shorter side. */
internal fun readPhoto(context: Context, from: Uri, side: Int): Bitmap {
    if (Build.VERSION.SDK_INT >= 28) return ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, from)) { decoder, info, _ ->
        val scale = side.toFloat() / minOf(info.size.width, info.size.height)
        if (scale < 1) decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }
    @Suppress("DEPRECATION")
    val whole = android.provider.MediaStore.Images.Media.getBitmap(context.contentResolver, from)
    val scale = side.toFloat() / minOf(whole.width, whole.height)
    return if (scale < 1) Bitmap.createScaledBitmap(whole, (whole.width * scale).toInt(), (whole.height * scale).toInt(), true) else whole
}

class PlanStore(context: Context, scope: CoroutineScope) :
    JsonStore<Plan>(File(context.filesDir, "plan.json"), Plan(), scope, Json::plan, Json::plan) {

    fun dinner(day: LocalDate, recipe: String?) = change { it.copy(dinners = if (recipe == null) it.dinners - day else it.dinners + (day to recipe)) }

    /** Puts [what] on the shopping list; [recipes] are those it comes from, so they are not put twice. */
    fun buy(what: List<Ingredient>, locale: Locale, recipes: Set<String> = emptySet()) =
        change { it.copy(shopping = Planning.shop(it.shopping, what, locale) { UUID.randomUUID().toString() }, listed = it.listed + recipes) }

    fun check(id: String, done: Boolean) = change { it.copy(shopping = it.shopping.map { s -> if (s.id == id) s.copy(done = done) else s }) }
    fun remove(id: String) = change { it.copy(shopping = it.shopping.filterNot { s -> s.id == id }) }
    fun clearDone() = change { it.copy(shopping = it.shopping.filterNot { s -> s.done }) }

    /** Days that have passed leave the plan without a word, and a recipe no longer in it may be bought for again. */
    fun tidy(today: LocalDate) {
        val kept = state.value.dinners.filterKeys { it >= today }
        if (kept.size != state.value.dinners.size || !kept.values.containsAll(state.value.listed)) change { it.copy(dinners = kept, listed = it.listed intersect kept.values.toSet()) }
    }
}

class RecipeStore(context: Context, scope: CoroutineScope) :
    JsonStore<List<Recipe>>(File(context.filesDir, "recipes.json"), emptyList(), scope, Json::recipes, Json::recipes) {

    fun put(recipe: Recipe) = change { list -> if (list.any { it.id == recipe.id }) list.map { if (it.id == recipe.id) recipe else it } else list + recipe }
    fun remove(id: String) = change { list -> list.filterNot { it.id == id } }

    /** It was cooked on [day] and [left] portions of it wait for another one. */
    fun cooked(id: String, day: LocalDate, left: Int) = change { list -> list.map { if (it.id == id) it.copy(left = left, toTry = false, made = (it.made + day).distinct().sorted()) else it } }

    /**
     * Teaches the recipes that are here the languages [book] knows them in, and touches nothing else of them. One whose words were
     * changed here is left alone: the translation would no longer be of it. An empty book takes them all.
     */
    fun teach(book: List<Recipe>) = change { list ->
        if (list.isEmpty()) return@change book
        list.map { mine ->
            val known = book.firstOrNull { it.id == mine.id } ?: return@map mine
            val same = (listOfNotNull(known.language) + known.others.keys).map { known.saidIn(it) }.firstOrNull { it.words.copy(note = "") == mine.words.copy(note = "") } ?: return@map mine
            // The note is the person's own: it stays as it is written, in every language.
            mine.copy(language = same.language, others = same.others.mapValues { (_, w) -> w.copy(note = "") })
        }
    }

    /** A portion of what was cooked is eaten. */
    fun eat(id: String) = change { list -> list.map { if (it.id == id) it.copy(left = (it.left - 1).coerceAtLeast(0)) else it } }
}
