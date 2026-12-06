package com.aroplayer.tv.data

import android.content.Context
import android.provider.Settings
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/** Cihaza özel sabit MAC + PIN ve çalma listesi saklama katmanı. */
object Store {

    private const val PREFS = "aroplayer"
    private const val K_MAC = "device_mac"
    private const val K_PIN = "device_pin"
    private const val K_PLAYLIST = "playlist_json"
    private const val K_SOURCE = "playlist_source"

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
            channels.add(
                Channel(
                    name = o.optString("name").ifBlank { "Kanal" },
                    url = url,
                    logo = o.optString("logo").ifBlank { null },
                    group = o.optString("group").ifBlank { "Genel" },
                    key = o.optString("key").ifBlank { url }
                )
            )
        }
        if (channels.isEmpty()) return null
        return Playlist(channels, prefs(context).getString(K_SOURCE, "") ?: "")
    }

    fun hasPlaylist(context: Context): Boolean = loadPlaylist(context) != null

    fun clearPlaylist(context: Context) {
        prefs(context).edit().remove(K_PLAYLIST).remove(K_SOURCE).apply()
    }
}
