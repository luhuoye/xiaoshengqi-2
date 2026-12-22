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
        var name: String = ""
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
                Intent.FLAG_GRANT_READ_URI_PERMISSION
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
            imageList.forEach { it.bitmap?.recycle(); it.original?.recycle() }
            imageList.clear()
            selectedFolders.clear()
            adapter.notifyDataSetChanged()
            binding.previewImage.setImageDrawable(null)
            binding.tvStatus.text = "已清空 · 淆生器 v1.0.1"
        }

        binding.etKey.setText("1.0")
        binding.tvStatus.text = "淆生器 v1.0.1 · 完全离线"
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
        lifecycleScope.launch {
            binding.progressBar.visibility = View.VISIBLE
            binding.tvStatus.text = "正在加载 ${uris.size} 张图片…"
            currentKey = binding.etKey.text.toString().toDoubleOrNull() ?: 1.0

            val newItems = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    val bmp = loadBitmap(uri) ?: return@mapNotNull null
                    val name = DocumentFile.fromSingleUri(this@MainActivity, uri)?.name
                        ?: uri.lastPathSegment ?: "image"
                    ImageItem(uri, bmp, bmp.copy(bmp.config ?: Bitmap.Config.ARGB_8888, true), name)
                }
            }
            imageList.clear()
            imageList.addAll(newItems)
            adapter.notifyDataSetChanged()

            if (imageList.isEmpty()) {
                binding.progressBar.visibility = View.GONE
                Toast.makeText(this@MainActivity, "没有可用图片", Toast.LENGTH_SHORT).show()
                return@launch
            }

            binding.tvStatus.text = if (encrypt) "正在制淆…" else "正在解淆…"
            processLoaded(encrypt)
        }
    }

    // ─────────────────── 文件夹（多选 + 递归） ───────────────────

    private fun loadFromFoldersAndProcess(encrypt: Boolean) {
        lifecycleScope.launch {
            binding.progressBar.visibility = View.VISIBLE
            binding.tvStatus.text = "正在扫描 ${selectedFolders.size} 个文件夹（含嵌套）…"
            currentKey = binding.etKey.text.toString().toDoubleOrNull() ?: 1.0

            val uris = withContext(Dispatchers.IO) {
                val all = mutableListOf<Uri>()
                selectedFolders.forEach { treeUri ->
                    val root = DocumentFile.fromTreeUri(this@MainActivity, treeUri) ?: return@forEach
                    all += collectImagesRecursive(root)
                }
                all.distinctBy { it.toString() }
            }

            selectedFolders.clear()

            if (uris.isEmpty()) {
                binding.progressBar.visibility = View.GONE
                Toast.makeText(
                    this@MainActivity,
                    "未找到符合格式的图片（${enabledFormats.joinToString(",")}）",
                    Toast.LENGTH_LONG
                ).show()
                return@launch
            }

            binding.tvStatus.text = "正在加载 ${uris.size} 张图片…"
            val newItems = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    val bmp = loadBitmap(uri) ?: return@mapNotNull null
                    val name = DocumentFile.fromSingleUri(this@MainActivity, uri)?.name
                        ?: uri.lastPathSegment ?: "image"
                    ImageItem(uri, bmp, bmp.copy(bmp.config ?: Bitmap.Config.ARGB_8888, true), name)
                }
            }
            imageList.clear()
            imageList.addAll(newItems)
            adapter.notifyDataSetChanged()

            if (imageList.isEmpty()) {
                binding.progressBar.visibility = View.GONE
                Toast.makeText(this@MainActivity, "图片加载失败", Toast.LENGTH_SHORT).show()
                return@launch
            }

            binding.tvStatus.text = if (encrypt) "正在制淆…" else "正在解淆…"
            processLoaded(encrypt)
        }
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
                f.isFile && isAllowedImage(f) -> result += f.uri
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

    private suspend fun processLoaded(encrypt: Boolean) {
        withContext(Dispatchers.Default) {
            imageList.forEachIndexed { index, item ->
                val src = item.bitmap ?: return@forEachIndexed
                val result = ImageProcessor.process(src, encrypt, currentKey)
                src.recycle()
                item.bitmap = result
                withContext(Dispatchers.Main) {
                    binding.tvStatus.text =
                        "${if (encrypt) "制淆" else "解淆"} ${index + 1}/${imageList.size}"
                    adapter.notifyItemChanged(index)
                }
            }
        }
        binding.progressBar.visibility = View.GONE
        if (imageList.isNotEmpty()) showPreview(0)
        val msg = if (encrypt) "制淆完成 (${imageList.size} 张)" else "解淆完成 (${imageList.size} 张)"
        binding.tvStatus.text = msg
        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
    }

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
        binding.previewImage.setImageBitmap(item.bitmap)
        binding.tvStatus.text = "${item.name}  (${item.bitmap?.width}×${item.bitmap?.height})"
    }

    private fun saveAll() {
        if (imageList.isEmpty()) {
            Toast.makeText(this, "没有可保存的图片", Toast.LENGTH_SHORT).show()
            return
        }
        lifecycleScope.launch {
            binding.progressBar.visibility = View.VISIBLE
            var success = 0
            withContext(Dispatchers.IO) {
                imageList.forEach { item ->
                    val bmp = item.bitmap ?: return@forEach
                    val name = "xiaoshengqi_${System.currentTimeMillis()}_${item.name}"
                    if (saveBitmap(bmp, name)) success++
                }
            }
            binding.progressBar.visibility = View.GONE
            Toast.makeText(this@MainActivity, "已保存 $success 张到相册", Toast.LENGTH_SHORT).show()
            binding.tvStatus.text = "已保存 $success 张 · 淆生器 v1.0.1"
        }
    }

    private fun saveBitmap(bitmap: Bitmap, displayName: String): Boolean {
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        Environment.DIRECTORY_PICTURES + "/XiaoShengQi"
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return false
            contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                contentResolver.update(uri, values, null, null)
            }
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }
}
