package com.cefit.app

import com.cefit.app.files.Csv
import com.cefit.app.files.Hevy
import com.cefit.app.files.Renpho
import com.cefit.app.think.Part
import com.cefit.app.think.ScaleFit
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The files as RENPHO Health and Hevy write them, with invented people. */
class FilesTest {
    private val zone = ZoneId.of("Europe/Vienna")
    private fun Long.local() = java.time.Instant.ofEpochMilli(this).atZone(zone).toLocalDateTime()

    private val spanish = "\uFEFFNo.,Fecha,Hora,Peso(kg),IMC,Porcentaje de grasa corporal(%),Masa grasa corporal(kg),Porcentaje de músculo(%),Masa muscular(kg)," +
        "Porcentaje de músculo esquelético(%),Porcentaje óseo(%),Porcentaje de proteína(%),Porcentaje de agua corporal(%),Peso corporal sin grasa(kg),Grasa visceral,Tasa Metabólica Basal(kcal),Peso óptimo(kg),Nivel de peso,\n"

    private fun row(i: Int, kg: Double, fat: Double): String {
        fun f(v: Double) = String.format(Locale.ROOT, "%.1f", v)
        val lean = 100 - fat
        return "$i,2026.0${1 + i / 28}.${"%02d".format(1 + i % 28)},07:12:33,$kg,${f(kg / (1.7 * 1.7))},$fat,${f(kg * fat / 100)},${f(lean * 0.95)},${f(kg * lean * 0.0095)}," +
            "${f(lean * 0.64)},${f(lean * 0.05)},${f(lean * 0.23)},${f(lean * 0.72)},${f(kg * lean / 100)},${(kg / 8).toInt()},${(370 + 21.6 * kg * lean / 100).toInt()},--,--,\n"
    }

    private val file = spanish + (0 until 40).joinToString("") { row(it, 80.0 - it * 0.1, String.format(Locale.ROOT, "%.1f", 30 - it * 0.13 + (it % 3) * 0.3).toDouble()) }

    @Test fun readsTheScaleFile() {
        val rows = Csv.rows(file)
        assertTrue(Renpho.recognises(rows.first()))
        val read = Renpho.read(rows, zone)
        assertEquals(40, read.weighIns.size)
        assertEquals(80.0, read.weighIns.first().kg, 0.0)
        assertEquals(30.0, read.weighIns.first().fat!!, 0.0)
        assertEquals(LocalDateTime.of(2026, 1, 1, 7, 12), read.weighIns.first().at.local())
        assertEquals("the height the scale was told", 170, read.heightCm)
    }

    /** The heart of the scale page: the rest of the numbers, learned from that person's own file. */
    @Test fun learnsToWorkOutTheRest() {
        val fit = Renpho.read(Csv.rows(file), zone).fit!!
        assertEquals(Part.entries.toSet(), fit.planes.keys)
        assertEquals(72 * 0.72, fit.of(Part.WATER, 77.0, 28.0)!!, 0.15)
        assertEquals(72 * 0.95, fit.of(Part.MUSCLE, 77.0, 28.0)!!, 0.15)
        assertEquals(370 + 21.6 * 77 * 0.72, fit.of(Part.RESTING, 77.0, 28.0)!!, 3.0)
    }

    @Test fun aScaleInEnglishAndInPounds() {
        val text = "Date,Time,Weight(lb),BMI,Body Fat(%),Muscle Mass(lb),Body Water(%)\n03/14/2026,07:05 AM,176.4,27.0,25.0,125.7,54.0\n03/15/2026,07:05 PM,176.0,27.0,--,125.7,54.0\n"
        val read = Renpho.read(Csv.rows(text), zone)
        assertEquals(80.0, read.weighIns[0].kg, 0.05)
        assertEquals(LocalDateTime.of(2026, 3, 14, 7, 5), read.weighIns[0].at.local())
        assertEquals(19, read.weighIns[1].at.local().hour)
        assertNull(read.weighIns[1].fat)
        assertNull("two rows teach nothing", read.fit)
    }

