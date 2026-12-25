package com.cefit.app.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import com.ce.kit.log.AppLog
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SIDE = 320

/**
 * The photo of the person, square and small, as text: it is one more setting, so it goes in the backup and to the other
 * devices without anything of its own. Null if it cannot be read.
 */
suspend fun portrait(context: Context, from: Uri): String? = withContext(Dispatchers.IO) {
    try {
        val whole = readPhoto(context, from, SIDE)
        val side = minOf(whole.width, whole.height)
        // A portrait has the face above the middle.
        val square = Bitmap.createBitmap(whole, (whole.width - side) / 2, (whole.height - side) / 3, side, side)
        val bytes = ByteArrayOutputStream().also { square.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
        Base64.encodeToString(bytes, Base64.NO_WRAP)
    } catch (e: Exception) {
        AppLog.e("photo", "could not be read", e)
        null
    }
}
