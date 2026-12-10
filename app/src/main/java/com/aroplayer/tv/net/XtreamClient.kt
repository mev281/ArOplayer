package com.aroplayer.tv.net

import android.util.Base64
import com.aroplayer.tv.data.Channel
import com.aroplayer.tv.data.MediaKind
import com.aroplayer.tv.data.Taxonomy
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * Xtream Codes API istemcisi.
 *
 * Canlı kanallar, filmler ve dizi listesi çekilir. Dizi bölümleri yalnızca
 * dizi açıldığında istenir; böylece liste yüklemesi hızlı kalır.
 */
object XtreamClient {

    private const val SERIES_SCHEME = "xtream-series://"

    fun live(server: String, user: String, pass: String): List<Channel> {
        val base = normalize(server)
        val api = api(base, user, pass)
        val categories = categories("$api&action=get_live_categories")
        val streams = JSONArray(Http.getText("$api&action=get_live_streams"))
        val result = ArrayList<Channel>(streams.length())
        for (i in 0 until streams.length()) {
            val obj = streams.optJSONObject(i) ?: continue
            val id = obj.optString("stream_id")
            if (id.isBlank()) continue
            result.add(
                Channel(
                    name = obj.optString("name").ifBlank { "Kanal $id" },
                    url = "$base/live/${enc(user)}/${enc(pass)}/$id.ts",
                    logo = obj.optString("stream_icon").takeIf { it.isNotBlank() },
                    group = categories[obj.optString("category_id")] ?: "Genel",
                    key = "xc|$id",
                    kind = MediaKind.LIVE,
                    country = Taxonomy.countryCodeOf(
                        categories[obj.optString("category_id")],
                        obj.optString("name")
                    ),
                    sub = Taxonomy.subKey(categories[obj.optString("category_id")] ?: "Genel")
                )
            )
        }
        return result
    }

    fun movies(server: String, user: String, pass: String): List<Channel> {
        val base = normalize(server)
        val api = api(base, user, pass)
        val categories = categories("$api&action=get_vod_categories")
        val streams = runCatching {
            JSONArray(Http.getText("$api&action=get_vod_streams"))
        }.getOrNull() ?: return emptyList()

        val result = ArrayList<Channel>(streams.length())
        for (i in 0 until streams.length()) {
            val obj = streams.optJSONObject(i) ?: continue
            val id = obj.optString("stream_id")
            if (id.isBlank()) continue
            val ext = obj.optString("container_extension").ifBlank { "mp4" }
            val name = obj.optString("name").ifBlank { "Film $id" }
            result.add(
                Channel(
                    name = name,
                    url = "$base/movie/${enc(user)}/${enc(pass)}/$id.$ext",
                    logo = obj.optString("stream_icon").takeIf { it.isNotBlank() },
                    group = categories[obj.optString("category_id")] ?: "Filmler",
                    key = "xcv|$id",
                    kind = MediaKind.VOD,
                    year = obj.optString("year").toIntOrNull()
                        ?: M3uParser.yearOf(name),
                    poster = obj.optString("stream_icon").takeIf { it.isNotBlank() },
                    country = Taxonomy.countryCodeOf(
                        categories[obj.optString("category_id")],
                        name
                    ),
                    sub = Taxonomy.subKey(categories[obj.optString("category_id")] ?: "Filmler")
                )
            )
        }
        return result
    }

    fun seriesList(server: String, user: String, pass: String): List<Channel> {
        val base = normalize(server)
        val api = api(base, user, pass)
        val categories = categories("$api&action=get_series_categories")
        val streams = runCatching {
            JSONArray(Http.getText("$api&action=get_series"))
        }.getOrNull() ?: return emptyList()

        val token = token(base, user, pass)
        val result = ArrayList<Channel>(streams.length())
        for (i in 0 until streams.length()) {
            val obj = streams.optJSONObject(i) ?: continue
            val id = obj.optString("series_id")
            if (id.isBlank()) continue
            val name = obj.optString("name").ifBlank { "Dizi $id" }
            val cover = obj.optString("cover").takeIf { it.isNotBlank() }
            result.add(
                Channel(
                    name = name,
                    url = "$SERIES_SCHEME$id#$token",
                    logo = cover,
                    group = categories[obj.optString("category_id")] ?: "Diziler",
                    key = "xcs|$id",
                    kind = MediaKind.SERIES,
                    year = M3uParser.yearOf(name),
                    poster = cover,
                    seriesName = name
                )
            )
        }
        return result
    }

