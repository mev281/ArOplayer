package com.aroplayer.tv.net

import android.content.Context
import android.os.Build
import android.provider.Settings
import com.aroplayer.tv.BuildConfig
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

object PanelClient {

    private const val BASE = "https://aroplayer-panel-default-rtdb.europe-west1.firebasedatabase.app/devices"

    private val URL_KEYS = listOf("m3u", "m3u_url", "url", "playlist", "link", "liste")

    fun deviceId(ctx: Context): String {
        val sp = ctx.getSharedPreferences("aro_panel_prefs", Context.MODE_PRIVATE)
        val saved = sp.getString("dev_id", null)
        if (!saved.isNullOrBlank()) return saved
        val aid = runCatching {
            Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()
        val id = "AND-" + (aid ?: UUID.randomUUID().toString()).replace("-", "").take(8).uppercase()
        sp.edit().putString("dev_id", id).apply()
        return id
    }

    fun fetchPlaylistUrl(mac: String, pin: String): String? {
        val clean = mac.replace(":", "").uppercase()
        val body = Http.getText("$BASE/$clean.json")
        if (body.isBlank() || body == "null") return null
        val root = JSONObject(body)

        val panelPin = root.optString("pin").trim()
        if (panelPin.isNotBlank() && panelPin != pin) return null

        for (key in URL_KEYS) {
            val value = root.optString(key).trim()
            if (value.startsWith("http")) return value
        }
        return null
    }

    fun reportStatusAsync(ctx: Context, channel: String, onBlocked: (() -> Unit)? = null) {
        Thread {
            runCatching {
                val id = deviceId(ctx)
                val endpoint = "$BASE/$id.json"
                val existing = runCatching { JSONObject(Http.getText(endpoint)) }.getOrNull()
                if (existing?.optBoolean("blocked", false) == true) {
                    onBlocked?.invoke()
                    return@runCatching
                }
                val model = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
                val alias = existing?.optString("alias")?.takeIf { it.isNotBlank() } ?: model
                val payload = JSONObject().apply {
                    put("alias", alias)
                    put("platform", "Android TV / Mobil")
                    put("currentChannel", channel)
                    put("version", "v${BuildConfig.VERSION_NAME}")
                    put("lastSeen", System.currentTimeMillis())
                    put("blocked", false)
                }
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "PATCH"
                    connectTimeout = 8000
                    readTimeout = 8000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                }
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                conn.responseCode
                conn.disconnect()
            }
        }.start()
    }
}