    @Test fun whatDoesNotFollowTheWeightIsNotLearned() {
        val random = kotlin.random.Random(3)
        assertNull(ScaleFit.plane(List(50) { Triple(80 + random.nextDouble() * 5, 25 + random.nextDouble() * 5, random.nextDouble() * 100) }))
        assertNull("always the same weight", ScaleFit.plane(List(50) { Triple(80.0, 25 + it * 0.1, 50.0 + it) }))
        assertNotNull(ScaleFit.plane(List(50) { Triple(80 + it * 0.1, 25 + (it % 7) * 0.4, 12.0 + it % 2) }))
    }

    private val hevy = """"title","start_time","end_time","description","exercise_title","superset_id","exercise_notes","set_index","set_type","weight_kg","reps","distance_km","duration_seconds","rpe"
"Espalda, bíceps","9 nov 2026, 19:02","9 nov 2026, 20:01","","Remo (Barra)",,"con ""calma"" hoy",0,"warmup",20,12,,,
"Espalda, bíceps","9 nov 2026, 19:02","9 nov 2026, 20:01","","Remo (Barra)",,"",1,"normal",42.5,10,,,8
"Espalda, bíceps","9 nov 2026, 19:02","9 nov 2026, 20:01","","Plancha",,"",0,"normal",,,,45,
"Piernas","2 ene 2026, 7:30","2 ene 2026, 8:15","","Cinta",,"",0,"normal",,,2.5,900,
"""

    @Test fun readsTheHevyFile() {
        val rows = Csv.rows(hevy)
        assertTrue(Hevy.recognises(rows.first())); assertFalse(Renpho.recognises(rows.first()))
        val list = Hevy.read(rows, zone)
        assertEquals(listOf("Piernas", "Espalda, bíceps"), list.map { it.title })
        val back = list[1]
        assertEquals(59, back.minutes)
        assertEquals(listOf("Remo (Barra)", "Plancha"), back.exercises.map { it.name })
        assertEquals(42.5, back.exercises[0].sets[1].kg!!, 0.0)
        assertTrue(back.exercises[0].sets[0].warmUp)
        assertEquals(45, back.exercises[1].sets[0].seconds)
        assertEquals(2500.0, list[0].exercises[0].sets[0].meters!!, 0.0)
    }

    @Test fun readsTheNotesHevyLeavesInHealthConnect() {
        val list = Hevy.notes("Squat (Barbell)\nSet 1: 50.0 kg x 10 [Warm-up]\nSet 2: 72,5 kg x 8\n\nPlank\nSet 1: 1min 30s\nPull Up\nSet 1: 9 reps\n")
        assertEquals(listOf("Squat (Barbell)", "Plank", "Pull Up"), list.map { it.name })
        assertEquals(listOf(true, false), list[0].sets.map { it.warmUp })
        assertEquals(72.5, list[0].sets[1].kg!!, 0.0)
        assertEquals(8, list[0].sets[1].reps)
        assertEquals(90, list[1].sets[0].seconds)
        assertEquals(9, list[2].sets[0].reps)
        assertTrue("a note of another app is not a workout", Hevy.notes("Felt good today").isEmpty())
    }

    @Test fun understandsDatesInSeveralLanguages() {
        val expected = LocalDateTime.of(2026, 10, 9, 19, 2)
        listOf("9 oct 2026, 19:02", "9 Okt. 2026, 19:02", "Oct 9, 2026, 7:02 PM", "2026-10-09 19:02:33", "9.10.2026 19:02", "9 de octubre de 2026, 19:02").forEach { assertEquals(it, expected, Csv.moment(it)) }
        assertEquals(LocalDateTime.of(2026, 3, 9, 0, 5), Csv.moment("9 März 2026, 12:05 AM"))
        assertNull(Csv.moment("--")); assertNull(Csv.moment("31.02.2026"))
        assertFalse(Csv.dayFirst(listOf("03/04/2026", "03/25/2026"))); assertTrue(Csv.dayFirst(listOf("03/04/2026", "25/03/2026")))
    }

    @Test fun otherSeparatorsAndEmptyLines() {
        val rows = Csv.rows("a;b;c\n1,5;\"x;y\";3\n\n;;\n")
        assertEquals(listOf(listOf("a", "b", "c"), listOf("1,5", "x;y", "3")), rows)
        assertEquals(1.5, Csv.number(rows[1][0])!!, 0.0)
        assertTrue(abs(Csv.number("83.4")!! - 83.4) < 1e-9)
        assertNull(Csv.number("--"))
    }
}
