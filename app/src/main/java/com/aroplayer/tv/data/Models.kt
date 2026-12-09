package com.aroplayer.tv.data

/** İçerik türü: canlı kanal, film veya dizi bölümü. */
enum class MediaKind { LIVE, VOD, SERIES }

data class Channel(
    val name: String,
    val url: String,
    val logo: String? = null,
    val group: String = "Genel",
    val key: String = url,
    val kind: MediaKind = MediaKind.LIVE,
    val year: Int? = null,
    val poster: String? = null,
    val seriesName: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val country: String? = null,
    val sub: String = "national"
)

data class Playlist(
    val channels: List<Channel>,
    val source: String = ""
) {
    val live: List<Channel> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        channels.filter { it.kind == MediaKind.LIVE }
    }

    val movies: List<Channel> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        channels.filter { it.kind == MediaKind.VOD }
    }

    val series: List<Channel> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        channels.filter { it.kind == MediaKind.SERIES }
    }

    val groups: List<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        live.map { it.group }.distinct().sorted()
    }

    fun byGroup(group: String?): List<Channel> =
        if (group == null) live else live.filter { it.group == group }
}
