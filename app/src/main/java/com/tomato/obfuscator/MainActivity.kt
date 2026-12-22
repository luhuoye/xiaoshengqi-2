package com.tomato.obfuscator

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
import androidx.appcompat.app.AppCompatActivity
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.tomato.obfuscator.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val imageList = mutableListOf<ImageItem>()
    private lateinit var adapter: ImageAdapter

    private var currentKey: Double = 1.0

    data class ImageItem(
        val uri: Uri,
        var bitmap: Bitmap? = null,
        var original: Bitmap? = null,
        var name: String = ""
    )

    // 多选图片
    private val pickImages = registerForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) addUris(uris)
    }

    // 选择文件夹
    private val pickFolder = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        treeUri ?: return@registerForActivityResult
        contentResolver.takePersistableUriPermission(
            treeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        loadFromFolder(treeUri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = ImageAdapter(imageList) { position ->
            // 点击缩略图切换大图预览
            showPreview(position)
        }
        binding.recyclerView.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.recyclerView.adapter = adapter

        binding.btnSelectFolder.setOnClickListener { pickFolder.launch(null) }
        binding.btnAddImages.setOnClickListener { pickImages.launch("image/*") }
        binding.btnObfuscate.setOnClickListener { processAll(encrypt = true) }
        binding.btnDeobfuscate.setOnClickListener { processAll(encrypt = false) }
        binding.btnSave.setOnClickListener { saveAll() }
        binding.btnClear.setOnClickListener {
            imageList.forEach { it.bitmap?.recycle(); it.original?.recycle() }
            imageList.clear()
            adapter.notifyDataSetChanged()
            binding.previewImage.setImageDrawable(null)
            binding.tvStatus.text = "已清空"
        }

        binding.etKey.setText("1.0")
    }

    private fun addUris(uris: List<Uri>) {
        lifecycleScope.launch {
            binding.progressBar.visibility = View.VISIBLE
            val newItems = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    val bmp = loadBitmap(uri) ?: return@mapNotNull null
                    val name = DocumentFile.fromSingleUri(this@MainActivity, uri)?.name
                        ?: uri.lastPathSegment ?: "image"
                    ImageItem(uri, bmp, bmp.copy(bmp.config ?: Bitmap.Config.ARGB_8888, true), name)
                }
            }
            imageList.addAll(newItems)
            adapter.notifyDataSetChanged()
            if (imageList.isNotEmpty()) showPreview(imageList.size - 1)
            binding.progressBar.visibility = View.GONE
            binding.tvStatus.text = "已添加 ${newItems.size} 张，共 ${imageList.size} 张"
        }
    }

    private fun loadFromFolder(treeUri: Uri) {
        lifecycleScope.launch {
            binding.progressBar.visibility = View.VISIBLE
            val uris = withContext(Dispatchers.IO) {
                val root = DocumentFile.fromTreeUri(this@MainActivity, treeUri)
                    ?: return@withContext emptyList()
                root.listFiles()
                    .filter { it.isFile && (it.type?.startsWith("image/") == true) }
                    .sortedBy { it.name }
                    .map { it.uri }
            }
            binding.progressBar.visibility = View.GONE
            if (uris.isEmpty()) {
                Toast.makeText(this@MainActivity, "文件夹中没有图片", Toast.LENGTH_SHORT).show()
            } else {
                addUris(uris)
            }
        }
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

    private fun processAll(encrypt: Boolean) {
        if (imageList.isEmpty()) {
            Toast.makeText(this, "请先添加图片", Toast.LENGTH_SHORT).show()
            return
        }
        currentKey = binding.etKey.text.toString().toDoubleOrNull() ?: 1.0

        lifecycleScope.launch {
            binding.progressBar.visibility = View.VISIBLE
            binding.tvStatus.text = if (encrypt) "正在混淆…" else "正在解混淆…"
            withContext(Dispatchers.Default) {
                imageList.forEachIndexed { index, item ->
                    val src = item.bitmap ?: return@forEachIndexed
                    val result = ImageProcessor.process(src, encrypt, currentKey)
                    src.recycle()
                    item.bitmap = result
                    // 更新进度
                    withContext(Dispatchers.Main) {
                        binding.tvStatus.text =
                            "${if (encrypt) "混淆" else "解混淆"} ${index + 1}/${imageList.size}"
                        adapter.notifyItemChanged(index)
                    }
                }
            }
            binding.progressBar.visibility = View.GONE
            if (imageList.isNotEmpty()) showPreview(0)
            binding.tvStatus.text =
                if (encrypt) "混淆完成 (${imageList.size} 张)" else "解混淆完成 (${imageList.size} 张)"
            Toast.makeText(
                this@MainActivity,
                if (encrypt) "混淆完成" else "解混淆完成",
                Toast.LENGTH_SHORT
            ).show()
        }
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
                    val name = "tomato_${System.currentTimeMillis()}_${item.name}"
                    if (saveBitmap(bmp, name)) success++
                }
            }
            binding.progressBar.visibility = View.GONE
            Toast.makeText(this@MainActivity, "已保存 $success 张到相册", Toast.LENGTH_SHORT).show()
            binding.tvStatus.text = "已保存 $success 张"
        }
    }

    private fun saveBitmap(bitmap: Bitmap, displayName: String): Boolean {
        return try {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/TomatoObfuscator")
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
