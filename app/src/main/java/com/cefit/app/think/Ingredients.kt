package com.cefit.app.think

import com.cefit.app.files.Csv
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs

/** The language a line of a recipe is written in: its measures are said in it, whatever the language of the app. */
enum class Tongue { ES, EN, DE }

/**
 * How something is measured. Those of one [base] add up through [size] (1 kg and 200 g are 1200 g); the others only with
 * themselves (two cans and one can are three cans).
 */
enum class Measure(val base: Measure?, val size: Double) {
    GRAM(null, 1.0), KILO(GRAM, 1000.0), MILLILITRE(null, 1.0), CENTILITRE(MILLILITRE, 10.0), DECILITRE(MILLILITRE, 100.0), LITRE(MILLILITRE, 1000.0),
    TABLESPOON(null, 1.0), TEASPOON(null, 1.0), CUP(null, 1.0), PINCH(null, 1.0), HANDFUL(null, 1.0), CAN(null, 1.0), JAR(null, 1.0), PACK(null, 1.0),
    BAG(null, 1.0), CLOVE(null, 1.0), SLICE(null, 1.0), SPRIG(null, 1.0), LEAF(null, 1.0), BUNCH(null, 1.0), CUBE(null, 1.0), PIECE(null, 1.0),
}

/** "250–300 g" has [low] 250 and [high] 300; "2 huevos" has no [measure]. */
data class Amount(val low: Double, val high: Double? = null, val measure: Measure? = null, val tongue: Tongue = Tongue.ES)

/**
 * A line of a recipe taken apart. "2 botes de garbanzos cocidos, escurridos" is 2 cans of "garbanzos cocidos" with the note
 * "escurridos"; "sal al gusto" has no amount. A line that cannot be taken apart is all [name], never lost nor cut.
 */
data class Ingredient(val amount: Amount?, val name: String, val note: String? = null)

object Ingredients {
    /** How each language says a measure: one, several and the short forms people write. */
    private class Said(val measure: Measure, val tongue: Tongue, val one: String, val many: String, vararg val also: String)

    private val metric = listOf(
        Said(Measure.GRAM, Tongue.EN, "g", "g", "gr", "gramos", "gramo", "grams", "gram", "gramm"), Said(Measure.KILO, Tongue.EN, "kg", "kg", "kilo", "kilos"),
        Said(Measure.MILLILITRE, Tongue.EN, "ml", "ml", "mililitros"), Said(Measure.CENTILITRE, Tongue.EN, "cl", "cl"), Said(Measure.DECILITRE, Tongue.EN, "dl", "dl"),
        Said(Measure.LITRE, Tongue.EN, "l", "l", "litro", "litros", "liter", "litre", "litres", "liters"),
    )
    private val spoken = with(Tongue.ES) {
        listOf(
            Said(Measure.TABLESPOON, this, "cucharada", "cucharadas", "cda", "cdas"), Said(Measure.TEASPOON, this, "cucharadita", "cucharaditas", "cdta", "cdtas", "cdita"),
            Said(Measure.CUP, this, "taza", "tazas"), Said(Measure.PINCH, this, "pizca", "pizcas"), Said(Measure.HANDFUL, this, "puñado", "puñados"), Said(Measure.CAN, this, "lata", "latas"),
            Said(Measure.JAR, this, "bote", "botes", "tarro", "tarros"), Said(Measure.PACK, this, "paquete", "paquetes"), Said(Measure.BAG, this, "bolsa", "bolsas"), Said(Measure.CLOVE, this, "diente", "dientes"),
            Said(Measure.SLICE, this, "rebanada", "rebanadas", "loncha", "lonchas"), Said(Measure.SPRIG, this, "ramita", "ramitas"), Said(Measure.LEAF, this, "hoja", "hojas"),
            Said(Measure.BUNCH, this, "manojo", "manojos"), Said(Measure.CUBE, this, "pastilla", "pastillas"), Said(Measure.PIECE, this, "trozo", "trozos"),
        )
    } + with(Tongue.EN) {
        listOf(
            Said(Measure.TABLESPOON, this, "tbsp", "tbsp", "tablespoon", "tablespoons"), Said(Measure.TEASPOON, this, "tsp", "tsp", "teaspoon", "teaspoons"), Said(Measure.CUP, this, "cup", "cups"),
            Said(Measure.PINCH, this, "pinch", "pinches"), Said(Measure.HANDFUL, this, "handful", "handfuls"), Said(Measure.CAN, this, "can", "cans", "tin", "tins"), Said(Measure.JAR, this, "jar", "jars"),
            Said(Measure.PACK, this, "pack", "packs", "packet", "packets"), Said(Measure.BAG, this, "bag", "bags"), Said(Measure.CLOVE, this, "clove", "cloves"), Said(Measure.SLICE, this, "slice", "slices"),
            Said(Measure.SPRIG, this, "sprig", "sprigs"), Said(Measure.BUNCH, this, "bunch", "bunches"), Said(Measure.PIECE, this, "piece", "pieces"),
        )
    } + with(Tongue.DE) {
        listOf(
            Said(Measure.TABLESPOON, this, "EL", "EL", "esslöffel"), Said(Measure.TEASPOON, this, "TL", "TL", "teelöffel"), Said(Measure.CUP, this, "Tasse", "Tassen"), Said(Measure.PINCH, this, "Prise", "Prisen", "prise(n)"),
            Said(Measure.HANDFUL, this, "Handvoll", "Handvoll"), Said(Measure.CAN, this, "Dose", "Dosen", "dose(n)"), Said(Measure.JAR, this, "Glas", "Gläser"), Said(Measure.PACK, this, "Packung", "Packungen", "pck", "pkt", "pk", "pkg", "päckchen"),
            Said(Measure.BAG, this, "Beutel", "Beutel"), Said(Measure.CLOVE, this, "Zehe", "Zehen", "zehe(n)", "knoblauchzehe(n)"), Said(Measure.SLICE, this, "Scheibe", "Scheiben", "scheibe(n)"),
            Said(Measure.SPRIG, this, "Zweig", "Zweige", "zweig(e)"), Said(Measure.LEAF, this, "Blatt", "Blätter"), Said(Measure.BUNCH, this, "Bund", "Bund"), Said(Measure.CUBE, this, "Würfel", "Würfel"), Said(Measure.PIECE, this, "Stück", "Stück", "stk"),
        )
    }
    private val byWord: Map<String, Said> = (metric + spoken).flatMap { s -> (listOf(s.one, s.many) + s.also).map { it.lowercase() to s } }.toMap()

