package com.cefit.app

import com.cefit.app.data.Look
import com.cefit.app.data.Tag
import com.cefit.app.think.Plates
import com.cefit.app.web.WebRecipes
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Invented pages with the structure real ones have. */
class WebRecipesTest {
    private fun page(json: String, lang: String = "de-AT") = "<html lang=\"$lang\"><head><script type=\"application/ld+json\">{\"@type\":\"WebSite\"}</script><script type='application/ld+json'>$json</script></head></html>"

    @Test fun readsARecipeInAGraph() {
        val r = WebRecipes.read(page("""{"@graph":[{"@type":"Person"},{"@type":["Recipe","Thing"],"name":"Linsensuppe &amp;amp; Brot","totalTime":"PT1H5M","recipeYield":["4","4 Portionen"],
            "recipeIngredient":["250 g Linsen","&frac12; Zwiebel"],"nutrition":{"calories":"358 kcal","proteinContent":"18,4 g"},
            "recipeInstructions":[{"@type":"HowToSection","itemListElement":[{"@type":"HowToStep","text":"<p>Alles schneiden.</p><p>Kochen.</p>"}]},{"@type":"HowToStep","name":"Servieren"}]}]}"""), "https://example.org/x")!!
        assertEquals("Linsensuppe & Brot", r.name); assertEquals(65, r.minutes); assertEquals(4, r.portions); assertEquals("de", r.language)
        assertEquals(listOf("250 g Linsen", "½ Zwiebel"), r.ingredients); assertEquals(listOf("Alles schneiden.", "Kochen.", "Servieren"), r.steps)
        assertEquals(358, r.kcal); assertEquals(18, r.protein)
    }

    @Test fun toleratesWhatPagesGetWrong() {
        val r = WebRecipes.read(page("[{\"@type\":\"http://schema.org/Recipe\",\"name\":\"Pan\",\"prepTime\":\"PT10M\",\"cookTime\":\"P0DT0H30M\",\"totalTime\":\"PT0M\",\"recipeYield\":\"12 galletas\",\"recipeIngredient\":[\"harina\",],\"recipeInstructions\":\"Mezcla.\nHornea.\",\"nutrition\":{\"calories\":\"1500 kJ\"}}]", "es"), "l")!!
        assertEquals(40, r.minutes); assertNull(r.portions); assertEquals(359, r.kcal); assertEquals("es", r.language); assertTrue(r.steps.joinToString(" ").contains("Hornea"))
        assertNull(WebRecipes.read("<html>nothing</html>", "l")); assertNull(WebRecipes.read(page("{\"@type\":\"Recipe\",\"name\":\"Empty\"}"), "l")); assertNull(WebRecipes.read(page("{broken"), "l"))
    }

    @Test fun findsTheAddressInWhatIsShared() {
        assertEquals("https://example.org/receta?a=1", WebRecipes.link("Mira esta receta: https://example.org/receta?a=1."))
        assertEquals("https://example.org/a_(b)", WebRecipes.link("Rica (https://example.org/a_(b))"))
        assertEquals("https://example.org/x", WebRecipes.link("example.org/x")); assertNull(WebRecipes.link("solo texto")); assertNull(WebRecipes.link("file:///etc/passwd"))
    }

    @Test fun neverInsideTheHome() {
        listOf("127.0.0.1", "192.168.1.1", "10.0.0.2", "169.254.1.1", "0.0.0.0", "::1", "fd00::1", "fe80::1").forEach { assertFalse(it, WebRecipes.outside(InetAddress.getByName(it))) }
        listOf("93.184.216.34", "2606:2800:220:1::1").forEach { assertTrue(it, WebRecipes.outside(InetAddress.getByName(it))) }
    }

    @Test fun guessesHowToDrawADish() {
        mapOf("Lentejas con verduras" to Look.LENTILS, "Linsensuppe" to Look.LENTILS, "Pasta con atún" to Look.PASTA, "Chicken curry" to Look.CHICKEN, "Tortilla de patatas" to Look.EGG, "Apfelkuchen" to Look.SWEET, "Kuchen mit Äpfeln" to Look.SWEET, "Arroz con pollo" to Look.RICE, "Cosa rara" to Look.SALAD)
            .forEach { (name, look) -> assertEquals(name, look, Plates.look(name)) }
        assertEquals(setOf(Tag.PROTEIN, Tag.VEG, Tag.CARB), Plates.tags("Salteado", listOf("200 g de pollo", "1 pimiento", "100 g de arroz", "1 cucharadita de azúcar")))
        assertEquals(setOf(Tag.SWEET), Plates.tags("Tarta de queso", listOf("3 huevos"))); assertEquals(emptySet<Tag>(), Plates.tags("Pancetta"))
    }
}
