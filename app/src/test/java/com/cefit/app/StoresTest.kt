package com.cefit.app

import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.ce.kit.backup.NotABackupException
import com.cefit.app.data.Backup
import com.cefit.app.data.BodyStore
import com.cefit.app.data.Brought
import com.cefit.app.data.DayPulse
import com.cefit.app.data.Effort
import com.cefit.app.data.Exercise
import com.cefit.app.data.From
import com.cefit.app.data.Kind
import com.cefit.app.data.Look
import com.cefit.app.data.Meal
import com.cefit.app.data.Plan
import com.cefit.app.data.Recipe
import com.cefit.app.data.SetDone
import com.cefit.app.data.ShopItem
import com.cefit.app.data.Sleep
import com.cefit.app.data.Tag
import com.cefit.app.data.Version
import com.cefit.app.data.Waist
import com.cefit.app.data.WeighIn
import com.cefit.app.data.Words
import com.cefit.app.data.Workout
import com.cefit.app.data.saidWith
import com.cefit.app.think.Muscle
import com.cefit.app.think.Part
import com.cefit.app.think.ScaleFit
import com.cefit.app.think.Works
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StoresTest {
    private val app: CefitApp = ApplicationProvider.getApplicationContext()
    private val day = LocalDate.of(2027, 1, 10)

    @Before fun ready() = runBlocking { app.awaitReady() }

    private fun fill() {
        app.body.change {
            it.copy(
                weights = listOf(WeighIn(1000, 80.5, 25.5, "scale"), WeighIn(2000, 80.0, null, From.HAND)),
                sleeps = listOf(Sleep(1, 2, 3, 4, 5, 6, 7, "watch")),
                workouts = listOf(Workout(1, 2, Kind.GYM, "Legs", listOf(Exercise("Squat", listOf(SetDone(50.0, 10, warmUp = true), SetDone(seconds = 45), SetDone(meters = 2500.0)))), From.HEVY, "abc-1"), Workout(5, 6, Kind.WALK, null, emptyList(), "watch")),
                steps = mapOf("watch" to mapOf(day to 5000)), pulse = mapOf(day to DayPulse(50, 70, 120)), nightPulse = mapOf(day to 54),
                waists = listOf(Waist(day, 90.5)), fit = ScaleFit(mapOf(Part.WATER to listOf(1.0, 2.0, 3.0))),
                efforts = mapOf(1L to Effort(listOf(90, 0, 120), 131, 250), 5L to Effort()), muscles = mapOf("Squat" to Works(Muscle.LEGS, setOf(Muscle.GLUTES)), "Treadmill" to Works(null)),
            )
        }
        app.meals.photo("a.jpg").writeText("picture")
        app.meals.change { listOf(Meal("1", 10, "Soup “of the day”", Look.SOUP, "a.jpg", setOf(Tag.VEG, Tag.FULL), 300, null, "r"), Meal("2", 20, "Bread", Look.BREAD)) }
        app.recipes.change { listOf(Recipe("r", "Soup", Look.SOUP, 30, 4, "water\nsalt", "Boil", setOf(Tag.VEG), 300, 12, quick = true, left = 2, toTry = true, link = "https://example.org/soup", made = listOf(day), note = "Better the next day")) }
        app.plan.change { Plan(mapOf(day to "r"), listOf(ShopItem("s", "2 leeks", true)), setOf("r")) }
        app.settings.setVersion(Version.NUMBERS); app.settings.setGoal(true, 72.5f); app.settings.setDayKcal(2000)
        app.settings.setName(" Alex "); app.settings.setBorn(LocalDate.of(1990, 5, 2)); app.settings.setPortrait("AAAA")
    }

    @Test fun aBackupBringsEverythingBack() = runBlocking {
        fill()
        val body = app.body.state.value; val meals = app.meals.state.value; val recipes = app.recipes.state.value; val plan = app.plan.state.value; val settings = app.settings.state.value
        val file = Uri.fromFile(File(app.cacheDir, "copy.zip"))
        val all = Backup.Section.entries.toSet()
        app.backup.export(file, all)
        assertEquals(all, app.backup.inspect(file))
        app.body.change { com.cefit.app.data.BodyData() }; app.meals.change { emptyList() }; app.recipes.change { emptyList() }; app.plan.change { Plan() }
        app.meals.photo("a.jpg").delete(); app.settings.setVersion(Version.CALM); app.settings.setGoal(false)
        app.settings.setName(""); app.settings.setBorn(null); app.settings.setPortrait(null)
        assertNull(app.settings.state.value.name)
        val result = app.backup.import(file, all)
        assertEquals(Backup.Result(true, 2, 1, true, true), result)
        assertEquals(body, app.body.state.value); assertEquals(meals, app.meals.state.value); assertEquals(recipes, app.recipes.state.value); assertEquals(plan, app.plan.state.value); assertEquals(settings, app.settings.state.value)
        assertEquals("picture", app.meals.photo("a.jpg").readText())
    }

    /** Health Connect emptied, or a watch that no longer has that day: what was already known of a session stays. */
    @Test fun aSessionIsNotForgotten() {
        fill()
        app.body.efforts(mapOf(1L to Effort(), 5L to Effort(listOf(100), 100)))
        assertEquals(mapOf(1L to Effort(listOf(90, 0, 120), 131, 250), 5L to Effort(listOf(100), 100)), app.body.state.value.efforts)
        app.body.efforts(mapOf(1L to Effort(listOf(95, 100, 121), 140)))
        assertEquals(Effort(listOf(95, 100, 121), 140, 250), app.body.state.value.efforts[1L])
    }

    /** A recipe book made elsewhere: it comes in and touches nothing else. */
    @Test fun aFileWithOnlyRecipes() = runBlocking {
        fill()
        val file = File(app.cacheDir, "book.zip")
        ZipOutputStream(file.outputStream()).use { zip ->
            fun put(name: String, text: String) { zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry() }
            put("manifest.json", """{"app":"Cefit","container":1}""")
            put("recipes.json", """{"app":"Cefit","data":{"recipes":[{"id":"x","name":"Stew","look":"SOMETHING_NEW","tags":"VEG OTHER"}]}}""")
        }
        assertEquals(setOf(Backup.Section.RECIPES), app.backup.inspect(Uri.fromFile(file)))
        app.backup.import(Uri.fromFile(file), Backup.Section.entries.toSet())
        val recipe = app.recipes.state.value.single()
        assertEquals("Stew", recipe.name); assertEquals(setOf(Tag.VEG), recipe.tags); assertEquals(2, recipe.portions)
        assertEquals(2, app.meals.state.value.size)
    }

    private val soup = Recipe("r", "Soup", Look.SOUP, ingredients = "water\nsalt", steps = "Boil", language = "en", others = mapOf("es" to Words("Sopa", "agua\nsal", "Hervir")))

    @Test fun aRecipeIsSaidInAnotherLanguageAndBack() {
        val said = soup.saidIn("es")
        assertEquals(Words("Sopa", "agua\nsal", "Hervir"), said.words)
        assertEquals(soup, said.saidIn("en")); assertEquals(soup, soup.saidIn("de"))
        // What is changed in one language is not left old in the other.
        val changed = said.copy(ingredients = "agua").changedFrom(said).saidIn("en")
        assertEquals("Soup", changed.name); assertEquals("agua", changed.ingredients); assertEquals("Boil", changed.steps)
        val meal = Meal("1", 10, "Soup", Look.SOUP, recipe = "r")
        assertEquals("Sopa", meal.saidWith(mapOf("r" to said)).name)
        assertEquals("My soup", meal.copy(name = "My soup").saidWith(mapOf("r" to said)).name)
    }

    /** The languages of a book reach the recipes that are here; what the person wrote or cooked is not touched. */
    @Test fun aBookTeachesLanguages() = runBlocking {
        fill()
        val before = app.recipes.state.value.single()
        app.recipes.change { it + before.copy(id = "mine", name = "Changed") }
        val file = File(app.cacheDir, "words.zip")
        ZipOutputStream(file.outputStream()).use { zip ->
            fun put(name: String, text: String) { zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry() }
            put("manifest.json", """{"app":"Cefit","container":1}""")
            val book = com.cefit.app.data.Json.recipes(listOf(soup, soup.copy(id = "mine"), soup.copy(id = "deleted"))).put(Backup.TEACHES, true)
            put("recipes.json", org.json.JSONObject().put("app", "Cefit").put("data", book).toString())
        }
        repeat(2) { app.backup.import(Uri.fromFile(file), setOf(Backup.Section.RECIPES)) }
        val (one, other) = app.recipes.state.value
        assertEquals(before.copy(language = "en", others = soup.others), one)
        assertEquals(before.note, one.saidIn("es").note)
        assertEquals(before.copy(id = "mine", name = "Changed"), other)
    }

    @Test fun whatIsNotABackupChangesNothing() {
        fill()
        val other = File(app.cacheDir, "other.zip").apply { writeText("hello") }
        assertThrows(NotABackupException::class.java) { runBlocking { app.backup.inspect(Uri.fromFile(other)) } }
        // Half damaged: the meals cannot be understood, so the recipes stay as they were too.
        val broken = File(app.cacheDir, "broken.zip")
        ZipOutputStream(broken.outputStream()).use { zip ->
            fun put(name: String, text: String) { zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry() }
            put("manifest.json", """{"app":"Cefit","container":1}""")
            put("recipes.json", """{"app":"Cefit","data":{"recipes":[]}}""")
            put("meals.json", """{"app":"Cefit","data":{"meals":[{"name":"no id"}]}}""")
        }
        assertThrows(Exception::class.java) { runBlocking { app.backup.import(Uri.fromFile(broken), Backup.Section.entries.toSet()) } }
        assertEquals(1, app.recipes.state.value.size); assertEquals(2, app.meals.state.value.size)
    }

    @Test fun theSignatureFollowsWhatIsWrittenAndNotTheSteps() = runBlocking {
        fill()
        val before = app.backup.signature()
        app.body.change { it.copy(steps = mapOf("watch" to mapOf(day to 6000))) }
        assertEquals(before, app.backup.signature())
        app.meals.add(Meal("3", 30, "Fruit", Look.FRUIT))
        assertFalse(before == app.backup.signature())
    }

    @Test fun whatIsWrittenIsThereTheNextTime() = runBlocking {
        fill(); app.body.flush()
        val again = BodyStore(app, CoroutineScope(Dispatchers.IO + Job())).also { it.load() }
        assertEquals(app.body.state.value, again.state.value)
    }

    /** Somebody's only copy: a file that cannot be read is set aside, never written over. */
    @Test fun aDamagedFileIsSetAside() = runBlocking {
        val file = File(app.filesDir, "body.json").apply { writeText("{\"weights\":[{\"at\":1,") }
        val store = BodyStore(app, CoroutineScope(Dispatchers.IO + Job())).also { it.load() }
        assertTrue(store.state.value.isEmpty)
        val aside = app.filesDir.listFiles()!!.single { it.name.startsWith("body.json.unreadable") }
        assertEquals("{\"weights\":[{\"at\":1,", aside.readText())
        assertFalse(file.exists())
    }

    @Test fun bringingAFileTwiceRepeatsNothing() {
        app.body.change { com.cefit.app.data.BodyData() }
        val header = "Fecha,Hora,Peso(kg),IMC,Porcentaje de grasa corporal(%)\n"
        val first = app.body.bring(header + "2026.05.01,07:00:10,80.00,26.1,25.0\n2026.05.02,07:01:00,79.90,26.1,24.9\n") as Brought.Weights
        assertEquals(2, first.count); assertFalse(first.learned); assertEquals(175, first.heightCm)
        app.body.bring(header + "2026.05.01,07:00:10,80.00,26.1,25.0\n2026.05.03,07:01:00,79.80,26.1,24.9\n")
        assertEquals(listOf(80.0, 79.9, 79.8), app.body.state.value.weights.map { it.kg })
        assertEquals(Brought.Unknown, app.body.bring("hello,there\n1,2\n"))
        assertEquals(Brought.Unknown, app.body.bring(""))
    }

    /** What is corrected or deleted in Hevy changes here too, and nothing else does. */
    @Test fun changesInHevyFindTheirWorkout() {
        fun w(start: Long, title: String, source: String, id: String?) = Workout(start, start + 1, Kind.GYM, title, emptyList(), source, id)
        app.body.change { com.cefit.app.data.BodyData(workouts = listOf(w(1, "Watch", "watch", null), w(2, "Old", From.HEVY, "a"), w(3, "Wrong", From.HEVY, "b"), w(4, "File", From.HEVY_FILE, null))) }
        app.body.hevy(listOf(w(5, "Right", From.HEVY, "b"), w(6, "New", From.HEVY, "c")), listOf("a"))
        assertEquals(listOf("Watch", "File", "Right", "New"), app.body.state.value.workouts.map { it.title })
        app.body.hevy(listOf(w(7, "All again", From.HEVY, "d")))
        assertEquals(listOf("Watch", "File", "All again"), app.body.state.value.workouts.map { it.title })
    }

    @Test fun daysThatPassLeaveThePlanWithoutAWord() {
        app.plan.change { Plan(mapOf(day.minusDays(1) to "a", day to "b"), listOf(ShopItem("s", "Bread")), setOf("a", "b")) }
        app.plan.tidy(day)
        assertEquals(Plan(mapOf(day to "b"), listOf(ShopItem("s", "Bread")), setOf("b")), app.plan.state.value)
    }

    @Test fun cookingARecipeRemembersTheDay() {
        fill()
        app.recipes.cooked("r", day.plusDays(3), 3)
        val r = app.recipes.state.value.single()
        assertEquals(listOf(day, day.plusDays(3)), r.made); assertEquals(3, r.left); assertFalse(r.toTry)
    }

    @Test fun removingAMealTakesItsPhotoUnlessAnotherUsesIt() {
        fill()
        app.meals.add(Meal("3", 30, "Soup again", Look.SOUP, "a.jpg"))
        app.meals.remove("1"); assertTrue(app.meals.photo("a.jpg").exists())
        app.meals.remove("3"); assertFalse(app.meals.photo("a.jpg").exists())
        app.recipes.eat("r"); assertEquals(1, app.recipes.state.value.single().left)
        repeat(3) { app.recipes.eat("r") }; assertEquals(0, app.recipes.state.value.single().left)
    }

    @Test fun photosNobodyUsesGoAwayTheNextDay() {
        fill()
        app.meals.photo("left.jpg").writeText("x"); app.meals.photo("new.jpg").writeText("x")
        listOf("left.jpg", "a.jpg").forEach { app.meals.photo(it).setLastModified(1_000) }
        app.meals.tidy()
        assertEquals(setOf("a.jpg", "new.jpg"), app.meals.photos.list()!!.toSet())
    }

    @Test fun onlyWhatIsWrittenHereCanBeTakenOut() {
        fill()
        app.body.forget(1000L); app.body.forget(2000L)
        assertEquals(listOf("scale"), app.body.state.value.weights.map { it.source })
        app.body.measure(Waist(day, 89.0)); assertEquals(listOf(89.0), app.body.state.value.waists.map { it.cm })
        assertNull(app.settings.state.value.heightCm)
    }

    @Test fun thePhotosOfADamagedFileStay() {
        // First: the app tidies by itself just after it starts.
        val aside = File(app.filesDir, "meals.json.unreadable-1").apply { writeText("{") }
        val photo = File(app.meals.photos, "old.jpg").apply { writeText("x"); setLastModified(1) }
        app.meals.tidy(); assertTrue(photo.exists())
        aside.delete(); app.meals.tidy(); assertFalse(photo.exists())
    }
}
