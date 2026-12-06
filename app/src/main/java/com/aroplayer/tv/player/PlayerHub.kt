package com.aroplayer.tv.player

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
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
    private var downgraded = false

    fun player(context: Context): ExoPlayer {
        exo?.let { return it }
        TrustAllSslHelper.install()
        val app = context.applicationContext
        val dataSource: DataSource.Factory = OkHttpDataSource.Factory(Http.client)
            .setUserAgent(Http.UA)
            .setDefaultRequestProperties(mapOf("User-Agent" to Http.UA))

        val created = ExoPlayer.Builder(app)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
            .setHandleAudioBecomingNoisy(true)
            .build()
        created.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                retryOverHttp(created)
            }
        })
        created.playWhenReady = true
        exo = created
        return created
    }

    /** HTTPS akışı açılamazsa aynı adresi HTTP ile bir kez dener. */
    private fun retryOverHttp(player: ExoPlayer) {
        if (downgraded) return
        val url = currentUrl ?: return
        val fallback = Http.httpFallback(url) ?: return
        downgraded = true
        currentUrl = fallback
        player.setMediaItem(MediaItem.fromUri(fallback))
        player.prepare()
        player.playWhenReady = true
    }

    fun play(context: Context, url: String) {
        val p = player(context)
        if (currentUrl == url && p.mediaItemCount > 0) {
            p.playWhenReady = true
            return
        }
        currentUrl = url
        downgraded = false
        p.setMediaItem(MediaItem.fromUri(url))
        p.prepare()
        p.playWhenReady = true
    }

    fun currentUrl(): String? = currentUrl

    fun release() {
        exo?.release()
        exo = null
        currentUrl = null
        downgraded = false
    }
}
