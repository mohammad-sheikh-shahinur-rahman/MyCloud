package com.itamadersomajinc.mycloud.core.ai

import android.graphics.Bitmap

/**
 * 64-bit difference hash (dHash) used for duplicate/near-duplicate detection.
 * Cheap, deterministic, no model required.
 */
object DHash {

    fun compute(bitmapIn: Bitmap): Long {
        val bitmap = ImageDecoder.thumbnail(bitmapIn, 64)
        val w = 9
        val h = 8
        val scaled = Bitmap.createScaledBitmap(bitmap, w, h, true)
        var hash = 0L
        for (y in 0 until h) {
            for (x in 0 until w - 1) {
                val left = luminance(scaled.getPixel(x, y))
                val right = luminance(scaled.getPixel(x + 1, y))
                hash = hash shl 1
                if (left > right) hash = hash or 1L
            }
        }
        if (scaled != bitmap) scaled.recycle()
        if (bitmap != bitmapIn) bitmap.recycle()
        return hash
    }

    fun hamming(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /** True when two photos are visually near-duplicates (<= 5 of 64 bits differ). */
    fun isNearDuplicate(a: Long, b: Long): Boolean =
        a != 0L && b != 0L && hamming(a, b) <= 5

    private fun luminance(pixel: Int): Int {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }
}
