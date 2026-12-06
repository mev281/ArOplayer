package com.aroplayer.tv.net

import com.aroplayer.tv.data.Channel
import com.aroplayer.tv.data.MediaKind
import com.aroplayer.tv.data.Taxonomy

/** M3U / M3U8 çalma listesi ayrıştırıcısı ve içerik sınıflandırıcısı. */
object M3uParser {

    private val YEAR_PAREN = Regex("""\((\d{4})\)""")
    private val YEAR_ANY = Regex("""\b(19\d{2}|20\d{2})\b""")
    private val SERIES_PATTERN = Regex("""(?i)\bS(\d{1,2})\s*[._ ]?E(\d{1,3})\b""")
    private val SEASON_WORD = Regex("""(?i)\b(?:sezon|staffel|season)\s*(\d{1,2})\b""")
    private val EPISODE_WORD = Regex("""(?i)\b(?:bölüm|bolum|folge|episode|ep)\s*(\d{1,3})\b""")

    private val SERIES_GROUPS = listOf("DIZI", "DİZİ", "SERIES", "SERIE", "SERIAL", "SERIEN")
    private val MOVIE_GROUPS = listOf("FILM", "FİLM", "MOVIE", "KINO", "VOD", "SINEMA", "SİNEMA", "CINEMA")

    /** Film/dizi olduğunu gösteren dosya uzantıları. */
    private val VOD_EXTS = listOf(
        ".mp4", ".mkv", ".avi", ".mov", ".wmv", ".flv", ".m4v", ".mpg", ".mpeg", ".webm"
    )

    /** Ad veya grupta geçtiğinde içeriği filme çeviren kelimeler. */
    private val MOVIE_WORDS = listOf(
        "VOD", "FILM", "FİLM", "MOVIE", "SINEMA", "SİNEMA", "CINEMA", "KINO",
        "BLU TV", "BLUTV", "EXXEN", "NETFLIX", "AMAZON PRIME", "DISNEY", "HBO",
        "APPLE TV", "PLEX", "PRIME VIDEO"
    )

    /** Ad veya grupta geçtiğinde içeriği diziye çeviren kelimeler. */
    private val SERIES_WORDS = listOf(
        "DIZI", "DİZİ", "SERIES", "SERIE", "SERIAL", "SERIEN",
        "SEZON", "STAFFEL", "SEASON", "BÖLÜM", "BOLUM", "FOLGE", "EPISODE"
    )

    fun parse(text: String): List<Channel> {
        val channels = ArrayList<Channel>(1024)
        val groupCache = HashMap<String, GroupInfo>(64)
        var pendingName: String? = null
        var pendingLogo: String? = null
        var pendingGroup: String? = null
        var index = 0

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            if (line[0] == '#') {
                if (line.length > 7 && line.startsWith("#EXTINF", ignoreCase = true)) {
                    val attrs = line.substringAfter(':', "")
                    pendingLogo = attr(attrs, "tvg-logo")
                    pendingGroup = attr(attrs, "group-title")
                    pendingName = attrs.substringAfterLast(',', "").trim()
                        .ifBlank { attr(attrs, "tvg-name") ?: "Kanal" }
                }
                continue
            }

            index++
            val name = pendingName ?: "Kanal $index"
            val group = pendingGroup?.takeIf { it.isNotBlank() } ?: "Genel"
            val info = groupCache.getOrPut(group) {
                GroupInfo(groupKind(group), Taxonomy.countryCode(group), Taxonomy.subKey(group))
            }
            channels.add(build(index, name, line, pendingLogo, group, info))
            pendingName = null
            pendingLogo = null
            pendingGroup = null
        }
        return channels
    }

    /** Grup başına bir kez hesaplanan türetilmiş bilgiler. */
    private class GroupInfo(
        val kind: MediaKind?,
        val country: String?,
        val sub: String
    )

    private fun build(
        index: Int,
        name: String,
        url: String,
        logo: String?,
        group: String,
        info: GroupInfo
    ): Channel {
        val kind = kindOf(name, url, group, info.kind)
        val year = yearOf(name)

        var season: Int? = null
        var episode: Int? = null
        var seriesName: String? = null
        if (kind == MediaKind.SERIES) {
            val se = seasonEpisodeOf(name)
            season = se?.first
            episode = se?.second
            seriesName = if (se != null) {
                SERIES_PATTERN.replace(name, "").trim().trimEnd('-', '.', ':').trim()
                    .ifBlank { name }
            } else {
                name
            }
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
            season = season,
            episode = episode,
            country = info.country ?: Taxonomy.countryCodeOf(null, name),
            sub = info.sub
        )
    }

    /** URL, grup adı ve kanal adına bakarak içerik türünü belirler. */
    fun kindOf(
        name: String,
        url: String,
        group: String,
        groupKind: MediaKind? = null
    ): MediaKind {
        val lowerUrl = url.lowercase()

        if (lowerUrl.contains("/series/") || lowerUrl.contains("/serie/")) {
            return MediaKind.SERIES
        }
        if (lowerUrl.contains("/movie/") || lowerUrl.contains("/movies/")) {
            return MediaKind.VOD
        }
        if (SERIES_PATTERN.containsMatchIn(name) || SEASON_WORD.containsMatchIn(name) ||
            EPISODE_WORD.containsMatchIn(name)
        ) {
            return MediaKind.SERIES
        }

        val fromGroup = groupKind ?: groupKind(group)
        if (fromGroup != null) return fromGroup

        val upperName = name.uppercase()
        if (SERIES_WORDS.any { upperName.contains(it) }) return MediaKind.SERIES
        if (MOVIE_WORDS.any { upperName.contains(it) }) return MediaKind.VOD
        if (VOD_EXTS.any { lowerUrl.substringBefore('?').endsWith(it) }) return MediaKind.VOD
        return MediaKind.LIVE
    }

    /**
     * Yalnızca grup adından içerik türü; belirsizse null.
     * Migration gibi toplu işlemlerde grup başına bir kez hesaplanabilsin
     * diye dışa açıktır.
     */
    fun groupKindOf(group: String): MediaKind? = groupKind(group)

    /** Yalnızca grup adından içerik türü; belirsizse null. */
    private fun groupKind(group: String): MediaKind? {
        val upperGroup = group.uppercase()
        if (SERIES_GROUPS.any { upperGroup.contains(it) }) return MediaKind.SERIES
        if (MOVIE_GROUPS.any { upperGroup.contains(it) }) return MediaKind.VOD
        return null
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
