package com.xiaoshengqi

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.roundToInt

/**
 * 小番茄图片混淆核心：
 *   offset = round(φ * width * height)   φ ≈ 0.6180339887
 *   混淆：dst[curve[(i + offset) % N]] = src[curve[i]]
 *   解混淆：反向映射
 */
object ImageProcessor {

    private const val PHI = 0.6180339887498948

    /**
     * @param encrypt true = 混淆，false = 解混淆
     * @param key 密钥系数，默认 1.0（标准小番茄），可调整偏移量
     */
    fun process(src: Bitmap, encrypt: Boolean, key: Double = 1.0): Bitmap {
        val width = src.width
        val height = src.height
        val count = width.toLong() * height
        require(count in 1..Int.MAX_VALUE.toLong())
        val total = count.toInt()
        if (total == 0) return src

        val curve = GilbertCurve.getCurve(width, height)
        val offset = (((PHI * total * key).roundToInt().toLong() % total + total) % total).toInt()

        // 读取全部像素
        val pixels = IntArray(total)
        src.getPixels(pixels, 0, width, 0, 0, width, height)

        val result = IntArray(total)

        if (encrypt) {
            // 混淆：curve[i] → curve[(i + offset) % N]
            for (i in 0 until total) {
                val srcIdx = curve[i]
                val dstIdx = curve[(i + offset) % total]
                result[dstIdx] = pixels[srcIdx]
            }
        } else {
            // 解混淆：反向
            for (i in 0 until total) {
                val srcIdx = curve[(i + offset) % total]
                val dstIdx = curve[i]
                result[dstIdx] = pixels[srcIdx]
            }
        }

        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        out.setPixels(result, 0, width, 0, 0, width, height)
        return out
    }

    /** 快速判断是否几乎全是噪声（简单启发式，仅供 UI 提示） */
    fun looksObfuscated(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 8 || h < 8) return false
        var diff = 0
        val step = maxOf(1, minOf(w, h) / 32)
        for (y in 0 until h step step) {
            for (x in 0 until w - step step step) {
                val c1 = bitmap.getPixel(x, y)
                val c2 = bitmap.getPixel(x + step, y)
                if (Color.red(c1) != Color.red(c2) ||
                    Color.green(c1) != Color.green(c2) ||
                    Color.blue(c1) != Color.blue(c2)
                ) diff++
            }
        }
        return diff > (w / step) * (h / step) / 3
    }
}