    private const val NUMBER = "(?:\\d+\\s+\\d/\\d|\\d+/\\d+|\\d+(?:[.,]\\d+)?\\s?[½¼¾⅓⅔]?|[½¼¾⅓⅔])"
    private val start = Regex("^(?:($NUMBER)(?:\\s*(?:[–—-]|\\ba\\b|\\bto\\b|\\bbis\\b)\\s*($NUMBER))?|(una?|an?|one|eine?[nr]?)(?=\\s))\\s*", RegexOption.IGNORE_CASE)
    private val signs = mapOf('½' to 0.5, '¼' to 0.25, '¾' to 0.75, '⅓' to 1 / 3.0, '⅔' to 2 / 3.0)
    /** A second amount further on ("½ red and ½ green"): two things in a line, which is better left as it is. */
    private val second = Regex("(?:,|\\+|\\by\\b|\\band\\b|\\bund\\b|\\bo\\b|\\bor\\b|\\boder\\b)\\s*(?:unos |unas |ca\\. )?[\\d½¼¾⅓⅔]", RegexOption.IGNORE_CASE)
    private val vague = Regex("^(?:poco|pocos|poca|chorrito|chorro|little|few|bit|paar|wenig|bisschen|schuss)\\b", RegexOption.IGNORE_CASE)

    private fun value(text: String): Double? {
        val t = text.trim()
        Regex("^(?:(\\d+)\\s+)?(\\d+)/(\\d+)$").find(t)?.let { m -> val under = m.groupValues[3].toDouble(); return if (under == 0.0) null else (m.groupValues[1].toDoubleOrNull() ?: 0.0) + m.groupValues[2].toDouble() / under }
        val part = signs[t.last()] ?: 0.0
        val digits = if (part > 0) t.dropLast(1).trim() else t
        // "1.000 g" and "1,000 g" are a thousand: nobody weighs to the milligram.
        val whole = if (digits.isEmpty()) 0.0 else (if (Regex("^[1-9]\\d{0,2}[.,]\\d{3}$").matches(digits)) digits.replace(Regex("[.,]"), "") else digits.replace(',', '.')).toDoubleOrNull() ?: return null
        return whole + part
    }

