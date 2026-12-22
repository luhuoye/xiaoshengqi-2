package com.xiaoshengqi

import kotlinx.coroutines.delay

/** Shared, cancellable memory reservations for full-resolution processing. */
class ImageBudget(private val limit: Long) {
    private var used = 0L
    suspend fun acquire(bytes: Long) {
        require(bytes <= limit) { "原尺寸图片超出设备内存预算，请使用内存更大的设备" }
        while (true) {
            val acquired = synchronized(this) {
                if (used + bytes <= limit) { used += bytes; true } else false
            }
            if (acquired) return
            delay(25)
        }
    }
    fun release(bytes: Long) { synchronized(this) { used -= bytes } }
}
