package com.cefit.app

import com.cefit.app.web.Kitchen
import org.junit.Assert.assertEquals
import org.junit.Test

class KitchenTest {
    @Test fun spellsOutTheMeasuresOfKitchens() {
        assertEquals("2 Esslöffel Öl", Kitchen.spelled("2 EL Öl", "de")); assertEquals("1 Dosen Tomaten", Kitchen.spelled("1 Dose(n) Tomaten", "de"))
        assertEquals("20 Minuten köcheln", Kitchen.spelled("20 Min. köcheln", "de")); assertEquals("ELLA", Kitchen.spelled("ELLA", "de")); assertEquals("2 tablespoons oil", Kitchen.spelled("2 tbsp oil", "en"))
    }

    @Test fun aLineThatLosesANumberStaysAsItWas() {
        assertEquals("250 g de lentejas", Kitchen.checked("250 g Linsen", "250 g de lentejas")); assertEquals("0,5 l de leche", Kitchen.checked("0.5 l Milch", "0,5 l de leche"))
        assertEquals("½ Zwiebel", Kitchen.checked("½ Zwiebel", "1 cebolla")); assertEquals("Salz", Kitchen.checked("Salz", " "))
    }
}
