package com.cefit.app

import com.cefit.app.data.Look
import com.cefit.app.data.Plan
import com.cefit.app.data.Recipe
import com.cefit.app.data.ShopItem
import com.cefit.app.think.Ingredients
import com.cefit.app.think.Planning
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IngredientsTest {
    private val es = Locale.forLanguageTag("es-ES")
    private fun parts(line: String) = Ingredients.read(line).let { listOf(Ingredients.amount(it, es), it.name, it.note) }
    private fun merged(vararg lines: String) = Ingredients.merge(lines.map(Ingredients::read)).map { Ingredients.line(it, es) }

    @Test fun takesALineApart() {
        mapOf(
            "500 g de carne picada" to listOf("500 g", "carne picada", null), "500g Hackfleisch" to listOf("500 g", "Hackfleisch", null),
            "1½ cucharadas de aceite de oliva" to listOf("1½ cucharadas", "aceite de oliva", null), "1 1/2 cups flour" to listOf("1½ cups", "flour", null),
            "3–4 zanahorias en rodajas" to listOf("3–4", "zanahorias en rodajas", null), "2 botes de garbanzos cocidos, escurridos" to listOf("2 botes", "garbanzos cocidos", "escurridos"),
            "2 (400g) tins chopped tomatoes" to listOf("2 cans", "chopped tomatoes", "400g"), "1 lata (80 g) de atún" to listOf("1 lata", "atún", "80 g"),
            "1 EL Olivenöl" to listOf("1 EL", "Olivenöl", null), "1 Prise Salz" to listOf("1 Prise", "Salz", null), "un puñado de avena" to listOf("1 puñado", "avena", null),
            "eine Zwiebel" to listOf("1", "Zwiebel", null), "1.000 g Kartoffeln" to listOf("1 kg", "Kartoffeln", null), "1,000 g potatoes" to listOf("1 kg", "potatoes", null),
            "0,5 l Milch" to listOf("0,5 l", "Milch", null), "4 huevos (2 por cena)" to listOf("4", "huevos", "2 por cena"), "2 dientes de ajo" to listOf("2 dientes", "ajo", null),
            "300 g de lentejas en crudo (o 3 botes cocidas, escurridas)" to listOf("300 g", "lentejas en crudo", "o 3 botes cocidas, escurridas"),
        ).forEach { (line, expected) -> assertEquals(line, expected, parts(line)) }
    }

    /** A wrong amount is worse than none. */
    @Test fun whatCannotBeTakenApartStaysWhole() {
        listOf("½ pimiento verde y ½ rojo", "sal y pimienta al gusto", "Salz und Pfeffer", "Para la salsa:", "etwas Öl", "un poco de sal", "1 cebolla, 1 pimiento y 2 dientes de ajo", "Zumo de ½ limón", "2 cucharadas")
            .forEach { assertEquals(it, listOf(null, it, null), parts(it)) }
    }

    @Test fun morePortionsAsACookWouldSayIt() {
        fun times(line: String, factor: Double) = Ingredients.line(Ingredients.times(Ingredients.read(line), factor), es)
        assertEquals("1½ huevos", times("3 huevos", 0.5)); assertEquals("335 g de arroz", times("1000 g de arroz", 1 / 3.0)); assertEquals("1,2 kg de pollo", times("400 g de pollo", 3.0))
        assertEquals("1,5 l de caldo", times("500 ml de caldo", 3.0)); assertEquals("2 cucharadas de aceite", times("1 cucharada de aceite", 2.0)); assertEquals("¼ cucharadita de sal", times("1 cucharadita de sal", 0.1))
        assertEquals("250 g de arroz", Ingredients.line(Ingredients.times(Ingredients.times(Ingredients.read("250 g de arroz"), 4 / 3.0), 0.75), es))
    }

    @Test fun aLineSaidAgainMeansTheSame() {
        listOf("500 g de carne picada", "3–4 zanahorias, en rodajas", "2 botes de garbanzos cocidos, escurridos", "1 EL Olivenöl", "sal al gusto", "1½ cucharadas de aceite", "333 g de arroz", "0,3 kg de pan")
            .forEach { assertEquals(it, Ingredients.read(it), Ingredients.read(Ingredients.line(Ingredients.read(it), es))) }
    }

    @Test fun theShoppingListAddsUpWhatIsTheSame() {
        assertEquals(listOf("3 cebollas"), merged("1 cebolla", "2 cebollas"))
        assertEquals(listOf("700 g de pechuga de pollo en dados"), merged("200 g de pechuga de pollo en dados", "500 g de pechuga de pollo"))
        assertEquals(listOf("1,2 kg de patatas"), merged("1 kg de patatas", "200 g de patatas"))
        assertEquals(listOf("sal"), merged("sal", "Sal")); assertEquals(listOf("3 Zwiebeln"), merged("1 Zwiebel", "2 Zwiebeln"))
        listOf(listOf("1 pimiento", "1 cucharadita de pimentón"), listOf("2 tomates", "800 g de tomate triturado"), listOf("3 dientes de ajo", "1 cabeza de ajo")).forEach { assertEquals(2, merged(*it.toTypedArray()).size) }
    }

    @Test fun eachStepShowsWhatItNeeds() {
        fun named(line: String, step: String) = Ingredients.namedIn(Ingredients.read(line), step)
        assertTrue(named("500 g de pechuga de pollo en dados", "Dora el pollo.")); assertTrue(named("1 große Zwiebel, gewürfelt", "Die Zwiebeln anbraten")); assertTrue(named("2 tomatoes", "Add the tomato"))
        assertFalse(named("1 cucharadita de sal", "Haz un salteado con todo")); assertFalse(named("1 pimiento rojo", "Echa el vino rojo")); assertFalse(named("aceite de oliva", "Mezcla de nuevo"))
    }

    @Test fun thePlanSaysWhatToCookAndBuy() {
        val today = LocalDate.of(2027, 1, 4)
        val stew = Recipe("s", "Stew", Look.LENTILS, portions = 4, ingredients = "300 g de lentejas\n1 cebolla\nPara servir:\nsal"); val pie = Recipe("p", "Pie", Look.BREAD, portions = 2, left = 1)
        val plan = Plan(mapOf(today.minusDays(1) to "p", today to "s", today.plusDays(1) to "p", today.plusDays(2) to "s", today.plusDays(9) to "p"))
        assertEquals(listOf("s" to 4), Planning.toCook(plan, listOf(stew, pie), today).map { it.recipe.id to it.portions })
        var n = 0
        val list = Planning.shop(listOf(ShopItem("a", "2 cebollas"), ShopItem("b", "sal", done = true)), Planning.ingredients(stew, 8), es) { "n${n++}" }
        assertEquals(listOf("4 cebollas", "sal", "600 g de lentejas", "sal"), list.map { it.text })
        assertEquals("- [ ] 4 cebollas\n- [x] sal", Planning.text(list.take(2)))
    }
}
