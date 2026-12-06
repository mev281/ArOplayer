package com.aroplayer.tv.net

import com.aroplayer.tv.data.Channel

/** M3U / M3U8 çalma listesi ayrıştırıcısı. */
object M3uParser {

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
                    channels.add(
                        Channel(
                            name = name,
                            url = line,
                            logo = pendingLogo,
                            group = pendingGroup?.takeIf { it.isNotBlank() } ?: "Genel",
                            key = "$index|$line"
                        )
                    )
                    pendingName = null
                    pendingLogo = null
                    pendingGroup = null
                }
            }
        }
        return channels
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