    /** Dizi marker URL'sinden bölüm listesini çözer. */
    fun episodes(seriesUrl: String): List<Channel> {
        if (!seriesUrl.startsWith(SERIES_SCHEME)) return emptyList()
        val body = seriesUrl.removePrefix(SERIES_SCHEME)
        val id = body.substringBefore('#')
        val creds = decodeToken(body.substringAfter('#', "")) ?: return emptyList()
        val (base, user, pass) = creds
        val api = api(base, user, pass)
        val info = runCatching {
            JSONObject(Http.getText("$api&action=get_series_info&series_id=$id"))
        }.getOrNull() ?: return emptyList()

        val episodesObj = info.optJSONObject("episodes") ?: return emptyList()
        val result = ArrayList<Channel>()
        val seasonKeys = episodesObj.keys().asSequence().toList()
            .sortedBy { it.toIntOrNull() ?: 0 }
        for (seasonKey in seasonKeys) {
            val arr = episodesObj.optJSONArray(seasonKey) ?: continue
            for (i in 0 until arr.length()) {
                val ep = arr.optJSONObject(i) ?: continue
                val epId = ep.optString("id")
                if (epId.isBlank()) continue
                val ext = ep.optString("container_extension").ifBlank { "mp4" }
                val season = ep.optString("season").toIntOrNull()
                    ?: seasonKey.toIntOrNull() ?: 1
                val number = ep.optString("episode_num").toIntOrNull() ?: (i + 1)
                val title = ep.optString("title").ifBlank { "Bölüm $number" }
                result.add(
                    Channel(
                        name = "S${"%02d".format(season)}E${"%02d".format(number)} · $title",
                        url = "$base/series/${enc(user)}/${enc(pass)}/$epId.$ext",
                        group = "Diziler",
                        key = "xce|$epId",
                        kind = MediaKind.SERIES,
                        seriesName = title,
                        season = season,
                        episode = number
                    )
                )
            }
        }
        return result
    }

    /** Canli kanal URL'sinden o anki EPG (yayin akisi) bilgisini ceker. */
    fun shortEpg(streamUrl: String): String? {
        return runCatching {
            val regex = Regex("""^(https?://[^/]+)/live/([^/]+)/([^/]+)/(\d+)""")
            val m = regex.find(streamUrl) ?: return null
            val (base, user, pass, id) = m.destructured
            val json = JSONObject(Http.getText("$base/player_api.php?username=$user&password=$pass&action=get_short_epg&stream_id=$id&limit=2"))
            val listings = json.optJSONArray("epg_listings") ?: return null
            if (listings.length() == 0) return null
            val now = listings.optJSONObject(0) ?: return null
            val rawTitle = now.optString("title")
            val title = runCatching { String(Base64.decode(rawTitle, Base64.DEFAULT), Charsets.UTF_8) }.getOrDefault(rawTitle).trim()
            if (title.isBlank()) return null
            val start = now.optString("start").substringAfter(" ").take(5)
            val end = now.optString("end").substringAfter(" ").take(5)
            val timePart = if (start.isNotBlank() && end.isNotBlank()) " ($start-$end)" else ""
            val nextObj = listings.optJSONObject(1)
            val nextStr = if (nextObj != null) {
                val nRaw = nextObj.optString("title")
                val nTitle = runCatching { String(Base64.decode(nRaw, Base64.DEFAULT), Charsets.UTF_8) }.getOrDefault(nRaw).trim()
                if (nTitle.isNotBlank()) "  •  Sonra: $nTitle" else ""
            } else ""
            "📺 $title$timePart$nextStr"
        }.getOrNull()
    }

    private fun categories(url: String): Map<String, String> {
        val map = HashMap<String, String>()
        runCatching {
            val arr = JSONArray(Http.getText(url))
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                map[obj.optString("category_id")] = obj.optString("category_name")
            }
        }
        return map
    }

    private fun normalize(server: String): String {
        val base = server.trim().trimEnd('/')
        require(base.startsWith("http")) { "Sunucu adresi http ile başlamalı" }
        return base
    }

    private fun api(base: String, user: String, pass: String): String =
        "$base/player_api.php?username=${enc(user)}&password=${enc(pass)}"

    private fun token(base: String, user: String, pass: String): String {
        val raw = "$base|$user|$pass"
        return Base64.encodeToString(raw.toByteArray(), Base64.NO_WRAP or Base64.URL_SAFE)
    }

    private fun decodeToken(value: String): Triple<String, String, String>? {
        if (value.isBlank()) return null
        val raw = runCatching {
            String(Base64.decode(value, Base64.NO_WRAP or Base64.URL_SAFE))
        }.getOrNull() ?: return null
        val parts = raw.split('|')
        if (parts.size < 3) return null
        return Triple(parts[0], parts[1], parts[2])
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
