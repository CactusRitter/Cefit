package com.cefit.app.ui

import com.cefit.app.data.From
import com.cefit.app.data.WeighIn
import com.cefit.app.think.Weights
import org.junit.Assert.assertEquals
import org.junit.Test

class ScaleOnlyTest {
    private fun at(day: Int, source: String, kg: Double) = WeighIn(day * 86_400_000L, kg, null, source)

    @Test fun onlyTheScaleIsBelievedOnceItIsThere() {
        val all = listOf(at(1, "com.renpho.health", 70.0), at(2, "com.sec.android.app.shealth", 80.0), at(3, From.HAND, 70.4), at(4, From.RENPHO_FILE, 70.2))
        assertEquals(listOf(70.0, 70.4, 70.2), Weights.trusted(all).map { it.kg })
    }

    @Test fun withNoScaleAnyAppIsGood() {
        val all = listOf(at(1, "com.sec.android.app.shealth", 80.0), at(2, "com.hevy", 80.5))
        assertEquals(all, Weights.trusted(all))
    }
}
