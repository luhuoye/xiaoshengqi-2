package com.xiaoshengqi

import android.graphics.Bitmap
import kotlin.math.floor

/** Gilbert pixel permutation. No resampling: dimensions and decoded pixels are preserved. */
object ImageProcessor {
    private const val PHI = 0.6180339887498948
    fun process(src: Bitmap, encrypt: Boolean, key: Double = 1.0): Bitmap {
        val w = src.width; val h = src.height
        val nLong = w.toLong() * h
        require(nLong in 1..Int.MAX_VALUE.toLong())
        val n = nLong.toInt()
        require(key.isFinite() && key > 0 && key <= 1.618034) { "密钥须大于 0 且不超过 1.618034" }
        val curve = GilbertCurve.getCurve(w, h)
        // Match JavaScript Math.round for positive offsets; avoid Int saturation.
        val offset = (floor(PHI * nLong * key + 0.5).toLong() % nLong).toInt()
        val pixels = IntArray(n)
        val result = IntArray(n)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        var j = offset
        if (encrypt) {
            for (i in 0 until n) {
                result[curve[j]] = pixels[curve[i]]
                j++; if (j == n) j = 0
            }
        } else {
            for (i in 0 until n) {
                result[curve[i]] = pixels[curve[j]]
                j++; if (j == n) j = 0
            }
        }
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try { out.setPixels(result, 0, w, 0, 0, w, h) }
        catch (e: Throwable) { out.recycle(); throw e }
        return out
    }
}
