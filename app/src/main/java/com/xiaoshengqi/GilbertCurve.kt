package com.xiaoshengqi

/**
 * Generalized Hilbert (Gilbert) space-filling curve for arbitrary width × height.
 * Based on the classic jakubcerveny/gilbert algorithm used by 小番茄图片混淆.
 *
 * Returns an IntArray of size width*height, where each element is the linear
 * index (y * width + x) in curve order.
 */
object GilbertCurve {

    private val local = ThreadLocal<MutableMap<Pair<Int, Int>, IntArray>>()
    private val cache: MutableMap<Pair<Int, Int>, IntArray>
        get() = local.get() ?: mutableMapOf<Pair<Int, Int>, IntArray>().also { local.set(it) }

    fun clearCache() { local.remove() }

    fun getCurve(width: Int, height: Int): IntArray {
        val key = width to height
        cache[key]?.let { return it }
        val curve = generate(width, height)
        // Keep a small cache to avoid regenerating for same sizes
        if (cache.size > 8) cache.clear()
        cache[key] = curve
        return curve
    }

    private fun generate(width: Int, height: Int): IntArray {
        val total = width * height
        val result = IntArray(total)
        var idx = 0

        fun add(x: Int, y: Int) {
            if (x in 0 until width && y in 0 until height) {
                result[idx++] = y * width + x
            }
        }

        // Recursive Gilbert curve (same logic as the original JS / Python ports)
        fun gilbert2d(x: Int, y: Int, ax: Int, ay: Int, bx: Int, by: Int) {
            val w = Math.abs(ax + ay)
            val h = Math.abs(bx + by)

            val dax = if (ax > 0) 1 else if (ax < 0) -1 else 0
            val day = if (ay > 0) 1 else if (ay < 0) -1 else 0
            val dbx = if (bx > 0) 1 else if (bx < 0) -1 else 0
            val dby = if (by > 0) 1 else if (by < 0) -1 else 0

            if (h == 1) {
                var cx = x
                var cy = y
                for (i in 0 until w) {
                    add(cx, cy)
                    cx += dax
                    cy += day
                }
                return
            }
            if (w == 1) {
                var cx = x
                var cy = y
                for (i in 0 until h) {
                    add(cx, cy)
                    cx += dbx
                    cy += dby
                }
                return
            }

            var ax2 = ax / 2
            var ay2 = ay / 2
            var bx2 = bx / 2
            var by2 = by / 2

            val w2 = Math.abs(ax2 + ay2)
            val h2 = Math.abs(bx2 + by2)

            if (2 * w > 3 * h) {
                if (w2 % 2 != 0 && w > 2) {
                    ax2 += dax
                    ay2 += day
                }
                gilbert2d(x, y, ax2, ay2, bx, by)
                gilbert2d(x + ax2, y + ay2, ax - ax2, ay - ay2, bx, by)
            } else {
                if (h2 % 2 != 0 && h > 2) {
                    bx2 += dbx
                    by2 += dby
                }
                gilbert2d(x, y, bx2, by2, ax2, ay2)
                gilbert2d(x + bx2, y + by2, ax, ay, bx - bx2, by - by2)
                gilbert2d(
                    x + (ax - dax) + (bx2 - dbx),
                    y + (ay - day) + (by2 - dby),
                    -bx2, -by2, -(ax - ax2), -(ay - ay2)
                )
            }
        }

        if (width >= height) {
            gilbert2d(0, 0, width, 0, 0, height)
        } else {
            gilbert2d(0, 0, 0, height, width, 0)
        }

        // Safety: if recursion missed any pixels (shouldn't happen), fill remaining
        if (idx < total) {
            val used = BooleanArray(total)
            for (i in 0 until idx) used[result[i]] = true
            for (p in 0 until total) {
                if (!used[p]) result[idx++] = p
            }
        }
        return result
    }
}
