package com.xiaoshengqi

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.xiaoshengqi.databinding.ItemImageBinding

class ImageAdapter(
    private val items: List<MainActivity.ImageItem>,
    private val onClick: (Int) -> Unit
) : RecyclerView.Adapter<ImageAdapter.VH>() {

    class VH(val binding: ItemImageBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val binding = ItemImageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(binding)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val path = item.output?.absolutePath
        if (path != null) {
            android.graphics.BitmapFactory.decodeFile(path, options)
            var sample = 1
            while (options.outWidth / sample > 160 || options.outHeight / sample > 160) sample *= 2
            val thumb = android.graphics.BitmapFactory.decodeFile(path,
                android.graphics.BitmapFactory.Options().apply { inSampleSize = sample })
            holder.binding.ivThumb.setImageBitmap(thumb)
        } else holder.binding.ivThumb.setImageDrawable(null)
        holder.binding.tvName.text = item.name.take(12)
        holder.itemView.setOnClickListener { onClick(position) }
    }

    override fun getItemCount() = items.size
}
