package com.cefit.app

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * The rule of Cefit, checked on every text of the app in its three languages: it goes along with the person, it does not
 * examine them. Nothing is missing, nothing is a mark, and what somebody has done is never made smaller.
 */
class WordsTest {
    private val languages = listOf("values", "values-es", "values-de")

    /** Every text of a language by its name; the forms of a plural and the items of a list get a number. */
    private fun texts(folder: String): Map<String, String> {
        val file = listOf("src/main/res", "app/src/main/res").map { File("$it/$folder/strings.xml") }.first { it.exists() }
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val found = linkedMapOf<String, String>()
        for (i in 0 until root.childNodes.length) {
            val e = root.childNodes.item(i) as? Element ?: continue
            val items = e.getElementsByTagName("item")
            if (items.length == 0) found[e.getAttribute("name")] = e.textContent
            for (n in 0 until items.length) (items.item(n) as Element).let { found[e.getAttribute("name") + "#" + it.getAttribute("quantity").ifEmpty { "$n" }] = it.textContent }
        }
        return found
    }

    private val forbidden = mapOf(
        "values" to listOf(
            "you still need", "to go\\b", "\\bleft to\\b", "remaining", "missing", "you should", "you must", "\\bfail", "streak", "behind", "over your", "too much", "too little",
            "\\balmost there", "not enough", "only water", "just water", "doesn.t count", "hard part", "the easy", "try harder", "come on", "burn", "cheat", "guilt", "\\bbad\\b(?! night)",
            "overweight", "obes", "diet", "deficit", "\\bhigh\\b", "\\blow\\b", "on track", "off track",
        ),
        "values-es" to listOf(
            "te falta", "faltan", "te queda(n)? por", "deberías", "tienes que", "debes", "fracas", "racha", "te has pasado", "por debajo", "por encima", "demasiad", "insuficiente",
            "\\bcasi\\b(?! en el mismo peso)", "\\bjusto\\b", "solo es agua", "no cuenta", "lo difícil", "lo fácil", "esfuérzate", "ánimo", "quemar", "quemad", "trampa", "culpa",
            "sobrepeso", "obes", "dieta", "déficit", "\\balto\\b", "\\bbajo\\b", "cumpl(?!eaños)", "conseguir(?! health)", "objetivo", "aún no", "todavía no",
        ),
        "values-de" to listOf(
            "fehl(t|en) (dir )?noch", "dir fehl", "noch \\d", "du sollt", "du musst", "gescheitert", "versag", "serie", "zu viel", "zu wenig", "\\bfast geschafft", "nicht genug",
            "nur wasser", "zählt nicht", "schwere teil", "der leichte", "streng dich", "verbrenn", "schummel", "schuld", "übergewicht", "adipos", "diät", "defizit", "\\bhoch\\b", "\\bniedrig",
        ),
    )

    @Test fun nothingIsMissingAndNothingIsAMark() {
        val bad = languages.flatMap { language ->
            texts(language).flatMap { (name, text) -> forbidden.getValue(language).filter { Regex(it, RegexOption.IGNORE_CASE).containsMatchIn(text) }.map { "$language/$name: «$text» ($it)" } }
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    /** Water explains a rise and nothing else: said when the weight goes down, it would take the merit away. */
    @Test fun waterIsOnlyNamedWhenTheWeightGoesUp() {
        val water = mapOf("values" to "water", "values-es" to "agua", "values-de" to "wasser")
        languages.forEach { language ->
            val named = texts(language).filterValues { it.contains(water.getValue(language), true) }.keys.filterNot { it.startsWith("scale_") || it.startsWith("ideas#") }
            assertEquals(language, listOf("week_up_water"), named)
        }
    }

    @Test fun goalsAreOnlyNamedWhereTheyAreSwitchedOn() {
        val goal = mapOf("values" to "\\bgoals?\\b", "values-es" to "\\bmetas?\\b", "values-de" to "\\bziele?\\b|gewichtsziel")
        val allowed = setOf("goal_yours", "see_goal", "version_calm_body", "body_note")
        languages.forEach { language ->
            val named = texts(language).filterValues { Regex(goal.getValue(language), RegexOption.IGNORE_CASE).containsMatchIn(it) }.keys
            assertTrue("$language: ${named - allowed}", allowed.containsAll(named))
        }
    }

    @Test fun theThreeLanguagesSayTheSameThings() {
        // Spanish has one more plural form.
        fun keys(language: String) = texts(language).keys.filterNot { it.endsWith("#many") }.toSet()
        assertEquals(keys("values"), keys("values-es"))
        assertEquals(keys("values"), keys("values-de"))
    }

    @Test fun theGapsToFillAreTheSame() {
        fun gaps(text: String) = Regex("%\\d\\$[0-9]*[a-z]").findAll(text).map { it.value }.toSortedSet().toList()
        val english = texts("values")
        listOf("values-es", "values-de").forEach { language ->
            texts(language).filterKeys { it in english }.forEach { (name, text) -> assertEquals("$language/$name", gaps(english.getValue(name)), gaps(text)) }
        }
    }

    @Test fun germanSpeaksToAFriend() {
        val formal = texts("values-de").filterValues { Regex("\\b(Sie|Ihr|Ihre|Ihnen|Ihren)\\b").containsMatchIn(it) }
        assertTrue(formal.toString(), formal.isEmpty())
    }
}