    fun read(line: String): Ingredient {
        val text = line.trim().trimStart('-', '•', '*', '·').trim().replace(Regex("\\s+"), " ")
        val whole = Ingredient(null, text)
        if (text.endsWith(":")) return whole
        val match = start.find(text) ?: return split(null, text)
        val low = if (match.groupValues[1].isEmpty()) 1.0 else value(match.groupValues[1]) ?: return whole
        val high = match.groupValues[2].takeIf { it.isNotEmpty() }?.let { value(it) ?: return whole }
        var rest = text.substring(match.range.last + 1)
        if (rest.isEmpty() || rest.startsWith("%") || vague.containsMatchIn(rest) || low <= 0 || (high != null && high <= low)) return whole
        // "2 (400g) tins": the size of the tin goes after its name.
        val size = Regex("^\\(([^)]*)\\)\\s*").find(rest)
        if (size != null) rest = rest.substring(size.range.last + 1)
        if (second.containsMatchIn(rest.replace(Regex("\\([^)]*\\)"), ""))) return whole
        val word = Regex("^([\\p{L}]+(?:\\((?:n|e|en)\\))?)\\.?(?=\\s|$)").find(rest)
        val said = word?.let { byWord[it.groupValues[1].lowercase()] }
        var tongue = said?.tongue ?: Tongue.ES
        if (said != null) {
            rest = rest.substring(word.range.last + 1).trim()
            // "1 lata (80 g) de atún"
            val inside = Regex("^\\(([^)]*)\\)\\s*").find(rest)
            if (inside != null) return split(Amount(low, high, said.measure, tongue), rest.substring(inside.range.last + 1).removeJoin(), inside.groupValues[1]).let { if (it.name.isEmpty()) whole else it }
            if (Regex("^del? ").containsMatchIn(rest)) tongue = Tongue.ES
            rest = rest.removeJoin()
        }
        if (rest.isEmpty()) return whole
        return split(Amount(low, high, said?.measure, tongue), rest, size?.groupValues?.get(1))
    }

    private fun String.removeJoin() = replace(Regex("^(?:de la |de los |de las |del |de |of )", RegexOption.IGNORE_CASE), "")

    /** The name apart from what is said of it, after a comma or in brackets. */
    private fun split(amount: Amount?, text: String, more: String? = null): Ingredient {
        val notes = mutableListOf<String>()
        more?.let { notes += it }
        var name = text
        if (amount != null) {
            Regex("\\(([^)]*)\\)").findAll(text).forEach { notes += it.groupValues[1].trim() }
            name = text.replace(Regex("\\s*\\([^)]*\\)"), "").trim()
            // A decimal comma is not a pause.
            Regex(",\\s+").find(name)?.let { notes += name.substring(it.range.last + 1).trim(); name = name.substring(0, it.range.first) }
        }
        return Ingredient(amount, name.trim().trimEnd(','), notes.filter { it.isNotEmpty() }.joinToString(", ").ifEmpty { null })
    }

    /** The same for more or fewer portions. What has no amount stays. */
    fun times(ingredient: Ingredient, factor: Double): Ingredient =
        if (factor == 1.0) ingredient else ingredient.copy(amount = ingredient.amount?.let { it.copy(low = it.low * factor, high = it.high?.times(factor)) })

    /** Only the amount, as a cook would say it: "500 g", "1½ cucharadas", "2–3 dientes"; null when there is none. */
    fun amount(ingredient: Ingredient, locale: Locale): String? {
        var a = ingredient.amount ?: return null
        val base = a.measure?.let { it.base ?: it }
        if (base == Measure.GRAM || base == Measure.MILLILITRE) {
            val size = a.measure!!.size
            val big = if (base == Measure.GRAM) Measure.KILO else Measure.LITRE
            // Only what grew out of its measure changes it: 1200 g is said 1,2 kg, and 0,3 kg is 300 g.
            if (a.measure == base && a.low >= 1000) a = a.copy(low = a.low / 1000, high = a.high?.div(1000), measure = big)
            else if (a.measure == big && a.low < 0.1) a = a.copy(low = a.low * size, high = a.high?.times(size), measure = base)
        }
        val exact = a.measure?.let { it.base ?: it }.let { it == Measure.GRAM || it == Measure.MILLILITRE }
        fun number(v: Double) = if (exact) weighed(v, locale) else counted(v, locale)
        val low = number(a.low); val high = a.high?.let(::number)?.takeIf { it != low }
        val said = a.measure?.let { m -> metric.firstOrNull { it.measure == m } ?: spoken.firstOrNull { it.measure == m && it.tongue == a.tongue } ?: spoken.first { it.measure == m } }
        val many = high != null || a.low > 1.01
        return (if (high != null) "$low–$high" else low) + (said?.let { " " + if (many) it.many else it.one } ?: "")
    }

