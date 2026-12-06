package com.aroplayer.tv.net

import com.aroplayer.tv.data.Channel
import org.json.JSONArray
import java.net.URLEncoder

/** Xtream Codes API istemcisi (canlı kanallar + kategoriler). */
object XtreamClient {

    fun live(server: String, user: String, pass: String): List<Channel> {
        val base = server.trim().trimEnd('/')
        require(base.startsWith("http")) { "Sunucu adresi http ile başlamalı" }
        val api = "$base/player_api.php?username=${enc(user)}&password=${enc(pass)}"

        val categories = HashMap<String, String>()
        runCatching {
            val arr = JSONArray(Http.getText("$api&action=get_live_categories"))
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                categories[obj.optString("category_id")] = obj.optString("category_name")
            }
        }

        val streams = JSONArray(Http.getText("$api&action=get_live_streams"))
        val result = ArrayList<Channel>(streams.length())
        for (i in 0 until streams.length()) {
            val obj = streams.optJSONObject(i) ?: continue
            val id = obj.optString("stream_id")
            if (id.isBlank()) continue
            val name = obj.optString("name").ifBlank { "Kanal $id" }
            val group = categories[obj.optString("category_id")]?.takeIf { it.isNotBlank() } ?: "Genel"
            val logo = obj.optString("stream_icon").takeIf { it.isNotBlank() }
            result.add(
                Channel(
                    name = name,
                    url = "$base/live/${enc(user)}/${enc(pass)}/$id.ts",
                    logo = logo,
                    group = group,
                    key = "xc|$id"
                )
            )
        }
        return result
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}
