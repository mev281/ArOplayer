package com.aroplayer.tv.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import com.aroplayer.tv.net.Http
import com.aroplayer.tv.net.TrustAllSslHelper
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * Uygulama genelinde tek ExoPlayer örneği.
 *
 * Canlı zap için kısa tampon, donanım çözücü yedeklemesi, HTTPS→HTTP
 * düşüşü ve aynı adres için bir yeniden deneme içerir. Hızlı kanal
 * geçişlerinde yalnızca son seçilen adres oynatılır.
 */
object PlayerHub {

    const val ZAP_DEBOUNCE_MS = 320L

    enum class Status { IDLE, BUFFERING, READY, RETRYING, FAILED }

    fun interface Callback {
        fun onStatus(status: Status, message: String?)
    }

    private val main = Handler(Looper.getMainLooper())
    private val callbacks = CopyOnWriteArrayList<Callback>()

    private var exo: ExoPlayer? = null
    private var currentUrl: String? = null
    private var playSeq = 0L
    private var downgraded = false
    private var sameUrlRetries = 0
    private var pendingPlay: Runnable? = null

    private val playerHttp by lazy {
        Http.client.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    fun addCallback(callback: Callback) {
        callbacks.addIfAbsent(callback)
    }

    fun removeCallback(callback: Callback) {
        callbacks.remove(callback)
    }

    fun player(context: Context): ExoPlayer {
        exo?.let { return it }
        TrustAllSslHelper.install()
        val app = context.applicationContext
        val dataSource: DataSource.Factory = OkHttpDataSource.Factory(playerHttp)
            .setUserAgent(Http.UA)
            .setDefaultRequestProperties(mapOf("User-Agent" to Http.UA))

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs */ 3_000,
                /* maxBufferMs */ 12_000,
                /* bufferForPlaybackMs */ 750,
                /* bufferForPlaybackAfterRebufferMs */ 1_500
            )
            .setTargetBufferBytes(8 * 1024 * 1024)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val renderers = DefaultRenderersFactory(app)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)

        val mediaSourceFactory = DefaultMediaSourceFactory(dataSource)
            .setLiveTargetOffsetMs(3_000)
            .setLoadErrorHandlingPolicy(
                object : DefaultLoadErrorHandlingPolicy() {
                    override fun getMinimumLoadableRetryCount(dataType: Int): Int = 2
                }
            )

        val created = ExoPlayer.Builder(app)
            .setRenderersFactory(renderers)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        created.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                handleError(created, error)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_BUFFERING -> emit(Status.BUFFERING, null)
                    Player.STATE_READY -> emit(Status.READY, null)
                    Player.STATE_ENDED -> emit(Status.IDLE, null)
                    Player.STATE_IDLE -> {
                        if (created.playerError != null) {
                            // handleError zaten FAILED yayınlar
                        }
                    }
                }
            }
        })
        created.playWhenReady = true
        exo = created
        return created
    }

    fun play(context: Context, url: String) {
        cancelPending()
        startPlay(context, url)
    }

    /** OSD hemen güncellenir; yalnızca son kanal [ZAP_DEBOUNCE_MS] sonra açılır. */
    fun playDebounced(context: Context, url: String, delayMs: Long = ZAP_DEBOUNCE_MS) {
        cancelPending()
        val app = context.applicationContext
        val task = Runnable { startPlay(app, url) }
        pendingPlay = task
        main.postDelayed(task, delayMs)
    }

    fun cancelPending() {
        pendingPlay?.let { main.removeCallbacks(it) }
        pendingPlay = null
    }

    fun currentUrl(): String? = currentUrl

    fun release() {
        cancelPending()
        playSeq++
        exo?.release()
        exo = null
        currentUrl = null
        downgraded = false
        sameUrlRetries = 0
        callbacks.clear()
    }

    private fun startPlay(context: Context, url: String) {
        pendingPlay = null
        val p = player(context)
        val seq = ++playSeq
        if (
            currentUrl == url &&
            p.mediaItemCount > 0 &&
            p.playerError == null &&
            p.playbackState != Player.STATE_IDLE
        ) {
            p.playWhenReady = true
            if (p.playbackState == Player.STATE_READY) emit(Status.READY, null)
            else emit(Status.BUFFERING, null)
            return
        }
        currentUrl = url
        downgraded = false
        sameUrlRetries = 0
        prepareUrl(p, url, seq, Status.BUFFERING)
    }

    private fun prepareUrl(player: ExoPlayer, url: String, seq: Long, status: Status) {
        if (seq != playSeq) return
        runCatching { player.stop() }
        player.setMediaItem(MediaItem.fromUri(url), /* resetPosition = */ true)
        player.prepare()
        player.playWhenReady = true
        emit(status, null)
    }

    private fun handleError(player: ExoPlayer, error: PlaybackException) {
        val seq = playSeq
        val url = currentUrl ?: run {
            emit(Status.FAILED, error.message)
            return
        }
        if (!downgraded) {
            val fallback = Http.httpFallback(url)
            if (fallback != null) {
                downgraded = true
                currentUrl = fallback
                prepareUrl(player, fallback, seq, Status.RETRYING)
                return
            }
        }
        if (sameUrlRetries < 1) {
            sameUrlRetries++
            emit(Status.RETRYING, null)
            main.postDelayed({
                if (seq != playSeq) return@postDelayed
                val retryUrl = currentUrl ?: return@postDelayed
                prepareUrl(player, retryUrl, seq, Status.RETRYING)
            }, 450)
            return
        }
        emit(Status.FAILED, error.message ?: error.errorCodeName)
    }

    private fun emit(status: Status, message: String?) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            callbacks.forEach { it.onStatus(status, message) }
        } else {
            main.post { callbacks.forEach { it.onStatus(status, message) } }
        }
    }
}
