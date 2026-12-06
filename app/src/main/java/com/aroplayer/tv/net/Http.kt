package com.aroplayer.tv.net

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Manuel yönlendirme takibi yapan basit HTTP istemcisi.
 * 301/302/303/307/308 yanıtlarında Location başlığı en fazla 10 kez izlenir.
 */
object Http {
    const val UA = "Lavf/60.3.100"
    private const val MAX_HOPS = 10

    fun getText(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Int = 20000
    ): String = String(fetch(url, headers, timeoutMs), Charsets.UTF_8)

    fun fetch(
        url: String,
        headers: Map<String, String> = emptyMap(),
        timeoutMs: Int = 20000
    ): ByteArray {
        TrustAllSslHelper.install()
        var current = url
        var hops = 0
        while (true) {
            val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                requestMethod = "GET"
                setRequestProperty("User-Agent", UA)
                setRequestProperty("Accept", "*/*")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank() || hops >= MAX_HOPS) {
                    throw IllegalStateException("Yönlendirme izlenemedi (HTTP $code)")
                }
                hops++
                current = URL(URL(current), location).toString()
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw IllegalStateException("HTTP $code")
            }
            conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                input.copyTo(out)
                conn.disconnect()
                return out.toByteArray()
            }
        }
    }
}
