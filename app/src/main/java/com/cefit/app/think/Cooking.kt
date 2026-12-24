package com.cefit.app.think

/**
 * One step of a recipe, as it is cooked. [why] is the reason or the trick behind it; [seconds] the time it names, from the
 * least to the most ("35–40 minutos").
 */
data class Step(val text: String, val why: String? = null, val seconds: IntRange? = null)

object Cooking {
    private val number = Regex("^(?:(?:paso|step|schritt)\\s*\\d+\\s*[:.)\\-]?|\\d{1,2}\\s*[.)](?!\\d))\\s*", RegexOption.IGNORE_CASE)

    /**
     * The steps of a recipe: one per line. A line that starts with ">" is the reason of the step above it. Numbers a page
     * put before each step ("1.", "2)", "Paso 3:") are left out, empty lines too.
     */
    fun steps(text: String): List<Step> {
        val found = mutableListOf<Step>()
        for (line in text.lines().map { it.trim() }) {
            if (line.startsWith(">")) {
                val why = line.drop(1).trim()
                val last = found.lastOrNull()
                if (last != null && why.isNotEmpty()) found[found.lastIndex] = last.copy(why = listOfNotNull(last.why, why).joinToString(" "))
                continue
            }
            val step = line.replace(number, "").trim()
            if (step.isNotEmpty()) found += Step(step, seconds = time(step))
        }
        return found
    }

    private const val AMOUNT = "(?:\\d+(?:[.,]\\d+)?(?:\\s*[½¼¾]|\\s+1/2)?|[½¼¾])"
    private const val HOUR = "(?:horas?|hours?|hrs?|stunden?|std|h)\\b\\.?"
    private const val MINUTE = "(?:minutos?|minutes?|minuten?|mins?)\\b\\.?"
    private const val SECOND = "(?:segundos?|seconds?|sekunden?|segs?|secs?|sek)\\b\\.?"
    private val spoken = listOf(
        Regex("\\bmedia hora\\b|\\bhalf an hour\\b|\\b(?:eine )?halbe stunde\\b") to 1800,
        Regex("\\btres cuartos de hora\\b|\\bthree quarters of an hour\\b|\\b(?:eine )?dreiviertelstunde\\b") to 2700,
        Regex("\\bcuarto de hora\\b|\\bquarter of an hour\\b|\\bviertelstunde\\b") to 900,
        Regex("\\b(?:una hora y media|an hour and a half|anderthalb stunden|eineinhalb stunden)\\b") to 5400,
        Regex("\\b(?:una hora|an hour|one hour|eine stunde)\\b") to 3600,
        Regex("\\b(?:un minuto|a minute|one minute|eine minute)\\b") to 60,
    )
    private val counted = Regex("($AMOUNT)(?:\\s*(?:[–—-]|a|to|bis|o|or|oder)\\s*($AMOUNT))?\\s*($HOUR|$MINUTE|$SECOND)(?:\\s*(?:y|and|und)?\\s*(?:(media|a half)|(\\d+)\\s*$MINUTE))?")

    private fun value(text: String): Double {
        val half = when { '½' in text || "1/2" in text -> 0.5; '¼' in text -> 0.25; '¾' in text -> 0.75; else -> 0.0 }
        val whole = text.replace("1/2", "").trim(' ', '½', '¼', '¾').replace(',', '.').toDoubleOrNull() ?: 0.0
        return whole + half
    }

    /** The first time a step names, in Spanish, English or German; null if it names none ("200 °C" is not a time). */
    fun time(text: String): IntRange? {
        val t = text.lowercase()
        val said = spoken.mapNotNull { (pattern, seconds) -> pattern.find(t)?.let { it.range.first to seconds } }.minWithOrNull(compareBy({ it.first }, { -it.second }))
        val match = counted.find(t)
        if (said != null && (match == null || said.first < match.range.first)) return said.second..said.second
        val (low, high, unit, half, minutes) = match?.destructured ?: return null
        val size = when { Regex(HOUR).matches(unit) -> 3600; Regex(MINUTE).matches(unit) -> 60; else -> 1 }
        val more = (if (half.isNotEmpty()) size / 2 else 0) + (minutes.toIntOrNull() ?: 0) * 60
        val from = (value(low) * size).toInt() + more
        val to = if (high.isEmpty()) from else (value(high) * size).toInt() + more
        return if (from <= 0) null else from..maxOf(from, to)
    }
}
