package com.cefit.app.ui

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CurveTest {
    /** Days very far apart next to days close together: the curve stays between the two points it joins. */
    @Test fun staysBetweenItsPoints() {
        val points = listOf(Offset(0f, 60f), Offset(10f, 100f), Offset(300f, 80f), Offset(306f, 10f), Offset(340f, 50f), Offset(341f, 50f))
        val slopes = slopes(points)
        points.zipWithNext().forEachIndexed { i, (a, b) ->
            val third = (b.x - a.x) / 3
            val ys = listOf(a.y, a.y + third * slopes[i], b.y - third * slopes[i + 1], b.y)
            for (step in 0..50) {
                val t = step / 50f; val u = 1 - t
                val y = u * u * u * ys[0] + 3 * u * u * t * ys[1] + 3 * u * t * t * ys[2] + t * t * t * ys[3]
                assertTrue("$i at $t: $y", y in minOf(a.y, b.y) - 0.01f..maxOf(a.y, b.y) + 0.01f)
            }
        }
    }

    @Test fun aStraightLineStaysStraight() = slopes(List(5) { Offset(it * 10f, it * 20f) }).forEach { assertEquals(2f, it, 0.001f) }

    @Test fun oneAndTwoPoints() {
        assertEquals(listOf(0f), slopes(listOf(Offset(1f, 1f))))
        assertEquals(listOf(1f, 1f), slopes(listOf(Offset(0f, 0f), Offset(5f, 5f))))
    }
}
