package com.aroplayer.tv.data

data class Channel(
    val name: String,
    val url: String,
    val logo: String? = null,
    val group: String = "Genel",
    val key: String = url
)

data class Playlist(
    val channels: List<Channel>,
    val source: String = ""
) {
    val groups: List<String>
        get() = channels.map { it.group }.distinct().sorted()

    fun byGroup(group: String?): List<Channel> =
        if (group == null) channels else channels.filter { it.group == group }
}
