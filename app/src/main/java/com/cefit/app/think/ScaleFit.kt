package com.cefit.app.think

import kotlin.math.abs

/** What a scale's app shows besides weight and fat. */
enum class Part { WATER, MUSCLE, BONE, PROTEIN, VISCERAL, RESTING }

/**
 * A scale only measures weight and a resistance; its app works out the rest from the weight, the fat and the person.
 * Health Connect gets the first two, so Cefit learns the rest from the file that app exports: for each [Part], the plane
 * (constant, per kilo, per point of fat) that goes through that person's own rows. Another person's scale has another
 * plane, and somebody without a file simply does not get those lines.
 */
data class ScaleFit(val planes: Map<Part, List<Double>>) {
    fun of(part: Part, kg: Double, fat: Double): Double? = planes[part]?.let { (c, perKilo, perFat) -> c + perKilo * kg + perFat * fat }

    companion object {
        private const val ENOUGH = 10

        /** The rows are (kilos, fat, value). Null when there are few of them or they do not fit a plane. */
        fun plane(rows: List<Triple<Double, Double, Double>>): List<Double>? {
            if (rows.size < ENOUGH) return null
            val kg0 = rows.map { it.first }.average()
            val fat0 = rows.map { it.second }.average()
            // Normal equations around the middle of the data, so they stay well conditioned.
            var kk = 0.0; var kf = 0.0; var ff = 0.0; var kv = 0.0; var fv = 0.0
            val mean = rows.map { it.third }.average()
            for ((kg, fat, value) in rows) {
                val k = kg - kg0; val f = fat - fat0; val v = value - mean
                kk += k * k; kf += k * f; ff += f * f; kv += k * v; fv += f * v
            }
            val det = kk * ff - kf * kf
            // All the rows with (almost) the same weight or fat say nothing about how the value changes with them.
            if (kk < 1e-6 || ff < 1e-6 || det < 1e-6 * kk * ff) return null
            val perKilo = (kv * ff - fv * kf) / det
            val perFat = (fv * kk - kv * kf) / det
            val plane = listOf(mean - perKilo * kg0 - perFat * fat0, perKilo, perFat)
            val worst = rows.maxOf { (kg, fat, value) -> abs(plane[0] + perKilo * kg + perFat * fat - value) }
            return plane.takeIf { worst <= maxOf(1.0, abs(mean) * 0.03) }
        }
    }
}

/** What follows from weight, fat and height with no scale at all. */
object Body {
    /** Energy at rest from the kilos without fat (Katch-McArdle), the formula scales use too. */
    fun resting(kg: Double, fat: Double): Double = 370 + 21.6 * kg * (1 - fat / 100)
    fun bmi(kg: Double, heightCm: Double): Double = kg / (heightCm / 100 * (heightCm / 100))
}
