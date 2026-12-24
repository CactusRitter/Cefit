package com.cefit.app.files

import com.cefit.app.data.From
import com.cefit.app.data.WeighIn
import com.cefit.app.think.Part
import com.cefit.app.think.ScaleFit
import java.time.ZoneId
import kotlin.math.sqrt

/** What the RENPHO Health export holds: the weigh-ins, how that scale works out the rest, and the height it was told. */
class RenphoFile(val weighIns: List<WeighIn>, val fit: ScaleFit?, val heightCm: Int?)

object Renpho {
    private const val POUND = 0.45359237

    private class Columns(header: List<String>) {
        private val names = header.map(Csv::plain)
        private fun find(vararg words: String, percent: Boolean? = null, not: List<String> = emptyList()) = names.indexOfFirst { n ->
            words.any { it in n } && not.none { it in n } && (percent == null || ("%" in n) == percent)
        }

        val date = names.indexOfFirst { it.startsWith("fecha") || it.startsWith("date") || it.startsWith("datum") || it.startsWith("time of") }
        val time = names.indexOfFirst { it == "hora" || it == "time" || it == "uhrzeit" || it == "zeit" }
        val kg = names.indexOfFirst { Regex("^(peso|weight|gewicht|korpergewicht)\\s*(\\(|$)").containsMatchIn(it) }
        val pounds = kg >= 0 && "lb" in names[kg]
        val fat = find("grasa corporal", "body fat", "korperfett", percent = true)
        val bmi = names.indexOfFirst { it == "imc" || it == "bmi" }
        private val skeleton = listOf("esquel", "skelet")
        val parts = mapOf(
            Part.WATER to find("agua", "water", "wasser", percent = true),
            Part.MUSCLE to find("muscul", "muscle", "muskel", percent = true, not = skeleton),
            Part.BONE to find("oseo", "osea", "bone", "knochen", percent = true),
            Part.PROTEIN to find("prote", percent = true),
            Part.VISCERAL to find("visceral", "viszeral"),
            Part.RESTING to find("kcal", "bmr", "grundumsatz"),
        )
        /** In some versions muscle and bone only come in kilos. */
        val kilos = mapOf(
            Part.MUSCLE to find("muscul", "muscle", "muskel", percent = false, not = skeleton + listOf("objetivo", "goal", "ziel", "optim")),
            Part.BONE to find("osea", "bone", "knochen", percent = false),
        )
    }

    fun recognises(header: List<String>): Boolean = Columns(header).let { it.date >= 0 && it.kg >= 0 && it.fat >= 0 }

    fun read(rows: List<List<String>>, zone: ZoneId = ZoneId.systemDefault()): RenphoFile {
        val c = Columns(rows.first())
        val body = rows.drop(1)
        val dayFirst = Csv.dayFirst(body.mapNotNull { it.getOrNull(c.date) })
        val unit = if (c.pounds) POUND else 1.0
        val points = Part.entries.associateWith { mutableListOf<Triple<Double, Double, Double>>() }
        val heights = mutableListOf<Double>()
        val list = body.mapNotNull { r ->
            val said = r.getOrNull(c.date).orEmpty() + " " + (if (c.time >= 0) r.getOrNull(c.time).orEmpty() else "")
            val at = Csv.moment(said, dayFirst) ?: return@mapNotNull null
            val kg = (Csv.number(r.getOrNull(c.kg)) ?: return@mapNotNull null) * unit
            if (kg !in 20.0..400.0) return@mapNotNull null
            val fat = Csv.number(r.getOrNull(c.fat))?.takeIf { it > 0 }
            if (fat != null) Part.entries.forEach { part ->
                val direct = c.parts[part]?.takeIf { it >= 0 }?.let { Csv.number(r.getOrNull(it)) }
                val value = direct ?: c.kilos[part]?.takeIf { it >= 0 }?.let { Csv.number(r.getOrNull(it)) }?.let { it * unit / kg * 100 }
                if (value != null && value > 0) points.getValue(part) += Triple(kg, fat, value)
            }
            if (c.bmi >= 0) Csv.number(r.getOrNull(c.bmi))?.takeIf { it > 0 }?.let { heights += sqrt(kg / it) * 100 }
            WeighIn(at.atZone(zone).toInstant().toEpochMilli(), kg, fat, From.RENPHO_FILE)
        }
        val planes = points.mapNotNull { (part, p) -> ScaleFit.plane(p)?.let { part to it } }.toMap()
        val height = heights.takeIf { it.isNotEmpty() }?.average()?.takeIf { it in 100.0..230.0 }
        return RenphoFile(list.sortedBy { it.at }, planes.takeIf { it.isNotEmpty() }?.let(::ScaleFit), height?.let { Math.round(it).toInt() })
    }
}
