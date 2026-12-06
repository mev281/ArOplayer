package com.aroplayer.tv.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.aroplayer.tv.net.Http
import com.aroplayer.tv.net.TrustAllSslHelper

/**
 * Uygulama genelinde tek ExoPlayer örneği.
 * Ekranlar arasında paylaşıldığı için ana sayfaya dönüldüğünde yayın durmaz.
 */
object PlayerHub {

    private var exo: ExoPlayer? = null
    private var currentUrl: String? = null

    fun player(context: Context): ExoPlayer {
        exo?.let { return it }
        TrustAllSslHelper.install()
        val app = context.applicationContext
        val dataSource = OkHttpDataSource.Factory(Http.client)
            .setUserAgent(Http.UA)
            .setDefaultRequestProperties(mapOf("User-Agent" to Http.UA))
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(15000)

        val created = ExoPlayer.Builder(app)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
            .setHandleAudioBecomingNoisy(true)
            .build()
        created.playWhenReady = true
        exo = created
        return created
    }

    fun play(context: Context, url: String) {
        val p = player(context)
        if (currentUrl == url && p.mediaItemCount > 0) {
            p.playWhenReady = true
            return
        }
        currentUrl = url
        p.setMediaItem(MediaItem.fromUri(url))
        p.prepare()
        p.playWhenReady = true
    }

    fun currentUrl(): String? = currentUrl

    fun release() {
        exo?.release()
        exo = null
        currentUrl = null
    }
}
