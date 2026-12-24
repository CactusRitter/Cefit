package com.cefit.app.files

import java.text.Normalizer
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** The files other apps export. They come in the language of the phone, so headers and months are recognised in several. */
object Csv {
    /** Rows of fields; understands quotes, line breaks inside them and `,` or `;`. */
    fun rows(text: String): List<List<String>> {
        val body = text.removePrefix("\uFEFF")
        val head = body.lineSequence().firstOrNull().orEmpty()
        val separator = if (head.count { it == ';' } > head.count { it == ',' }) ';' else ','
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val field = StringBuilder()
        var quoted = false
        var i = 0
        fun endField() { row += field.toString().trim(); field.setLength(0) }
        fun endRow() { endField(); if (row.any { it.isNotEmpty() }) rows += row; row = mutableListOf() }
        while (i < body.length) {
            val c = body[i]
            when {
                quoted && c == '"' && body.getOrNull(i + 1) == '"' -> { field.append('"'); i++ }
                c == '"' -> quoted = !quoted
                quoted -> field.append(c)
                c == separator -> endField()
                c == '\n' -> endRow()
                c != '\r' -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    /** Lower case and without accents, to compare headers. */
    fun plain(text: String): String = Normalizer.normalize(text.trim().lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").replace("ß", "ss")

    /** "83,4" and "83.4"; null for "--" and empty. */
    fun number(text: String?): Double? = text?.trim()?.replace(',', '.')?.toDoubleOrNull()

    private val months = listOf(
        listOf("ene", "jan"), listOf("feb"), listOf("mar", "mrz"), listOf("abr", "apr"), listOf("may", "mai"), listOf("jun"),
        listOf("jul"), listOf("ago", "aug"), listOf("sep", "set"), listOf("oct", "okt"), listOf("nov"), listOf("dic", "dec", "dez"),
    )

    /**
     * "9 nov 2026, 19:02", "Nov 9, 2026, 7:02 PM", "2026.11.09 19:02:10", "09/11/2026 19:02". With only numbers and the year
     * at the end, [dayFirst] says which one is the day.
     */
    fun moment(text: String, dayFirst: Boolean = true): LocalDateTime? {
        val t = plain(text)
        val name = Regex("[a-z]{3,}").findAll(t).map { it.value.take(3) }.firstNotNullOfOrNull { w -> months.indexOfFirst { w in it }.takeIf { it >= 0 } }
        val clock = Regex("(\\d{1,2}):(\\d{2})(?::\\d{2})?\\s*([ap])?\\.?\\s?(?:m\\b)?").find(t)
        val time = clock?.let {
            var hour = it.groupValues[1].toInt()
            when (it.groupValues[3]) { "p" -> if (hour < 12) hour += 12; "a" -> if (hour == 12) hour = 0 }
            runCatching { LocalTime.of(hour, it.groupValues[2].toInt()) }.getOrNull()
        } ?: LocalTime.NOON
        val numbers = Regex("\\d+").findAll(if (clock != null) t.removeRange(clock.range) else t).map { it.value }.toList()
        val year = numbers.indexOfFirst { it.length == 4 }
        if (year < 0) return null
        val rest = numbers.filterIndexed { i, _ -> i != year }.map { it.toInt() }
        val date = runCatching {
            when {
                name != null -> LocalDate.of(numbers[year].toInt(), name + 1, rest[0])
                year == 0 -> LocalDate.of(numbers[0].toInt(), rest[0], rest[1])
                dayFirst -> LocalDate.of(numbers[year].toInt(), rest[1], rest[0])
                else -> LocalDate.of(numbers[year].toInt(), rest[0], rest[1])
            }
        }.getOrNull() ?: return null
        return LocalDateTime.of(date, time)
    }

    /** Whether dates such as 03/04/2026 start with the day: one of them above 12 gives it away. */
    fun dayFirst(dates: List<String>): Boolean {
        val pairs = dates.mapNotNull { d -> Regex("^\\s*(\\d{1,2})[./-](\\d{1,2})[./-]\\d{4}").find(d)?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() } }
        return pairs.any { it.first > 12 } || pairs.none { it.second > 12 }
    }
}