    private fun weighed(v: Double, locale: Locale): String {
        // What was written is left as it was; what comes out of a division is rounded as on a kitchen scale.
        val near = if (abs(v - Math.rint(v * 100) / 100) < 1e-6) v else if (v >= 50) Math.rint(v / 5) * 5 else if (v >= 5) Math.rint(v) else Math.rint(v * 10) / 10
        return NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2; isGroupingUsed = false }.format(near)
    }

    private fun counted(v: Double, locale: Locale): String {
        if (v > 10) return NumberFormat.getIntegerInstance(locale).format(Math.rint(v))
        val whole = v.toInt()
        val (sign, part) = (listOf("" to 0.0, "" to 1.0) + signs.map { it.key.toString() to it.value }).minBy { abs(it.second - (v - whole)) }
        val total = whole + if (part == 1.0) 1 else 0
        return if (total == 0) sign.ifEmpty { "¼" } else "$total$sign"
    }

    /** The whole line again: "1,2 kg de pechuga de pollo, en dados". */
    fun line(ingredient: Ingredient, locale: Locale): String {
        val amount = amount(ingredient, locale)
        val join = if (ingredient.amount?.measure != null && ingredient.amount.tongue == Tongue.ES) " de " else " "
        return (if (amount == null) "" else amount + join) + ingredient.name + (ingredient.note?.let { ", $it" } ?: "")
    }

    private val small = setOf(
        "de", "del", "la", "el", "los", "las", "con", "sin", "al", "en", "para", "por", "un", "una", "y", "o", "of", "the", "and", "or", "with", "for", "to", "und", "oder", "mit", "von", "der", "die", "das", "zum", "aus",
        "gusto", "taste", "poco", "etwas", "grande", "mediana", "mediano", "pequeña", "pequeño", "verde", "rojo", "roja", "blanco", "blanca", "large", "small", "medium", "red", "green", "white", "fresh", "chopped", "groß", "große", "klein", "kleine",
        "rote", "roter", "grüne", "frisch", "frische", "fresco", "fresca", "dados", "trozos", "rodajas", "tiras", "láminas", "finas", "crudo", "cocido", "cocida", "cocidos", "cocidas", "picado", "picada", "piel", "bote", "lata", "magra", "magro", "dulce",
    ).map(::stem).toSet()

    private fun plain(text: String) = Csv.plain(text)
    private fun stem(word: String): String {
        val w = plain(word)
        return when {
            w.length <= 3 -> w
            w.endsWith("ces") -> w.dropLast(3) + "z"
            w.endsWith("oes") || Regex(".*[rlnd]es$").matches(w) -> w.dropLast(2)
            w.endsWith("s") && !w.endsWith("ss") -> w.dropLast(1)
            Regex(".*(?:en|eln|ern)$").matches(w) && w.length > 4 -> w.dropLast(1)
            else -> w
        }
    }
    private fun words(text: String) = Regex("\\p{L}+").findAll(text).map { it.value }.toList()

    /** What tells one thing from another in the shop: how it is cut or how big it is does not. */
    private fun key(name: String): List<String> {
        val bare = name.replace(Regex("\\s+(?:en (?:dados|trozos|rodajas|tiras|láminas|gajos|cubos|crudo|juliana)|al gusto|to taste|nach geschmack)\\b.*", RegexOption.IGNORE_CASE), "")
        return words(bare).map(::stem).filterNot { it in setOf("de", "del", "la", "of", "von") }
    }

    /** What is the same thing once, with its amounts added up; the rest as it is, in the order it came. */
    fun merge(all: List<Ingredient>): List<Ingredient> {
        val result = mutableListOf<Ingredient>()
        for (one in all) {
            val at = result.indexOfFirst { key(it.name) == key(one.name) && together(it.amount, one.amount) }
            if (at < 0) result += one else result[at] = add(result[at], one)
        }
        return result
    }

    private fun together(a: Amount?, b: Amount?) = a == null || b == null || a.measure == b.measure || (a.measure != null && b.measure != null && (a.measure.base ?: a.measure) == (b.measure.base ?: b.measure))

    private fun add(a: Ingredient, b: Ingredient): Ingredient {
        val x = a.amount ?: return if (b.amount == null) a else b; val y = b.amount ?: return a
        val size = x.measure?.size ?: 1.0; val other = (y.measure?.size ?: 1.0) / size
        val low = x.low + y.low * other
        val high = if (x.high == null && y.high == null) null else (x.high ?: x.low) + (y.high ?: y.low) * other
        // "1 cebolla" and "2 cebollas" are 3 cebollas: the name of the greater one.
        return a.copy(amount = x.copy(low = low, high = high), name = if (y.low > x.low && x.measure == null) b.name else a.name)
    }

    /** Whether the text of a step names this ingredient ("Dora el pollo" names "pechuga de pollo en dados"). */
    fun namedIn(ingredient: Ingredient, step: String): Boolean {
        val said = words(step).map(::stem).toSet()
        return words(ingredient.name).map(::stem).any { it.length >= 3 && it !in small && it in said }
    }
}
