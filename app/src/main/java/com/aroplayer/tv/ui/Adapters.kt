package com.aroplayer.tv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.aroplayer.tv.R
import com.aroplayer.tv.data.Channel

class CategoryAdapter(
    private val onPick: (Int, String) -> Unit
) : RecyclerView.Adapter<CategoryAdapter.VH>() {

    private val items = ArrayList<String>()
    private var selected = 0

    fun submit(list: List<String>) {
        items.clear()
        items.addAll(list)
        if (selected >= items.size) selected = 0
        notifyDataSetChanged()
    }

    fun select(index: Int) {
        if (index !in items.indices) return
        val old = selected
        selected = index
        notifyItemChanged(old)
        notifyItemChanged(selected)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_category, parent, false)
        return VH(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.text.text = items[position]
        holder.itemView.isSelected = position == selected
        holder.itemView.setOnClickListener { onPick(position, items[position]) }
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val text: TextView = view as TextView
    }
}

class ChannelAdapter(
    private val onPick: (Int, Channel) -> Unit
) : RecyclerView.Adapter<ChannelAdapter.VH>() {

    private val items = ArrayList<Channel>()
    private var selected = -1

    fun submit(list: List<Channel>) {
        items.clear()
        items.addAll(list)
        selected = -1
        notifyDataSetChanged()
    }

    fun select(index: Int) {
        if (index !in items.indices) return
        val old = selected
        selected = index
        if (old in items.indices) notifyItemChanged(old)
        notifyItemChanged(selected)
    }

    fun channelAt(index: Int): Channel? = items.getOrNull(index)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_channel, parent, false)
        return VH(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.index.text = (position + 1).toString()
        holder.name.text = items[position].name
        holder.itemView.isSelected = position == selected
        holder.itemView.setOnClickListener { onPick(position, items[position]) }
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val index: TextView = view.findViewById(R.id.channelIndex)
        val name: TextView = view.findViewById(R.id.channelName)
    }
}
