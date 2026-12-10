package com.aroplayer.tv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.aroplayer.tv.R
import com.aroplayer.tv.data.Channel

private fun View.attachTvFocusAnim(scaleFocused: Float = 1.04f, elevationFocused: Float = 12f) {
    setOnFocusChangeListener { v, hasFocus ->
        v.animate().cancel()
        if (hasFocus) {
            v.elevation = elevationFocused
            v.animate()
                .scaleX(scaleFocused)
                .scaleY(scaleFocused)
                .setDuration(140)
                .start()
        } else {
            v.elevation = 0f
            v.animate()
                .scaleX(1.0f)
                .scaleY(1.0f)
                .setDuration(120)
                .start()
        }
    }
}

/** Sol sütundaki 2 kademeli ağaç menüsünün tek satırı. */
data class TreeItem(
    val label: String,
    val level: Int,
    val key: String,
    val expandable: Boolean = false,
    val expanded: Boolean = false,
    val count: Int = 0
)

class TreeAdapter(
    private val onPick: (Int, TreeItem) -> Unit
) : RecyclerView.Adapter<TreeAdapter.VH>() {

    private val items = ArrayList<TreeItem>()
    private var selected = 0

    fun submit(list: List<TreeItem>, keepSelection: Boolean = true) {
        items.clear()
        items.addAll(list)
        if (!keepSelection || selected >= items.size) selected = 0
        notifyDataSetChanged()
    }

    fun select(index: Int) {
        if (index !in items.indices) return
        val old = selected
        selected = index
        if (old in items.indices) notifyItemChanged(old)
        notifyItemChanged(selected)
    }

    fun selectByKey(key: String) {
        val index = items.indexOfFirst { it.key == key }
        if (index >= 0) select(index)
    }

    fun itemAt(index: Int): TreeItem? = items.getOrNull(index)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_category, parent, false)
        view.attachTvFocusAnim(scaleFocused = 1.03f, elevationFocused = 8f)
        return VH(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        val indent = if (item.level == 0) 14 else 34
        holder.text.setPadding(
            (indent * holder.text.resources.displayMetrics.density).toInt(),
            holder.text.paddingTop,
            holder.text.paddingEnd,
            holder.text.paddingBottom
        )
        val arrow = when {
            !item.expandable -> ""
            item.expanded -> "▾  "
            else -> "▸  "
        }
        holder.text.text = if (item.count > 0) {
            "$arrow${item.label}  (${item.count})"
        } else {
            "$arrow${item.label}"
        }
        holder.text.textSize = if (item.level == 0) 15f else 14f
        holder.itemView.isSelected = position == selected
        holder.itemView.setOnClickListener { onPick(position, item) }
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
    private var favorites: Set<String> = emptySet()

    fun submit(list: List<Channel>, favs: Set<String>) {
        items.clear()
        items.addAll(list)
        favorites = favs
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

    fun indexOfKey(key: String): Int = items.indexOfFirst { it.key == key }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_channel, parent, false)
        view.attachTvFocusAnim(scaleFocused = 1.03f, elevationFocused = 10f)
        return VH(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val channel = items[position]
        holder.index.text = (position + 1).toString()
        holder.name.text = channel.name
        holder.star.visibility =
            if (favorites.contains(channel.key)) View.VISIBLE else View.GONE
        val logo = channel.logo
        if (logo.isNullOrBlank()) {
            holder.logo.setImageDrawable(null)
        } else {
            holder.logo.load(logo) {
                crossfade(true)
                placeholder(null)
            }
        }
        holder.itemView.isSelected = position == selected
        holder.itemView.setOnClickListener { onPick(position, channel) }
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val index: TextView = view.findViewById(R.id.channelIndex)
        val name: TextView = view.findViewById(R.id.channelName)
        val logo: ImageView = view.findViewById(R.id.channelLogo)
        val star: TextView = view.findViewById(R.id.channelStar)
    }
}

class PosterAdapter(
    private val onPick: (Int, Channel) -> Unit
) : RecyclerView.Adapter<PosterAdapter.VH>() {

    private val items = ArrayList<Channel>()

    fun submit(list: List<Channel>) {
        items.clear()
        items.addAll(list)
        notifyDataSetChanged()
    }

    fun itemAt(index: Int): Channel? = items.getOrNull(index)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_poster, parent, false)
        view.attachTvFocusAnim(scaleFocused = 1.08f, elevationFocused = 18f)
        return VH(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        holder.title.text = item.name
        val year = item.year
        if (year != null) {
            holder.year.text = year.toString()
            holder.year.visibility = View.VISIBLE
        } else {
            holder.year.visibility = View.GONE
        }
        val poster = item.poster ?: item.logo
        if (poster.isNullOrBlank()) {
            holder.image.setImageDrawable(null)
            holder.placeholder.visibility = View.VISIBLE
        } else {
            holder.placeholder.visibility = View.GONE
            holder.image.load(poster) {
                crossfade(true)
                placeholder(null)
            }
        }
        holder.itemView.setOnClickListener { onPick(position, item) }
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val image: ImageView = view.findViewById(R.id.posterImage)
        val placeholder: TextView = view.findViewById(R.id.posterPlaceholder)
        val year: TextView = view.findViewById(R.id.posterYear)
        val title: TextView = view.findViewById(R.id.posterTitle)
    }
}
