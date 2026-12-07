package com.danryu.museproductive

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64

/** Foto akun dari data URL (data:image/...;base64,...) — diperkecil ke ~256px. */
fun bitmapDariDataUrl(dataUrl: String?): Bitmap? {
    if (dataUrl.isNullOrBlank()) return null
    return try {
        val base64 = dataUrl.substringAfter(",", "")
        if (base64.isBlank()) return null
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxDim / sample > 256) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    } catch (e: Exception) {
        null
    }
}
