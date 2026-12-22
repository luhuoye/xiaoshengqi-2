package com.xiaoshengqi

import android.content.*
import android.net.Uri
import android.os.*
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** One request per connection. Called on the main thread. */
class WorkerClient(private val context: Context, private val slot: Int) {
    suspend fun process(uri: Uri, encrypt: Boolean, key: Double): String = withTimeout(300_000) {
        suspendCancellableCoroutine { continuation ->
            val classes = arrayOf(Worker0::class.java, Worker1::class.java, Worker2::class.java,
                Worker3::class.java, Worker4::class.java, Worker5::class.java, Worker6::class.java,
                Worker7::class.java, Worker8::class.java, Worker9::class.java)
            var bound = false
            lateinit var connection: ServiceConnection
            fun release() {
                if (bound) {
                    bound = false
                    try { context.unbindService(connection) } catch (_: IllegalArgumentException) { }
                }
            }
            fun fail(error: Throwable) {
                if (continuation.isActive) continuation.resumeWithException(error)
                release()
            }
            val reply = Messenger(Handler(Looper.getMainLooper()) { message ->
                if (message.what == 2 && continuation.isActive) {
                    val data = message.data
                    val path = data.getString("path")
                    if (data.getBoolean("ok") && path != null) {
                        continuation.resume(path)
                        release()
                    } else fail(IllegalStateException(data.getString("error") ?: "处理失败"))
                }
                true
            })
            connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                    if (!continuation.isActive) { release(); return }
                    try {
                        val request = Message.obtain(null, 1)
                        request.replyTo = reply
                        request.data = Bundle().apply {
                            putString("uri", uri.toString()); putBoolean("encrypt", encrypt); putDouble("key", key)
                        }
                        Messenger(binder).send(request)
                    } catch (e: Exception) { fail(e) }
                }
                override fun onServiceDisconnected(name: ComponentName) { fail(IllegalStateException("工作进程已退出")) }
                override fun onBindingDied(name: ComponentName) { fail(IllegalStateException("工作进程连接失效")) }
                override fun onNullBinding(name: ComponentName) { fail(IllegalStateException("工作进程不可用")) }
            }
            try {
                bound = context.bindService(Intent(context, classes[slot]), connection, Context.BIND_AUTO_CREATE)
                if (!bound) fail(IllegalStateException("无法启动工作进程"))
            } catch (e: Exception) { fail(e) }
            continuation.invokeOnCancellation { Handler(Looper.getMainLooper()).post { release() } }
        }
    }
}
