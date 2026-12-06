package com.aroplayer.tv.data

import android.content.Context
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/** Cihaza özel sabit MAC + PIN, çalma listesi, favoriler ve görünüm ayarları. */
object Store {

    private const val PREFS = "aroplayer"
    private const val K_MAC = "device_mac"
    private const val K_PIN = "device_pin"
    private const val K_PLAYLIST = "playlist_json"
    private const val K_SOURCE = "playlist_source"
    private const val K_FAV = "favorites"
    private const val K_ASPECT = "aspect_mode"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun mac(context: Context): String {
        val p = prefs(context)
        p.getString(K_MAC, null)?.let { return it }
        val seed = deviceSeed(context)
        val digest = MessageDigest.getInstance("SHA-256").digest("mac:$seed".toByteArray())
        val mac = (0 until 6).joinToString(":") { i ->
            "%02X".format(digest[i].toInt() and 0xFF)
        }
        p.edit().putString(K_MAC, mac).apply()
        return mac
    }

    fun pin(context: Context): String {
        val p = prefs(context)
        p.getString(K_PIN, null)?.let { return it }
        val seed = deviceSeed(context)
        val digest = MessageDigest.getInstance("SHA-256").digest("pin:$seed".toByteArray())
        val value = ((digest[0].toInt() and 0xFF) * 256 + (digest[1].toInt() and 0xFF)) % 10000
        val pin = "%04d".format(value)
        p.edit().putString(K_PIN, pin).apply()
        return pin
    }

    private fun deviceSeed(context: Context): String {
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()
        return "$androidId|${android.os.Build.MODEL}|${android.os.Build.DEVICE}"
    }

    fun savePlaylist(context: Context, playlist: Playlist) {
        val arr = JSONArray()
        playlist.channels.forEach { c ->
            arr.put(
                JSONObject()
                    .put("name", c.name)
                    .put("url", c.url)
                    .put("logo", c.logo ?: "")
                    .put("group", c.group)
                    .put("key", c.key)
                    .put("kind", c.kind.name)
                    .put("year", c.year ?: 0)
                    .put("poster", c.poster ?: "")
                    .put("seriesName", c.seriesName ?: "")
                    .put("season", c.season ?: 0)
                    .put("episode", c.episode ?: 0)
                    .put("country", c.country ?: "")
                    .put("sub", c.sub)
            )
        }
        prefs(context).edit()
            .putString(K_PLAYLIST, arr.toString())
            .putString(K_SOURCE, playlist.source)
            .apply()
    }

    fun loadPlaylist(context: Context): Playlist? {
        val raw = prefs(context).getString(K_PLAYLIST, null) ?: return null
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return null
        if (arr.length() == 0) return null
        val channels = ArrayList<Channel>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString("url")
            if (url.isBlank()) continue
            val kind = runCatching {
                MediaKind.valueOf(o.optString("kind", MediaKind.LIVE.name))
            }.getOrDefault(MediaKind.LIVE)
            channels.add(
                Channel(
                    name = o.optString("name").ifBlank { "Kanal" },
                    url = url,
                    logo = o.optString("logo").ifBlank { null },
                    group = o.optString("group").ifBlank { "Genel" },
                    key = o.optString("key").ifBlank { url },
                    kind = kind,
                    year = o.optInt("year", 0).takeIf { it > 0 },
                    poster = o.optString("poster").ifBlank { null },
                    seriesName = o.optString("seriesName").ifBlank { null },
                    season = o.optInt("season", 0).takeIf { it > 0 },
                    episode = o.optInt("episode", 0).takeIf { it > 0 },
                    country = o.optString("country").ifBlank { null },
                    sub = o.optString("sub").ifBlank { "national" }
                )
            )
        }
        if (channels.isEmpty()) return null
        return Playlist(channels, prefs(context).getString(K_SOURCE, "") ?: "")
    }

    fun hasPlaylist(context: Context): Boolean = loadPlaylist(context) != null

    /**
     * Kayıtlı liste var mı — tam JSON ayrıştırması yapmadan.
     * Açılışta 93k kanalı iki kez ayrıştırmayı önler.
     */
    fun hasPlaylistFast(context: Context): Boolean {
        val raw = prefs(context).getString(K_PLAYLIST, null) ?: return false
        return raw.length > 4
    }

    fun clearPlaylist(context: Context) {
        prefs(context).edit().remove(K_PLAYLIST).remove(K_SOURCE).apply()
    }

    fun favorites(context: Context): Set<String> {
        val raw = prefs(context).getString(K_FAV, null) ?: return emptySet()
        return raw.split('\n').filter { it.isNotBlank() }.toSet()
    }

    fun toggleFavorite(context: Context, key: String): Boolean {
        val current = favorites(context).toMutableSet()
        val added = if (current.contains(key)) {
            current.remove(key)
            false
        } else {
            current.add(key)
            true
        }
        prefs(context).edit().putString(K_FAV, current.joinToString("\n")).apply()
        return added
    }

    /** 0 = sığdır, 1 = tam ekran, 2 = yakınlaştır. */
    fun aspect(context: Context): Int = prefs(context).getInt(K_ASPECT, 0)

    fun setAspect(context: Context, value: Int) {
        prefs(context).edit().putInt(K_ASPECT, value).apply()
    }
}
