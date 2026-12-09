package com.aroplayer.tv.net

import org.json.JSONObject

/**
 * Uzaktan panel istemcisi.
 * Firebase Realtime Database üzerinden MAC adresine atanmış M3U adresini okur.
 */
object PanelClient {

    private const val BASE =
        "https://aroplayer-panel-default-rtdb.europe-west1.firebasedatabase.app/devices"

    private val URL_KEYS = listOf("m3u", "m3u_url", "url", "playlist", "link", "liste")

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
}
