package com.xiaoshengqi

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.*
import java.io.File

// Each service runs in its own Android process and owns its own processor/cache.
// IPC carries only a URI, key and result path, never a bitmap or curve.
open class WorkerService : Service() {
    private lateinit var thread: HandlerThread
    private lateinit var messenger: Messenger
    override fun onCreate() {
        super.onCreate()
        thread = HandlerThread("image-worker").also { it.start() }
        messenger = Messenger(Handler(thread.looper) { msg ->
            if (msg.what != 1) return@Handler false
            val reply = msg.replyTo
            val data = msg.data
            val response = Bundle()
            var src: Bitmap? = null
            var out: Bitmap? = null
            var file: File? = null
            try {
                val uri = Uri.parse(requireNotNull(data.getString("uri")))
                val key = data.getDouble("key", 1.0)
                val encrypt = data.getBoolean("encrypt")
                src = if (Build.VERSION.SDK_INT >= 28) {
                    android.graphics.ImageDecoder.decodeBitmap(
                        android.graphics.ImageDecoder.createSource(contentResolver, uri)
                    ) { decoder, _, _ ->
                        decoder.isMutableRequired = true
                        decoder.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                } else contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                val input = requireNotNull(src) { "无法读取图片" }
                out = ImageProcessor.process(input, encrypt, key)
                file = File.createTempFile("worker_", ".png", cacheDir)
                file.outputStream().use { check(out.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                response.putString("path", file.absolutePath)
                response.putBoolean("ok", true)
            } catch (e: Exception) {
                file?.delete()
                response.putString("error", e.toString())
            } catch (e: OutOfMemoryError) {
                file?.delete()
                response.putString("error", "内存不足：$e")
            } finally {
                if (out !== src) out?.recycle()
                src?.recycle()
                GilbertCurve.clearCache()
            }
            try { reply?.send(Message.obtain(null, 2).apply { this.data = response }) }
            catch (_: RemoteException) { file?.delete() }
            true
        })
    }
    override fun onBind(intent: Intent?): IBinder = messenger.binder
    override fun onDestroy() { thread.quitSafely(); super.onDestroy() }
}
class Worker0 : WorkerService()
class Worker1 : WorkerService()
class Worker2 : WorkerService()
class Worker3 : WorkerService()
class Worker4 : WorkerService()
class Worker5 : WorkerService()
class Worker6 : WorkerService()
class Worker7 : WorkerService()
class Worker8 : WorkerService()
class Worker9 : WorkerService()
