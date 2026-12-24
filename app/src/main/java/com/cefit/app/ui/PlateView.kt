package com.cefit.app.ui

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cefit.app.data.Look
import java.io.File
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Plates are drawn, not photographed: bits of food in the colours of the dish. The colours are the food's, so they do not
// follow the theme.

private class Bit(val x: Float, val y: Float, val w: Float, val h: Float, val turn: Float, val color: Color)

private val palettes: Map<Look, List<Long>> = mapOf(
    Look.CHICKEN to listOf(0xFFE0A04A, 0xFF5F9E3F, 0xFFE8772E, 0xFFC8402F),
    Look.PASTA to listOf(0xFFE9C46A, 0xFFC8402F, 0xFF5F9E3F, 0xFF7A4A2A),
    Look.LENTILS to listOf(0xFF8A5A34, 0xFFE8772E, 0xFFB5452F, 0xFF5F9E3F),
    Look.EGG to listOf(0xFFF0C04A, 0xFFD99A2B, 0xFFF6DC8A, 0xFF5F9E3F),
    Look.CHILI to listOf(0xFFA8321F, 0xFF6B2418, 0xFFD9572E, 0xFFF1EAD2),
    Look.RICE to listOf(0xFFF4EFE0, 0xFF5F9E3F, 0xFFE8772E, 0xFFF0C04A),
    Look.CHICKPEAS to listOf(0xFFDCB46A, 0xFFC8402F, 0xFFF6F0E0, 0xFF5F9E3F),
    Look.ROAST to listOf(0xFFD99A4A, 0xFFE9C46A, 0xFF5F9E3F, 0xFFA8562A),
    Look.SOUP to listOf(0xFFC97B35, 0xFFE8A04A, 0xFF5F9E3F, 0xFF8A5A34),
    Look.YOGURT to listOf(0xFFFBFAF6, 0xFFEFE6CF, 0xFF7A4FA0, 0xFFC8402F),
    Look.FRUIT to listOf(0xFFE25545, 0xFFF0B04A, 0xFF8CC152, 0xFFF7E6A8),
    Look.SALAD to listOf(0xFF7DB356, 0xFF4F8F3A, 0xFFD94F3D, 0xFFF3E7B0),
    Look.BREAD to listOf(0xFFD9A867, 0xFFB97C3E, 0xFFF0DDB4, 0xFF8CB85A),
    Look.FISH to listOf(0xFFF0B79A, 0xFFF7E3D6, 0xFF6FA64B, 0xFFF2D25E),
    Look.SWEET to listOf(0xFF7A4A2E, 0xFFB9794A, 0xFFF3D9B8, 0xFFD96A7E),
)

private val bits: Map<Look, List<Bit>> by lazy {
    Look.entries.associateWith { look ->
        val colors = palettes.getValue(look)
        var seed = look.name.length * 7919L + look.name[0].code * 31L + look.ordinal * 101L
        fun next(): Float { seed = (seed * 16807 + 11) % 2147483647; return seed / 2147483647f }
        List(46) { i ->
            val a = next() * 6.283f; val d = sqrt(next()) * 27f
            val color = when (i % 7) { 0, 1, 2 -> 0; 3, 4 -> 1; 5 -> 2; else -> 3 }
            Bit(50 + cos(a) * d, 50 + sin(a) * d, 4 + next() * 6, 3 + next() * 5, next() * 180, Color(colors[color]))
        }
    }
}

private fun DrawScope.plate(look: Look) = scale(size.minDimension / 100f, Offset.Zero) {
    drawCircle(Color(0x223B3560), 45f, Offset(50f, 53f))
    drawCircle(Color.White, 45f, Offset(50f, 50f))
    drawCircle(Color(0xFFEFEDF5), 36f, Offset(50f, 50f))
    drawCircle(Color(palettes.getValue(look)[0]), 33f, Offset(50f, 50f))
    for (b in bits.getValue(look)) rotate(b.turn, Offset(b.x, b.y)) {
        val corner = Offset(b.x - b.w, b.y - b.h); val box = Size(b.w * 2, b.h * 2)
        drawOval(b.color, corner, box)
        drawOval(Color(0x22000000), corner, box, style = Stroke(0.6f))
    }
}

private val photos = LruCache<String, ImageBitmap>(40)

/** What was on the plate: its [photo] if there is one, or the drawing of that kind of food. */
@Composable
fun PlateView(look: Look, size: Dp, modifier: Modifier = Modifier, photo: File? = null) {
    if (photo == null) { Canvas(modifier.size(size)) { plate(look) }; return }
    val picture by produceState(photos[photo.path], photo) {
        if (value == null) value = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(photo.path)?.asImageBitmap() }.getOrNull() }?.also { photos.put(photo.path, it) }
    }
    val shown = picture
    if (shown == null) Canvas(modifier.size(size)) { plate(look) }
    else Box(modifier.size(size).padding(size * 0.05f).clip(CircleShape).background(Color.White).padding(2.dp)) {
        Image(shown, null, Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
    }
}
