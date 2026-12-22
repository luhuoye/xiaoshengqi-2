package com.tomato.obfuscator

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.tomato.obfuscator.databinding.ItemImageBinding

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
        holder.binding.ivThumb.setImageBitmap(item.bitmap)
        holder.binding.tvName.text = item.name.take(12)
        holder.itemView.setOnClickListener { onClick(position) }
    }

    override fun getItemCount() = items.size
}
