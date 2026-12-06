package com.aroplayer.tv.net

import java.net.InetAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Eski Fire OS sürümlerinde güncel kök sertifikalar bulunmadığı için
 * TLS el sıkışması "Failed to connect" ile düşüyordu.
 *
 * Bu yardımcı, tüm X509 sertifikalarını ve tüm host adlarını kabul eden bir
 * SSLContext kurar. Kurulan fabrika/doğrulayıcı hem süreç genelindeki
 * varsayılanlara yazılır (HttpsURLConnection kullanan her yol için) hem de
 * OkHttp istemcisine doğrudan verilir.
 *
 * Ek olarak TLSv1.2 / TLSv1.3 protokolleri soket üzerinde açıkça etkinleştirilir;
 * API 21-24 tabanlı eski cihazlarda bu protokoller varsayılan olarak kapalı olabilir.
 */
object TrustAllSslHelper {

    @Volatile
    private var installed = false

    @Volatile
    private var factory: SSLSocketFactory? = null

    @Volatile
    private var verifier: HostnameVerifier? = null

    private val trustAll = object : X509TrustManager {
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
    }

    fun install() {
        applyIpv4Preference()
        if (installed) return
        synchronized(this) {
            if (installed) return
            runCatching {
                val context = SSLContext.getInstance("TLS")
                context.init(null, arrayOf<TrustManager>(trustAll), SecureRandom())

                val socketFactory = TlsEnablingSocketFactory(context.socketFactory)
                val hostnameVerifier = HostnameVerifier { _, _ -> true }

                factory = socketFactory
                verifier = hostnameVerifier

                HttpsURLConnection.setDefaultSSLSocketFactory(socketFactory)
                HttpsURLConnection.setDefaultHostnameVerifier(hostnameVerifier)
            }
            installed = true
        }
    }

    /** IPv6 yolunun kapalı olduğu ağlarda bağlantı denemelerini IPv4'e sabitler. */
    fun applyIpv4Preference() {
        runCatching {
            System.setProperty("java.net.preferIPv4Stack", "true")
            System.setProperty("java.net.preferIPv6Addresses", "false")
        }
    }

    /** OkHttp `sslSocketFactory(...)` için. */
    fun socketFactory(): SSLSocketFactory {
        install()
        return factory ?: SSLSocketFactory.getDefault() as SSLSocketFactory
    }

    /** OkHttp `sslSocketFactory(...)` için X509 güven yöneticisi. */
    fun trustManager(): X509TrustManager = trustAll

    /** OkHttp `hostnameVerifier(...)` için. */
    fun hostnameVerifier(): HostnameVerifier {
        install()
        return verifier ?: HostnameVerifier { _, _ -> true }
    }

    /** Alt soket fabrikasını sarıp TLSv1.2/1.3 protokollerini etkinleştirir. */
    private class TlsEnablingSocketFactory(
        private val delegate: SSLSocketFactory
    ) : SSLSocketFactory() {

        private fun enable(socket: Socket): Socket {
            if (socket is SSLSocket) {
                runCatching {
                    val supported = socket.supportedProtocols.toSet()
                    val wanted = listOf("TLSv1.3", "TLSv1.2").filter { it in supported }
                    if (wanted.isNotEmpty()) socket.enabledProtocols = wanted.toTypedArray()
                }
            }
            return socket
        }

        override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites

        override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

        override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket =
            enable(delegate.createSocket(s, host, port, autoClose))

        override fun createSocket(host: String, port: Int): Socket =
            enable(delegate.createSocket(host, port))

        override fun createSocket(
            host: String,
            port: Int,
            localHost: InetAddress,
            localPort: Int
        ): Socket = enable(delegate.createSocket(host, port, localHost, localPort))

        override fun createSocket(host: InetAddress, port: Int): Socket =
            enable(delegate.createSocket(host, port))

        override fun createSocket(
            address: InetAddress,
            port: Int,
            localAddress: InetAddress,
            localPort: Int
        ): Socket = enable(delegate.createSocket(address, port, localAddress, localPort))
    }
}
