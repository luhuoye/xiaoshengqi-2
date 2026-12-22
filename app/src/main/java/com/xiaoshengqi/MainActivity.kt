package com.xiaoshengqi

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.xiaoshengqi.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val imageList = mutableListOf<ImageItem>()
    private lateinit var adapter: ImageAdapter

    private var currentKey: Double = 1.0
    private var folderActionEncrypt: Boolean = true
    private var pendingMultiEncrypt: Boolean = true

    /** 已选中的文件夹（支持多个） */
    private val selectedFolders = mutableListOf<Uri>()

    /** 当前启用的图片扩展名（小写，不含点） */
    private var enabledFormats: Set<String> = DEFAULT_FORMATS

    data class ImageItem(
        val uri: Uri,
        var bitmap: Bitmap? = null,
        var original: Bitmap? = null,
        var output: java.io.File? = null,
        var name: String = "",
        var parent: Uri? = null
    )

    companion object {
        val DEFAULT_FORMATS = setOf("jpg", "jpeg", "png", "webp", "bmp")
        val ALL_FORMATS = arrayOf("jpg", "jpeg", "png", "webp", "bmp", "gif", "heic", "heif")
    }

    // 多选图片
    private val pickImages = registerForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        addUrisAndProcess(uris, pendingMultiEncrypt)
    }

    // 选择文件夹（可多次添加）
    private val pickFolder = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        treeUri ?: return@registerForActivityResult
        try {
            contentResolver.takePersistableUriPermission(
                treeUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: SecurityException) { /* 部分设备可能不支持持久化 */ }
        selectedFolders.add(treeUri)
        showFolderContinueDialog()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = ImageAdapter(imageList) { position -> showPreview(position) }
        binding.recyclerView.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.recyclerView.adapter = adapter

        // 多图制淆 / 多图解淆（系统多选）
        binding.btnMultiObfuscate.setOnClickListener {
            pendingMultiEncrypt = true
            pickImages.launch("image/*")
        }
        binding.btnMultiDeobfuscate.setOnClickListener {
            pendingMultiEncrypt = false
            pickImages.launch("image/*")
        }

        // 文件夹制淆 / 文件夹解淆：先选格式，再选文件夹（可多选）
        binding.btnFolderObfuscate.setOnClickListener {
            folderActionEncrypt = true
            selectedFolders.clear()
            showFormatFilterDialog {
                pickFolder.launch(null)
            }
        }
        binding.btnFolderDeobfuscate.setOnClickListener {
            folderActionEncrypt = false
            selectedFolders.clear()
            showFormatFilterDialog {
                pickFolder.launch(null)
            }
        }

        binding.btnSave.setOnClickListener { saveAll() }
        binding.btnClear.setOnClickListener {
            imageList.forEach { it.output?.delete() }
            imageList.clear()
            selectedFolders.clear()
            adapter.notifyDataSetChanged()
            binding.previewImage.setImageDrawable(null)
            binding.tvStatus.text = "已清空 · 淆生器 v1.0.3"
        }

        binding.etKey.setText("1.0")
        binding.tvStatus.text = "淆生器 v1.0.3 · 完全离线"
    }

    // ─────────────────── 格式筛选 ───────────────────

    private fun showFormatFilterDialog(onConfirm: () -> Unit) {
        val checked = BooleanArray(ALL_FORMATS.size) { ALL_FORMATS[it] in enabledFormats }
        AlertDialog.Builder(this)
            .setTitle("选择要处理的图片格式")
            .setMultiChoiceItems(ALL_FORMATS, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton("确定") { _, _ ->
                val selected = ALL_FORMATS.filterIndexed { i, _ -> checked[i] }.toSet()
                if (selected.isEmpty()) {
                    Toast.makeText(this, "请至少选择一种格式", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                enabledFormats = selected
                onConfirm()
            }
            .setNegativeButton("取消", null)
            .show()
    }

    // ─────────────────── 多文件夹 ───────────────────

    private fun showFolderContinueDialog() {
        val count = selectedFolders.size
        AlertDialog.Builder(this)
            .setTitle("已选择 $count 个文件夹")
            .setMessage("可继续添加更多文件夹（含嵌套子文件夹会自动递归扫描）\n\n当前格式：${enabledFormats.joinToString(", ")}")
            .setPositiveButton("开始处理") { _, _ ->
                loadFromFoldersAndProcess(folderActionEncrypt)
            }
            .setNeutralButton("继续添加文件夹") { _, _ ->
                pickFolder.launch(null)
            }
            .setNegativeButton("取消") { _, _ ->
                selectedFolders.clear()
            }
            .setCancelable(false)
            .show()
    }

    // ─────────────────── 多图处理 ───────────────────

    private fun addUrisAndProcess(uris: List<Uri>, encrypt: Boolean) {
        confirmImport(uris, encrypt)
    }

    private fun loadFromFoldersAndProcess(encrypt: Boolean) {
        val folders = selectedFolders.toList()
        selectedFolders.clear()
        if (busy) return
        setBusy(true)
        lifecycleScope.launch {
            try {
                val uris = withContext(Dispatchers.IO) {
                    parents.clear()
                    folders.flatMap { tree ->
                        DocumentFile.fromTreeUri(this@MainActivity, tree)?.let {
                            collectImagesRecursive(it)
                        } ?: emptyList()
                    }.distinctBy { it.toString() }
                }
                if (uris.isEmpty()) {
                    Toast.makeText(this@MainActivity, "未找到图片", Toast.LENGTH_LONG).show()
                } else confirmImport(uris, encrypt)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) {
                android.util.Log.e("XiaoShengQi", "Folder processing failed", e)
                Toast.makeText(this@MainActivity, "文件夹处理失败", Toast.LENGTH_LONG).show()
            } finally { setBusy(false) }
        }
    }

    private val parents = mutableMapOf<String, Uri>()
    private var busy = false
    private fun setBusy(value: Boolean) {
        busy = value
        binding.progressBar.visibility = if (value) View.VISIBLE else View.GONE
        listOf(binding.btnMultiObfuscate, binding.btnMultiDeobfuscate,
            binding.btnFolderObfuscate, binding.btnFolderDeobfuscate,
            binding.btnSave, binding.btnClear, binding.etKey).forEach { it.isEnabled = !value }
    }

    private fun confirmImport(uris: List<Uri>, encrypt: Boolean) {
        if (uris.isEmpty()) return
        val names = uris.map { uri ->
            DocumentFile.fromSingleUri(this, uri)?.name ?: uri.lastPathSegment ?: "图片"
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle("已导入 ${uris.size} 张 · 点击名称预览")
            .setItems(names) { _, index ->
                val image = android.widget.ImageView(this).apply {
                    adjustViewBounds = true
                    scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                    try {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            val source = ImageDecoder.createSource(contentResolver, uris[index])
                            setImageBitmap(ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                                val longest = maxOf(info.size.width, info.size.height)
                                if (longest > 1600) decoder.setTargetSampleSize((longest + 1599) / 1600)
                            })
                        } else setImageURI(uris[index])
                    } catch (e: Exception) { android.util.Log.e("XiaoShengQi", "预览失败", e) }
                }
                AlertDialog.Builder(this).setTitle(names[index]).setView(image)
                    .setPositiveButton("返回列表") { _, _ -> confirmImport(uris, encrypt) }.show()
            }.setPositiveButton("开始处理") { _, _ -> startBatch(uris, encrypt) }
            .setNegativeButton("取消", null).show()
    }

    private fun startBatch(uris: List<Uri>, encrypt: Boolean) {
        if (busy) return
        setBusy(true)
        lifecycleScope.launch {
            try { processBatch(uris, encrypt)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) {
                android.util.Log.e("XiaoShengQi", "Batch failed", e)
                Toast.makeText(this@MainActivity, "处理失败，请重试", Toast.LENGTH_LONG).show()
            } finally { setBusy(false) }
        }
    }

    private suspend fun processBatch(uris: List<Uri>, encrypt: Boolean) {
        val key = binding.etKey.text.toString().toDoubleOrNull()?.takeIf { it.isFinite() } ?: 1.0
        binding.previewImage.setImageDrawable(null)
        imageList.forEach { it.output?.delete() }
        imageList.clear()
        adapter.notifyDataSetChanged()
        val unique = uris.distinctBy { it.toString() }
        val next = AtomicInteger(0)
        val stopped = AtomicBoolean(false)
        val completed = arrayOfNulls<ImageItem>(unique.size)
        val done = AtomicInteger(0)
        coroutineScope {
            (0 until minOf(10, unique.size)).map { worker ->
                async(Dispatchers.IO) {
                    try {
                        while (!stopped.get()) {
                            val index = next.getAndIncrement()
                            if (index >= unique.size) break
                            val uri = unique[index]
                            var src: Bitmap? = null
                            var result: Bitmap? = null
                            var file: java.io.File? = null
                            try {
                                val name = DocumentFile.fromSingleUri(this@MainActivity, uri)?.name
                                    ?: uri.lastPathSegment ?: "image"
                                src = loadBitmap(uri) ?: throw java.io.IOException("无法读取图片")
                                result = ImageProcessor.process(src, encrypt, key)
                                file = java.io.File.createTempFile("processed_", ".png", cacheDir)
                                file.outputStream().use { out ->
                                    check(result.compress(Bitmap.CompressFormat.PNG, 100, out))
                                }
                                completed[index] = ImageItem(uri = uri, output = file, name = name,
                                    parent = parents[uri.toString()])
                                val count = done.incrementAndGet()
                                withContext(Dispatchers.Main) {
                                    binding.tvStatus.text = "处理进度 $count/${unique.size} · 工具 ${worker + 1}"
                                }
                            } catch (e: kotlinx.coroutines.CancellationException) { throw e
                            } catch (e: Exception) {
                                file?.delete(); stopped.set(true)
                                android.util.Log.e("XiaoShengQi", "处理失败: $uri", e)
                            } catch (e: OutOfMemoryError) {
                                file?.delete(); stopped.set(true)
                                android.util.Log.e("XiaoShengQi", "内存不足: $uri", e)
                            } finally {
                                if (result !== src) result?.recycle()
                                src?.recycle()
                                GilbertCurve.clearCache()
                            }
                        }
                    } finally { GilbertCurve.clearCache() }
                }
            }.awaitAll()
        }
        completed.filterNotNull().forEach { imageList.add(it) }
        adapter.notifyDataSetChanged()
        if (imageList.isNotEmpty()) showPreview(0)
        binding.tvStatus.text = "完成 ${imageList.size}/${unique.size} 张" +
            if (stopped.get()) " · 发生错误，已停止分配任务" else ""
    }

    /** 递归收集文件夹及所有子文件夹中的图片 */
    private fun collectImagesRecursive(dir: DocumentFile): List<Uri> {
        val result = mutableListOf<Uri>()
        val files = try {
            dir.listFiles()
        } catch (_: Exception) {
            return result
        }
        for (f in files) {
            when {
                f.isDirectory -> result += collectImagesRecursive(f)
                f.isFile && isAllowedImage(f) -> { parents[f.uri.toString()] = dir.uri; result += f.uri }
            }
        }
        return result
    }

    private fun isAllowedImage(file: DocumentFile): Boolean {
        val name = file.name?.lowercase(Locale.US) ?: return false
        val ext = name.substringAfterLast('.', "")
        if (ext in enabledFormats) return true
        // 兜底：MIME
        val mime = file.type?.lowercase(Locale.US) ?: return false
        if (!mime.startsWith("image/")) return false
        val mimeExt = mime.substringAfter('/')
        return mimeExt in enabledFormats ||
            (mimeExt == "jpeg" && "jpg" in enabledFormats) ||
            (mimeExt == "jpg" && "jpeg" in enabledFormats)
    }

    // ─────────────────── 核心处理 ───────────────────

    private fun loadBitmap(uri: Uri): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
                    decoder.isMutableRequired = true
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                contentResolver.openInputStream(uri)?.use { input: InputStream ->
                    BitmapFactory.decodeStream(input)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun showPreview(position: Int) {
        if (position !in imageList.indices) return
        val item = imageList[position]
        val file = item.output
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        if (file != null) {
            BitmapFactory.decodeFile(file.absolutePath, opts)
            var sample = 1
            while (opts.outWidth / sample > 1600 || opts.outHeight / sample > 1600) sample *= 2
            binding.previewImage.setImageBitmap(BitmapFactory.decodeFile(file.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = sample }))
        } else {
            binding.previewImage.setImageDrawable(null)
        }
        binding.tvStatus.text = "${item.name}  (${opts.outWidth}×${opts.outHeight})"
    }

    private fun saveAll() {
        if (busy || imageList.isEmpty()) return
        val choices = arrayOf("替换原图（位置不变）", "原文件夹另存（名称加编号）", "合并到一个文件夹")
        AlertDialog.Builder(this).setTitle("选择保存方式")
            .setItems(choices) { _, mode ->
                if (mode == 2) { saveMode = 2; destinationPicker.launch(null) }
                else if (imageList.any { it.parent == null }) {
                    Toast.makeText(this, "请通过文件夹导入以取得原文件夹写入权限", Toast.LENGTH_LONG).show()
                } else if (mode == 0) {
                    AlertDialog.Builder(this).setTitle("确认替换原图？")
                        .setMessage("此操作会覆盖原图，请先备份。")
                        .setPositiveButton("确认替换") { _, _ -> saveBatch(0, null) }
                        .setNegativeButton("取消", null).show()
                } else saveBatch(1, null)
            }.show()
    }

    private var saveMode = 2
    private val destinationPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) saveBatch(2, uri)
    }

    private fun saveBatch(mode: Int, destination: Uri?) {
        if (busy) return
        setBusy(true)
        lifecycleScope.launch {
            var success = 0
            try {
                for (item in imageList) {
                    val ok = withContext(Dispatchers.IO) {
                        try {
                            val file = item.output ?: return@withContext false
                            val parent = if (mode == 2) destination else item.parent
                            val dir = parent?.let { DocumentFile.fromTreeUri(this@MainActivity, it) }
                                ?: throw java.io.IOException("无法访问目标文件夹")
                            val original = DocumentFile.fromSingleUri(this@MainActivity, item.uri)
                            val base = item.name.substringBeforeLast('.')
                            val target = if (mode == 0) {
                                require(original != null && original.canWrite()) { "原图不可写" }
                                // 原位置覆盖仅允许 PNG，避免将 PNG 数据写入 JPEG 等格式文件。
                                require(item.name.endsWith(".png", true)) { "覆盖仅支持 PNG，请选择另存" }
                                original
                            } else {
                                var n = 1
                                var name = if (mode == 1) "$base ($n).png" else "$base.png"
                                while (dir.findFile(name) != null) {
                                    n++; name = "$base ($n).png"
                                }
                                dir.createFile("image/png", name) ?: throw java.io.IOException("创建文件失败")
                            }
                            val stream = contentResolver.openOutputStream(target.uri, "wt")
                                ?: throw java.io.IOException("无法写入")
                            stream.use { out -> file.inputStream().use { it.copyTo(out) } }
                            true
                        } catch (e: Exception) {
                            android.util.Log.e("XiaoShengQi", "保存失败: ${item.name}", e); false
                        }
                    }
                    if (!ok) break
                    success++
                }
                binding.tvStatus.text = "已保存 $success/${imageList.size} 张；失败时停止"
                Toast.makeText(this@MainActivity, binding.tvStatus.text, Toast.LENGTH_LONG).show()
            } finally { setBusy(false) }
        }
    }

    private fun saveFile(file: java.io.File, displayName: String): Boolean {
        var uri: Uri? = null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/XiaoShengQi")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            val out = contentResolver.openOutputStream(uri) ?: throw java.io.IOException("无法打开输出")
            out.use { dest -> file.inputStream().use { it.copyTo(dest) } }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
            }
            true
        } catch (e: Exception) {
            uri?.let { try { contentResolver.delete(it, null, null) } catch (_: Exception) {} }
            android.util.Log.e("XiaoShengQi", "Save failed", e)
            false
        }
    }
}
