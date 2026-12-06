package com.aroplayer.tv.net

import com.aroplayer.tv.data.Channel
import com.aroplayer.tv.data.MediaKind

/** M3U / M3U8 çalma listesi ayrıştırıcısı ve içerik sınıflandırıcısı. */
object M3uParser {

    private val YEAR_PAREN = Regex("""\((\d{4})\)""")
    private val YEAR_ANY = Regex("""\b(19\d{2}|20\d{2})\b""")
    private val SERIES_PATTERN = Regex("""(?i)\bS(\d{1,2})\s*[._ ]?E(\d{1,3})\b""")
    private val SEASON_WORD = Regex("""(?i)\b(?:sezon|staffel|season)\s*(\d{1,2})\b""")
    private val EPISODE_WORD = Regex("""(?i)\b(?:bölüm|bolum|folge|episode|ep)\s*(\d{1,3})\b""")

    private val SERIES_GROUPS = listOf("DIZI", "SERIES", "SERIE", "SERIAL", "SERIEN")
    private val MOVIE_GROUPS = listOf("FILM", "MOVIE", "KINO", "VOD", "SINEMA", "CINEMA")

    fun parse(text: String): List<Channel> {
        val channels = ArrayList<Channel>()
        var pendingName: String? = null
        var pendingLogo: String? = null
        var pendingGroup: String? = null
        var index = 0

        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            when {
                line.isEmpty() -> Unit

                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val attrs = line.substringAfter(':', "")
                    pendingLogo = attr(attrs, "tvg-logo")
                    pendingGroup = attr(attrs, "group-title")
                    pendingName = attrs.substringAfterLast(',', "").trim()
                        .ifBlank { attr(attrs, "tvg-name") ?: "Kanal" }
                }

                line.startsWith("#") -> Unit

                else -> {
                    index++
                    val name = pendingName ?: "Kanal $index"
                    val group = pendingGroup?.takeIf { it.isNotBlank() } ?: "Genel"
                    channels.add(build(index, name, line, pendingLogo, group))
                    pendingName = null
                    pendingLogo = null
                    pendingGroup = null
                }
            }
        }
        return channels
    }

    private fun build(
        index: Int,
        name: String,
        url: String,
        logo: String?,
        group: String
    ): Channel {
        val kind = kindOf(name, url, group)
        val year = yearOf(name)
        val seasonEpisode = if (kind == MediaKind.SERIES) seasonEpisodeOf(name) else null
        val seriesName = if (kind == MediaKind.SERIES) {
            SERIES_PATTERN.replace(name, "").trim().trimEnd('-', '.', ':').trim()
                .ifBlank { name }
        } else {
            null
        }
        return Channel(
            name = name,
            url = url,
            logo = logo,
            group = group,
            key = "$index|$url",
            kind = kind,
            year = year,
            poster = logo,
            seriesName = seriesName,
            season = seasonEpisode?.first,
            episode = seasonEpisode?.second
        )
    }

    /** URL ve grup adına bakarak içerik türünü belirler. */
    fun kindOf(name: String, url: String, group: String): MediaKind {
        val lowerUrl = url.lowercase()
        val upperGroup = group.uppercase()
        if (lowerUrl.contains("/series/") || lowerUrl.contains("/serie/")) {
            return MediaKind.SERIES
        }
        if (lowerUrl.contains("/movie/") || lowerUrl.contains("/movies/")) {
            return MediaKind.VOD
        }
        if (SERIES_PATTERN.containsMatchIn(name) || SEASON_WORD.containsMatchIn(name)) {
            return MediaKind.SERIES
        }
        if (SERIES_GROUPS.any { upperGroup.contains(it) }) return MediaKind.SERIES
        if (MOVIE_GROUPS.any { upperGroup.contains(it) }) return MediaKind.VOD
        return MediaKind.LIVE
    }

    /** Başlıktan yayın yılını çıkarır. */
    fun yearOf(name: String): Int? {
        YEAR_PAREN.find(name)?.let { return it.groupValues[1].toIntOrNull() }
        YEAR_ANY.find(name)?.let { return it.groupValues[1].toIntOrNull() }
        return null
    }

    private fun seasonEpisodeOf(name: String): Pair<Int, Int>? {
        SERIES_PATTERN.find(name)?.let { m ->
            val s = m.groupValues[1].toIntOrNull() ?: return@let
            val e = m.groupValues[2].toIntOrNull() ?: return@let
            return s to e
        }
        val season = SEASON_WORD.find(name)?.groupValues?.get(1)?.toIntOrNull()
        val episode = EPISODE_WORD.find(name)?.groupValues?.get(1)?.toIntOrNull()
        if (season != null || episode != null) {
            return (season ?: 1) to (episode ?: 1)
        }
        return null
    }

    private fun attr(source: String, key: String): String? {
        val marker = "$key=\""
        val start = source.indexOf(marker, ignoreCase = true)
        if (start < 0) return null
        val from = start + marker.length
        val end = source.indexOf('"', from)
        if (end < 0) return null
        return source.substring(from, end).trim().ifBlank { null }
    }
}
