package com.cefit.app

import com.cefit.app.think.Cooking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CookingTest {
    private fun minutes(text: String) = Cooking.time(text)?.let { it.first / 60.0 to it.last / 60.0 }

    @Test fun readsTheTimesOfAStep() {
        mapOf(
            "Cuece 35–40 minutos (10 si usas de bote)." to (35.0 to 40.0), "Hornea a 200 °C durante 35 minutos" to (35.0 to 35.0),
            "Simmer for 1 1/2 hours" to (90.0 to 90.0), "Déjalo 2 h 30 min" to (150.0 to 150.0), "1 hora y media" to (90.0 to 90.0),
            "20-25 Min. köcheln" to (20.0 to 25.0), "20 bis 25 Minuten" to (20.0 to 25.0), "eine halbe Stunde ziehen lassen" to (30.0 to 30.0),
            "Espera un cuarto de hora" to (15.0 to 15.0), "Saltea 30 segundos" to (0.5 to 0.5), "Dora el pollo 4–5 minutos (las gambas, 2–3 minutos)" to (4.0 to 5.0),
            "tapa 1 minuto" to (1.0 to 1.0), "una hora y media" to (90.0 to 90.0), "Cook for 1½ hours" to (90.0 to 90.0),
        ).forEach { (text, expected) -> assertEquals(text, expected, minutes(text)) }
        listOf("Precalienta a 200 °C", "Echa 2 cucharadas", "Al día siguiente está mejor", "über Nacht ruhen lassen", "Mezcla 3 huevos", "Add 2 handfuls").forEach { assertNull(it, Cooking.time(it)) }
    }

    @Test fun stepsWithTheirReasons() {
        val steps = Cooking.steps("1. Dora la carne.\n> No la muevas.\n> Suelta agua.\n\n2) Cuece 10 min\nPaso 3: Sirve\n1,5 l de agua, a hervir\n> ")
        assertEquals(listOf("Dora la carne.", "Cuece 10 min", "Sirve", "1,5 l de agua, a hervir"), steps.map { it.text })
        assertEquals("No la muevas. Suelta agua.", steps[0].why)
        assertEquals(600..600, steps[1].seconds)
        assertEquals(emptyList<Any>(), Cooking.steps("\n > sola\n"))
    }
}
