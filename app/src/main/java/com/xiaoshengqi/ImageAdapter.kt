package com.xiaoshengqi

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.xiaoshengqi.databinding.ItemImageBinding

private fun sample(w: Int, h: Int, max: Int): Int {
    var s = 1
    while (w / s > max || h / s > max) s *= 2
    return s
}
fun thumbnailFile(path: String, max: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path,bounds)
    return BitmapFactory.decodeFile(path,BitmapFactory.Options().apply { inSampleSize = sample(bounds.outWidth,bounds.outHeight,max) })
}
fun thumbnailUri(resolver: ContentResolver, uri: Uri, max: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,bounds) }
    return resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply { inSampleSize = sample(bounds.outWidth,bounds.outHeight,max) }) }
}
class ImageAdapter(private val items: List<MainActivity.ImageItem>, private val click: (Int) -> Unit) : RecyclerView.Adapter<ImageAdapter.VH>() {
    class VH(val b: ItemImageBinding) : RecyclerView.ViewHolder(b.root)
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = VH(ItemImageBinding.inflate(LayoutInflater.from(parent.context),parent,false))
    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.b.ivThumb.setImageDrawable(null)
        val bmp = try { item.output?.let { thumbnailFile(it.absolutePath,128) } ?: thumbnailUri(holder.itemView.context.contentResolver,item.uri,128) } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
        holder.b.ivThumb.setImageBitmap(bmp); holder.b.tvName.text = if (item.error != null) "失败：${item.name}" else item.name
        holder.itemView.setOnClickListener { val i = holder.bindingAdapterPosition; if (i != RecyclerView.NO_POSITION) click(i) }
    }
    override fun getItemCount() = items.size
}
