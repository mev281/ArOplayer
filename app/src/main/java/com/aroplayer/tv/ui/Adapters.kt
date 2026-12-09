package com.aroplayer.tv.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.aroplayer.tv.R
import com.aroplayer.tv.data.Channel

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
) : ListAdapter<TreeItem, TreeAdapter.VH>(TREE_DIFF) {

    private var selected = 0

    fun submit(
        list: List<TreeItem>,
        keepSelection: Boolean = true,
        done: (() -> Unit)? = null
    ) {
        if (!keepSelection || selected >= list.size) selected = 0
        submitList(list.toList(), done)
    }

    fun select(index: Int) {
        if (index !in currentList.indices) return
        val old = selected
        selected = index
        if (old in currentList.indices) notifyItemChanged(old, PAYLOAD_SELECT)
        notifyItemChanged(selected, PAYLOAD_SELECT)
    }

    fun selectByKey(key: String) {
        val index = currentList.indexOfFirst { it.key == key }
        if (index >= 0) select(index)
    }

    fun itemAt(index: Int): TreeItem? = currentList.getOrNull(index)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_category, parent, false)
        view.enableTvFocus(1.02f)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty() && payloads.contains(PAYLOAD_SELECT)) {
            holder.itemView.isSelected = position == selected
            return
        }
        super.onBindViewHolder(holder, position, payloads)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position)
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
        holder.itemView.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) onPick(pos, getItem(pos))
        }
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val text: TextView = view as TextView
    }

    companion object {
        private const val PAYLOAD_SELECT = "select"
        private val TREE_DIFF = object : DiffUtil.ItemCallback<TreeItem>() {
            override fun areItemsTheSame(oldItem: TreeItem, newItem: TreeItem) =
                oldItem.key == newItem.key

            override fun areContentsTheSame(oldItem: TreeItem, newItem: TreeItem) =
                oldItem == newItem
        }
    }
}

class ChannelAdapter(
    private val onPick: (Int, Channel) -> Unit
) : ListAdapter<Channel, ChannelAdapter.VH>(CHANNEL_DIFF) {

    private var selected = -1
    private var favorites: Set<String> = emptySet()

    fun submit(list: List<Channel>, favs: Set<String>, done: (() -> Unit)? = null) {
        favorites = favs
        selected = -1
        submitList(list.toList(), done)
    }

    fun select(index: Int) {
        if (index !in currentList.indices) return
        val old = selected
        selected = index
        if (old in currentList.indices) notifyItemChanged(old, PAYLOAD_SELECT)
        notifyItemChanged(selected, PAYLOAD_SELECT)
    }

    fun channelAt(index: Int): Channel? = currentList.getOrNull(index)

    fun indexOfKey(key: String): Int = currentList.indexOfFirst { it.key == key }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_channel, parent, false)
        view.enableTvFocus(1.02f)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int, payloads: MutableList<Any>) {
        if (payloads.isNotEmpty()) {
            if (payloads.contains(PAYLOAD_SELECT)) {
                holder.itemView.isSelected = position == selected
            }
            if (payloads.contains(PAYLOAD_FAV)) {
                val channel = getItem(position)
                holder.star.visibility =
                    if (favorites.contains(channel.key)) View.VISIBLE else View.GONE
            }
            if (payloads.all { it == PAYLOAD_SELECT || it == PAYLOAD_FAV }) return
        }
        super.onBindViewHolder(holder, position, payloads)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val channel = getItem(position)
        holder.index.text = (position + 1).toString()
        holder.name.text = channel.name
        holder.star.visibility =
            if (favorites.contains(channel.key)) View.VISIBLE else View.GONE
        Images.loadLogo(holder.logo, channel.logo)
        holder.itemView.isSelected = position == selected
        holder.itemView.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) onPick(pos, getItem(pos))
        }
    }

    override fun onViewRecycled(holder: VH) {
        Images.clear(holder.logo)
        super.onViewRecycled(holder)
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val index: TextView = view.findViewById(R.id.channelIndex)
        val name: TextView = view.findViewById(R.id.channelName)
        val logo: ImageView = view.findViewById(R.id.channelLogo)
        val star: TextView = view.findViewById(R.id.channelStar)
    }

    companion object {
        private const val PAYLOAD_SELECT = "select"
        private const val PAYLOAD_FAV = "fav"
        private val CHANNEL_DIFF = object : DiffUtil.ItemCallback<Channel>() {
            override fun areItemsTheSame(oldItem: Channel, newItem: Channel) =
                oldItem.key == newItem.key

            override fun areContentsTheSame(oldItem: Channel, newItem: Channel) =
                oldItem == newItem
        }
    }
}

class PosterAdapter(
    private val onPick: (Int, Channel) -> Unit
) : ListAdapter<Channel, PosterAdapter.VH>(POSTER_DIFF) {

    fun submit(list: List<Channel>, done: (() -> Unit)? = null) {
        submitList(list.toList(), done)
    }

    fun itemAt(index: Int): Channel? = currentList.getOrNull(index)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_poster, parent, false)
        view.enableTvFocus(1.07f)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = getItem(position)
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
            Images.clear(holder.image)
            holder.placeholder.visibility = View.VISIBLE
        } else {
            holder.placeholder.visibility = View.GONE
            Images.loadPoster(holder.image, poster)
        }
        holder.itemView.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) onPick(pos, getItem(pos))
        }
    }

    override fun onViewRecycled(holder: VH) {
        Images.clear(holder.image)
        super.onViewRecycled(holder)
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val image: ImageView = view.findViewById(R.id.posterImage)
        val placeholder: TextView = view.findViewById(R.id.posterPlaceholder)
        val year: TextView = view.findViewById(R.id.posterYear)
        val title: TextView = view.findViewById(R.id.posterTitle)
    }

    companion object {
        private val POSTER_DIFF = object : DiffUtil.ItemCallback<Channel>() {
            override fun areItemsTheSame(oldItem: Channel, newItem: Channel) =
                oldItem.key == newItem.key

            override fun areContentsTheSame(oldItem: Channel, newItem: Channel) =
                oldItem == newItem
        }
    }
}

data class PickRow(val id: Int, val label: String)

/** Bölüm / yıl aralığı gibi düz metin listeleri. */
class PickAdapter(
    private val onPick: (Int) -> Unit
) : ListAdapter<PickRow, PickAdapter.VH>(PICK_DIFF) {

    fun submitLabels(labels: List<String>) {
        submitList(labels.mapIndexed { i, label -> PickRow(i, label) })
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_category, parent, false)
        view.enableTvFocus(1.03f)
        return VH(view)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        holder.text.text = getItem(position).label
        holder.itemView.isSelected = false
        holder.itemView.setOnClickListener {
            val pos = holder.bindingAdapterPosition
            if (pos != RecyclerView.NO_POSITION) onPick(getItem(pos).id)
        }
    }

    class VH(view: View) : RecyclerView.ViewHolder(view) {
        val text: TextView = view as TextView
    }

    companion object {
        private val PICK_DIFF = object : DiffUtil.ItemCallback<PickRow>() {
            override fun areItemsTheSame(oldItem: PickRow, newItem: PickRow) =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: PickRow, newItem: PickRow) =
                oldItem == newItem
        }
    }
}
