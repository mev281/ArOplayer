package com.aroplayer.tv.net

import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * OkHttp tabanlı HTTP istemcisi.
 *
 * M3U / kısa link indirme, yönlendirme takibi ve Xtream API isteklerinin
 * tamamı buradan geçer. OkHttp kullanıldığı için IPv6/IPv4 seçimi, TLS
 * sürüm müzakeresi ve bağlantı havuzu platformun zayıf varsayılanlarına
 * bırakılmaz.
 */
object Http {
    const val UA = "Lavf/60.3.100"
    private const val MAX_HOPS = 10

    /** Tüm ağ yollarının paylaştığı tek istemci. */
    val client: OkHttpClient by lazy {
        TrustAllSslHelper.install()
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .sslSocketFactory(
                TrustAllSslHelper.socketFactory(),
                TrustAllSslHelper.trustManager()
            )
            .hostnameVerifier(TrustAllSslHelper.hostnameVerifier())
            .connectionSpecs(
                listOf(ConnectionSpec.COMPATIBLE_TLS, ConnectionSpec.CLEARTEXT)
            )
            .build()
    }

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
        var current = url.trim()
        var hops = 0
        var downgraded = false
        while (true) {
            val builder = Request.Builder()
                .url(current)
                .header("User-Agent", UA)
                .header("Accept", "*/*")
            headers.forEach { (k, v) -> builder.header(k, v) }
            val request = builder.build()

            val call = client.newCall(request)
            if (timeoutMs > 0) {
                call.timeout().timeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            }

            val response = try {
                call.execute()
            } catch (e: Exception) {
                val fallback = if (downgraded) null else httpFallback(current)
                if (fallback != null) {
                    downgraded = true
                    current = fallback
                    continue
                }
                throw IOException(describe(e))
            }

            response.use { res ->
                val code = res.code
                if (code in 300..399) {
                    val location = res.header("Location")
                    if (location.isNullOrBlank() || hops >= MAX_HOPS) {
                        throw IOException("Yönlendirme izlenemedi (HTTP $code)")
                    }
                    hops++
                    current = res.request.url.resolve(location)?.toString()
                        ?: throw IOException("Geçersiz yönlendirme adresi")
                    return@use
                }
                if (code !in 200..299) {
                    throw IOException("HTTP $code")
                }
                return try {
                    res.body?.bytes() ?: ByteArray(0)
                } catch (e: Exception) {
                    throw IOException(describe(e))
                }
            }
        }
    }

    /** Yakalanan hatanın tam sebebini tek satırda verir. */
    fun describe(e: Throwable): String {
        val message = e.message?.takeIf { it.isNotBlank() } ?: "bilinmeyen hata"
        return "${e.javaClass.simpleName}: $message"
    }

    /**
     * `https://` adresin `http://` karşılığını verir.
     * HTTPS portu kapalı sunucularda bağlantı düşünce aynı adres HTTP ile denenir.
     * Adres zaten HTTP ise null döner (sonsuz döngü olmaz).
     */
    fun httpFallback(url: String): String? {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return null
        val rest = trimmed.substring("https://".length)
        if (rest.isBlank()) return null
        return "http://$rest"
    }
}
