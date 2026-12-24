package com.cefit.app.files

import com.cefit.app.data.Exercise
import com.cefit.app.data.From
import com.cefit.app.data.Kind
import com.cefit.app.data.SetDone
import com.cefit.app.data.Workout
import java.time.ZoneId

/** Hevy's two ways out: the file it exports and the notes it writes with each session in Health Connect. */
object Hevy {
    private const val POUND = 0.45359237

    fun recognises(header: List<String>): Boolean = header.map(Csv::plain).containsAll(listOf("start_time", "exercise_title", "set_index"))

    fun read(rows: List<List<String>>, zone: ZoneId = ZoneId.systemDefault()): List<Workout> {
        val names = rows.first().map(Csv::plain)
        fun List<String>.at(name: String) = names.indexOf(name).takeIf { it >= 0 }?.let { getOrNull(it) }?.takeIf { it.isNotEmpty() }
        return rows.drop(1).groupBy { it.at("start_time") to it.at("title") }.mapNotNull { (key, sets) ->
            val start = key.first?.let { Csv.moment(it) }?.atZone(zone)?.toInstant()?.toEpochMilli() ?: return@mapNotNull null
            val end = sets.firstNotNullOfOrNull { it.at("end_time") }?.let { Csv.moment(it) }?.atZone(zone)?.toInstant()?.toEpochMilli() ?: return@mapNotNull null
            val exercises = sets.groupBy { it.at("exercise_title") }.mapNotNull { (name, list) ->
                Exercise(name ?: return@mapNotNull null, list.map { r ->
                    SetDone(
                        kg = Csv.number(r.at("weight_kg")) ?: Csv.number(r.at("weight_lbs"))?.let { it * POUND },
                        reps = Csv.number(r.at("reps"))?.toInt(),
                        seconds = Csv.number(r.at("duration_seconds"))?.toInt()?.takeIf { it > 0 },
                        meters = (Csv.number(r.at("distance_km"))?.let { it * 1000 } ?: Csv.number(r.at("distance_miles"))?.let { it * 1609.344 })?.takeIf { it > 0 },
                        warmUp = r.at("set_type") == "warmup",
                    )
                })
            }
            // A session that was never finished ends when it starts; it still happened.
            Workout(start, maxOf(end, start + 60_000), Kind.GYM, key.second, exercises, From.HEVY_FILE)
        }.sortedBy { it.start }
    }

    private val set = Regex("^(?:set|serie|satz)\\s*\\d+\\s*:\\s*(.*)$", RegexOption.IGNORE_CASE)

    /** "Squat (Barbell)" and below it "Set 1: 50.0 kg x 10 [Warm-up]", exercise after exercise. */
    fun notes(text: String): List<Exercise> {
        val found = mutableListOf<Exercise>()
        var name: String? = null
        var sets = mutableListOf<SetDone>()
        fun close() { name?.takeIf { sets.isNotEmpty() }?.let { found += Exercise(it, sets) }; sets = mutableListOf() }
        text.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            val match = set.find(line)
            if (match == null) { close(); name = line } else sets += one(match.groupValues[1])
        }
        close()
        return found
    }

    private fun one(text: String): SetDone {
        val t = text.lowercase()
        fun number(pattern: String) = Regex("(\\d+(?:[.,]\\d+)?)\\s*$pattern").find(t)?.groupValues?.get(1)?.let(Csv::number)
        val kg = number("kg\\b") ?: number("lbs?\\b")?.let { it * POUND }
        val reps = Regex("[x×]\\s*(\\d+)").find(t)?.groupValues?.get(1)?.toInt() ?: number("(?:reps?|repeticiones|wdh)\\b")?.toInt()
        val clock = Regex("(\\d+):(\\d{2})(?::(\\d{2}))?").find(t)?.groupValues
        val seconds = when {
            clock != null && clock[3].isNotEmpty() -> clock[1].toInt() * 3600 + clock[2].toInt() * 60 + clock[3].toInt()
            clock != null -> clock[1].toInt() * 60 + clock[2].toInt()
            else -> listOfNotNull(number("min\\b")?.let { it * 60 }, number("s(?:ec|eg)?\\b")).sum().toInt().takeIf { it > 0 }
        }
        val meters = number("km\\b")?.let { it * 1000 } ?: number("mi(?:les)?\\b")?.let { it * 1609.344 } ?: number("m\\b")
        return SetDone(kg, reps, seconds, meters, warmUp = "warm" in t || "calent" in t || "aufw" in t)
    }
}
