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
import androidx.appcompat.app.AppCompatActivity
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.xiaoshengqi.databinding.ActivityMainBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val imageList = mutableListOf<ImageItem>()
    private lateinit var adapter: ImageAdapter

    private var currentKey: Double = 1.0
    private var folderActionEncrypt: Boolean = true
    private var pendingMultiEncrypt: Boolean = true

    data class ImageItem(
        val uri: Uri,
        var bitmap: Bitmap? = null,
        var original: Bitmap? = null,
        var name: String = ""
    )

    private val pickImages = registerForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isEmpty()) return@registerForActivityResult
        addUrisAndProcess(uris, pendingMultiEncrypt)
    }

    private val pickFolder = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        treeUri ?: return@registerForActivityResult
        contentResolver.takePersistableUriPermission(
            treeUri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION
        )
        loadFromFolderAndProcess(treeUri, folderActionEncrypt)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        adapter = ImageAdapter(imageList) { position -> showPreview(position) }
        binding.recyclerView.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        binding.recyclerView.adapter = adapter

        binding.btnMultiObfuscate.setOnClickListener {
            pendingMultiEncrypt = true
            pickImages.launch("image/*")
        }
        binding.btnMultiDeobfuscate.setOnClickListener {
            pendingMultiEncrypt = false
            pickImages.launch("image/*")
        }
        binding.btnFolderObfuscate.setOnClickListener {
            folderActionEncrypt = true
            pickFolder.launch(null)
        }
        binding.btnFolderDeobfuscate.setOnClickListener {
            folderActionEncrypt = false
            pickFolder.launch(null)
        }

        binding.btnSave.setOnClickListener { saveAll() }
        binding.btnClear.setOnClickListener {
            imageList.forEach { it.bitmap?.recycle(); it.original?.recycle() }
            imageList.clear()
            adapter.notifyDataSetChanged()
            binding.previewImage.setImageDrawable(null)
            binding.tvStatus.text = "已清空 · 淆生器 v1.0.0"
        }

        binding.etKey.setText("1.0")
    }

    private fun addUrisAndProcess(uris: List<Uri>, encrypt: Boolean) {
        lifecycleScope.launch {
            binding.progressBar.visibility = View.VISIBLE
            binding.tvStatus.text = "正在加载图片…"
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

    private fun loadFromFolderAndProcess(treeUri: Uri, encrypt: Boolean) {
        lifecycleScope.launch {
            binding.progressBar.visibility = View.VISIBLE
            binding.tvStatus.text = "正在扫描文件夹…"
            currentKey = binding.etKey.text.toString().toDoubleOrNull() ?: 1.0

            val uris = withContext(Dispatchers.IO) {
                val root = DocumentFile.fromTreeUri(this@MainActivity, treeUri)
                    ?: return@withContext emptyList()
                root.listFiles()
                    .filter { it.isFile && (it.type?.startsWith("image/") == true) }
                    .sortedBy { it.name }
                    .map { it.uri }
            }

            if (uris.isEmpty()) {
                binding.progressBar.visibility = View.GONE
                Toast.makeText(this@MainActivity, "文件夹中没有图片", Toast.LENGTH_SHORT).show()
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
                Toast.makeText(this@MainActivity, "没有可用图片", Toast.LENGTH_SHORT).show()
                return@launch
            }

            binding.tvStatus.text = if (encrypt) "正在制淆…" else "正在解淆…"
            processLoaded(encrypt)
        }
    }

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
            binding.tvStatus.text = "已保存 $success 张 · 淆生器 v1.0.0"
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
