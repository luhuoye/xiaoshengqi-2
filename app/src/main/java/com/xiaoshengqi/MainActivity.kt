package com.xiaoshengqi

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.xiaoshengqi.databinding.ActivityMainBinding
import kotlinx.coroutines.*\nimport kotlin.coroutines.resume
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : AppCompatActivity() {
    private lateinit var b: ActivityMainBinding
    data class ImageItem(val uri: Uri, val name: String, val parent: Uri? = null, var output: File? = null, var error: String? = null)
    private val items = mutableListOf<ImageItem>()
    private lateinit var adapter: ImageAdapter
    private var busy = false
    private var encrypt = true
    private var folders = mutableListOf<Uri>()
    private val formats = arrayOf("jpg", "jpeg", "png", "webp", "bmp", "gif", "heic", "heif")
    private var enabled = formats.toSet()
    private val pick = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) begin(uris.distinct().map { u -> ImageItem(u, DocumentFile.fromSingleUri(this,u)?.name ?: "image") })
    }
    private lateinit var tree: androidx.activity.result.ActivityResultLauncher<Uri?>
    private fun registerTreePicker() {
        tree = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) { }
            if (uri !in folders) folders.add(uri)
            AlertDialog.Builder(this).setTitle("已选择 ${folders.size} 个文件夹")
                .setPositiveButton("导入") { _, _ -> importFolders() }
                .setNeutralButton("继续添加") { _, _ -> tree.launch(null) }
                .setNegativeButton("取消") { _, _ -> folders.clear() }.show()
        }
    }
    }
    private val destination = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) saveResults(3, uri)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        registerTreePicker()
        b = ActivityMainBinding.inflate(layoutInflater); setContentView(b.root)
        adapter = ImageAdapter(items) { preview(it) }
        b.recyclerView.layoutManager = LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        b.recyclerView.adapter = adapter
        b.btnMultiObfuscate.setOnClickListener { encrypt = true; pick.launch(arrayOf("image/*")) }
        b.btnMultiDeobfuscate.setOnClickListener { encrypt = false; pick.launch(arrayOf("image/*")) }
        b.btnFolderObfuscate.setOnClickListener { chooseFolders(true) }
        b.btnFolderDeobfuscate.setOnClickListener { chooseFolders(false) }
        b.btnSave.setOnClickListener { chooseSave() }
        b.btnClear.setOnClickListener { clearItems(); b.tvStatus.text = "淆生器 v1.0.5" }
        b.etKey.setText("1.0"); b.tvStatus.text = "淆生器 v1.0.5 · 并行处理"
    }
    private fun chooseFolders(mode: Boolean) {
        encrypt = mode; folders.clear()
        val checked = BooleanArray(formats.size) { formats[it] in enabled }
        AlertDialog.Builder(this).setTitle("选择图片格式")
            .setMultiChoiceItems(formats, checked) { _, i, v -> checked[i] = v }
            .setPositiveButton("选择文件夹") { _, _ ->
                enabled = formats.filterIndexed { i, _ -> checked[i] }.toSet()
                if (enabled.isNotEmpty()) tree.launch(null) else toast("请选择格式")
            }.setNegativeButton("取消", null).show()
    }
    private fun importFolders() {
        val selected = folders.toList(); folders.clear(); setBusy(true)
        lifecycleScope.launch {
            try {
                val found = withContext(Dispatchers.IO) {
                    val out = mutableListOf<ImageItem>(); val seen = mutableSetOf<String>()
                    val queue = java.util.ArrayDeque<DocumentFile>()
                    selected.forEach { DocumentFile.fromTreeUri(this@MainActivity,it)?.let(queue::add) }
                    while (queue.isNotEmpty()) {
                        val dir = queue.removeFirst()
                        if (!seen.add(dir.uri.toString())) continue
                        for (f in dir.listFiles()) {
                            if (f.isDirectory) queue.add(f)
                            else if (f.isFile && f.name?.substringAfterLast('.', "")?.lowercase() in enabled)
                                out.add(ImageItem(f.uri, f.name ?: "image", dir.uri))
                        }
                    }; out.distinctBy { it.uri.toString() }
                }
                if (found.isEmpty()) { setBusy(false); toast("未找到图片") } else { setBusy(false); begin(found) }
            } catch (e: CancellationException) { throw e } catch (e: Exception) { setBusy(false); toast("扫描失败：${e.message}") }
        }
    }
    private fun clearItems() {
        b.previewImage.setImageDrawable(null)
        items.forEach { it.output?.delete() }; items.clear(); adapter.notifyDataSetChanged()
    }
    private fun setBusy(v: Boolean) {
        busy = v; b.progressBar.visibility = if (v) View.VISIBLE else View.GONE
        listOf(b.btnMultiObfuscate,b.btnMultiDeobfuscate,b.btnFolderObfuscate,b.btnFolderDeobfuscate,b.btnSave,b.btnClear,b.etKey).forEach { it.isEnabled = !v }
    }
    private fun begin(list: List<ImageItem>) {
        if (busy) return
        val key = b.etKey.text.toString().toDoubleOrNull()
        if (key == null || !key.isFinite() || key <= 0 || key > 1.618034) {
            toast("请输入有效密钥：大于 0 且不超过 1.618034"); return
        }
        clearItems(); items.addAll(list); adapter.notifyDataSetChanged(); preview(0)
        val mode = encrypt; setBusy(true)
        val heap = Runtime.getRuntime().maxMemory()
        val budget = (heap * 0.65).toLong().coerceAtLeast(16L * 1024 * 1024)
        lifecycleScope.launch {
            var completed = 0
            try {
                for (i in items.indices) {
                    val item = items[i]
                    b.tvStatus.text = "正在处理 ${i + 1}/${items.size}：${item.name}"
                    val failure = withContext(Dispatchers.IO) {
                        var src: Bitmap? = null
                        var result: Bitmap? = null
                        var tmp: File? = null
                        try {
                            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                            val pixels = opts.outWidth.toLong() * opts.outHeight
                            require(opts.outWidth > 0 && opts.outHeight > 0 && pixels <= Int.MAX_VALUE) { "无法识别图片尺寸" }
                            val need = pixels * 24L + 8L * 1024 * 1024
                            require(need <= budget) { "原图超出内存预算，请使用内存更大的设备" }
                            src = contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it) } ?: error("无法读取图片")
                            require(src.width == opts.outWidth && src.height == opts.outHeight) { "解码尺寸与原图不一致" }
                            result = ImageProcessor.process(src, mode, key)
                            tmp = File.createTempFile("result_", ".png", cacheDir)
                            tmp.outputStream().use { check(result.compress(Bitmap.CompressFormat.PNG, 100, it)) { "保存结果失败" } }
                            item.output = tmp; tmp = null
                            null
                        } catch (e: CancellationException) { throw e
                        } catch (e: OutOfMemoryError) { "内存不足"
                        } catch (e: Exception) { e.message ?: "处理失败"
                        } finally {
                            tmp?.delete()
                            if (result !== src) result?.recycle()
                            src?.recycle()
                        }
                    }
                    if (failure != null) {
                        item.error = failure
                        adapter.notifyItemChanged(i)
                        b.tvStatus.text = "已停止：${item.name} · $failure；后续图片未处理"
                        toast("处理失败，已停止；后续图片未处理")
                        return@launch
                    }
                    item.error = null
                    // A decoded PNG alone does not prove that the key or algorithm matched.
                    // Require visual approval before advancing to the next decryption.
                    if (!mode) {
                        val accepted = reviewResult(item, i + 1, items.size)
                        if (!accepted) {
                            item.error = "未确认还原成功，已停止"
                            adapter.notifyItemChanged(i)
                            b.tvStatus.text = "已停止：${item.name}；后续图片未处理"
                            return@launch
                        }
                    }
                    completed++
                    adapter.notifyItemChanged(i)
                }
                b.tvStatus.text = "处理完成 $completed/${items.size} 张"
                toast(b.tvStatus.text.toString())
            } finally { setBusy(false) }
        }
    }
    private suspend fun reviewResult(item: ImageItem, number: Int, total: Int): Boolean {
        val file = item.output ?: return false
        val bmp = withContext(Dispatchers.IO) {
            try { thumbnailFile(file.absolutePath, 1200) }
            catch (_: Exception) { null }
            catch (_: OutOfMemoryError) { null }
        }
        if (bmp == null) return false
        return suspendCancellableCoroutine { continuation ->
            val image = android.widget.ImageView(this).apply {
                adjustViewBounds = true
                scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                setImageBitmap(bmp)
            }
            val dialog = AlertDialog.Builder(this)
                .setTitle("确认解淆结果 $number/$total")
                .setMessage("${item.name}\\n请检查画面是否已正确还原。确认后才处理下一张。")
                .setView(image)
                .setPositiveButton("成功，继续") { _, _ ->
                    if (continuation.isActive) continuation.resume(true)
                }
                .setNegativeButton("失败，停止") { _, _ ->
                    if (continuation.isActive) continuation.resume(false)
                }
                .create()
            dialog.setOnCancelListener {
                if (continuation.isActive) continuation.resume(false)
            }
            continuation.invokeOnCancellation { runOnUiThread { dialog.dismiss() } }
            dialog.show()
        }
    }
    private fun preview(i: Int) {
        val item = items.getOrNull(i) ?: return
        val bmp = try { if (item.output != null) thumbnailFile(item.output!!.absolutePath, 900) else thumbnailUri(contentResolver,item.uri,900) } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
        b.previewImage.setImageBitmap(bmp)
        b.tvStatus.text = item.name + (item.error?.let { " · $it" } ?: "")
    }
    private fun chooseSave() {
        if (items.none { it.output != null }) { toast("没有可保存的结果"); return }
        val options = arrayOf("原文件夹替换原图（覆盖，无法撤销）", "原文件夹另存为 名称(1).png", "合并到选择的文件夹")
        AlertDialog.Builder(this).setTitle("保存方式").setItems(options) { _, i ->
            if (i == 2) destination.launch(null)
            else if (items.any { it.output != null && it.parent == null }) toast("原文件夹模式请通过文件夹导入，以获得写入权限")
            else if (i == 0) AlertDialog.Builder(this).setTitle("确认覆盖原图？").setMessage("原图将被替换。非 PNG 格式将重新编码，可能损失画质。建议先备份。")
                .setPositiveButton("确认覆盖") { _, _ -> saveResults(1,null) }.setNegativeButton("取消",null).show()
            else saveResults(2,null)
        }.show()
    }
    private fun saveResults(mode: Int, dest: Uri?) {
        if (busy) return
        setBusy(true)
        lifecycleScope.launch {
            try {
                val counts = withContext(Dispatchers.IO) {
                    var ok = 0; var fail = 0
                    for (item in items) {
                        val file = item.output ?: continue
                        try {
                            if (mode == 1) {
                                val ext = item.name.substringAfterLast('.', "").lowercase()
                                val format = when (ext) {
                                    "png" -> Bitmap.CompressFormat.PNG
                                    "jpg", "jpeg" -> Bitmap.CompressFormat.JPEG
                                    "webp" -> if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP
                                    else -> error("此格式不支持覆盖，请另存 PNG")
                                }
                                var staged: File? = null
                                try {
                                    val source = if (ext == "png") file else {
                                        staged = File.createTempFile("encoded_", ".tmp", cacheDir)
                                        val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: error("读取结果失败")
                                        try { staged!!.outputStream().use { check(bitmap.compress(format, 100, it)) } } finally { bitmap.recycle() }
                                        staged!!
                                    }
                                    contentResolver.openOutputStream(item.uri,"wt")?.use { out -> source.inputStream().use { it.copyTo(out) } } ?: error("无写入权限")
                                } finally { staged?.delete() }
                            } else {
                                val parent = DocumentFile.fromTreeUri(this@MainActivity, if (mode == 3) dest!! else item.parent!!) ?: error("无文件夹权限")
                                val base = item.name.substringBeforeLast('.',item.name)
                                var n = 1; var name = if (mode == 2) "$base($n).png" else "$base.png"
                                while (parent.findFile(name) != null) { n++; name = "$base($n).png" }
                                val doc = parent.createFile("image/png",name) ?: error("无法创建文件")
                                try { contentResolver.openOutputStream(doc.uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } ?: error("无法写入") }
                                catch (e: Exception) { doc.delete(); throw e }
                            }; ok++
                        } catch (e: CancellationException) { throw e } catch (e: Exception) { fail++; item.error = "保存失败：${e.message}" }
                    }; ok to fail
                }
                adapter.notifyDataSetChanged(); b.tvStatus.text = "保存成功 ${counts.first} 张，失败 ${counts.second} 张"; toast(b.tvStatus.text.toString())
            } finally { setBusy(false) }
        }
    }
    private fun toast(s: String) = Toast.makeText(this,s,Toast.LENGTH_LONG).show()
}
