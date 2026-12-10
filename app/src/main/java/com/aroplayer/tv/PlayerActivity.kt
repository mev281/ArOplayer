package com.aroplayer.tv

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.aroplayer.tv.data.Channel
import com.aroplayer.tv.data.Store
import com.aroplayer.tv.i18n.I18n
import com.aroplayer.tv.net.XtreamClient
import com.aroplayer.tv.player.PlayerHub
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PlayerActivity : AppCompatActivity() {

    private lateinit var playerView: PlayerView
    private lateinit var osdBar: View
    private lateinit var osdNumber: TextView
    private lateinit var osdName: TextView
    private lateinit var osdMeta: TextView
    private lateinit var osdClock: TextView
    private lateinit var vodBar: View
    private lateinit var vodProgress: ProgressBar
    private lateinit var vodTime: TextView

    private val handler = Handler(Looper.getMainLooper())
    private val clockFormat = SimpleDateFormat("HH:mm  dd.MM.yyyy", Locale.getDefault())

    private var live: List<Channel> = emptyList()
    private var index = -1
    private var isVod = false

    private val hideOsd = Runnable {
        osdBar.visibility = View.GONE
        if (isVod) vodBar.visibility = View.GONE
    }

    private val tickProgress = object : Runnable {
        override fun run() {
            val player = PlayerHub.player(this@PlayerActivity)
            val duration = player.duration
            if (duration > 0) {
                val position = player.currentPosition.coerceAtLeast(0)
                vodProgress.progress = ((position * 1000) / duration).toInt().coerceIn(0, 1000)
                vodTime.text = "${format(position)} / ${format(duration)}"
            }
            handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        I18n.load(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_player)

        playerView = findViewById(R.id.fullPlayer)
        osdBar = findViewById(R.id.osdBar)
        osdNumber = findViewById(R.id.osdNumber)
        osdName = findViewById(R.id.osdName)
        osdMeta = findViewById(R.id.osdMeta)
        osdClock = findViewById(R.id.osdClock)
        vodBar = findViewById(R.id.vodBar)
        vodProgress = findViewById(R.id.vodProgress)
        vodTime = findViewById(R.id.vodTime)

        isVod = intent.getStringExtra("kind") == "vod"
        val title = intent.getStringExtra("title") ?: I18n.t("live_now")
        val url = intent.getStringExtra("url")
        val number = intent.getIntExtra("number", 0)

        live = Store.loadPlaylist(this)?.live ?: emptyList()
        index = live.indexOfFirst { it.url == url }

        playerView.resizeMode = when (Store.aspect(this)) {
            1 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            2 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }

        val player = PlayerHub.player(this)
        playerView.player = player
        if (!url.isNullOrBlank() && PlayerHub.currentUrl() != url) {
            PlayerHub.play(this, url)
        }

        player.addListener(object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                updateMeta()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                updateMeta()
            }
        })

        showOsd(number, title)
        if (!isVod && currentUrl.isNotBlank()) { currentEpg = null; epgIo.execute { val epg = XtreamClient.shortEpg(currentUrl); if (!epg.isNullOrBlank()) { currentEpg = epg; handler.post { updateMeta() } } } }
        if (isVod) {
            vodBar.visibility = View.VISIBLE
            handler.post(tickProgress)
        }
    }

    private fun showOsd(number: Int, title: String) {
        osdBar.visibility = View.VISIBLE
        osdNumber.text = if (number > 0) number.toString() else ""
        osdName.text = title
        osdClock.text = clockFormat.format(Date())
        updateMeta()
        handler.removeCallbacks(hideOsd)
        handler.postDelayed(hideOsd, 4000)
    }

    private fun updateMeta() {
        val player = PlayerHub.player(this)
        val format = player.videoFormat
        val label = when {
            format == null -> ""
            format.height >= 2000 -> "4K UHD"
            format.height >= 1000 -> "1080p FHD"
            format.height >= 700 -> "720p HD"
            format.height > 0 -> "${format.height}p SD"
            else -> ""
        }
        val parts = ArrayList<String>()
        if (label.isNotBlank()) parts.add(label)
        if (format != null && format.width > 0 && format.height > 0) {
            parts.add("${format.width}x${format.height}")
        }
        parts.add(currentEpg ?: I18n.t("live_now"))
        osdMeta.text = parts.joinToString("  ·  ")
    }

    private fun format(ms: Long): String {
        val total = ms / 1000
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    private fun zap(step: Int) {
        if (live.isEmpty()) return
        val next = if (index < 0) 0 else (index + step + live.size) % live.size
        index = next
        val channel = live[next]
        PlayerHub.play(this, channel.url)
        showOsd(next + 1, channel.name)
    }

    private fun openChannelList() {
        if (live.isEmpty()) return
        val labels = live.mapIndexed { i, c -> "${i + 1}.  ${c.name}" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(I18n.t("channels"))
            .setItems(labels) { _, which ->
                index = which
                val channel = live[which]
                PlayerHub.play(this, channel.url)
                showOsd(which + 1, channel.name)
            }
            .setNegativeButton(I18n.t("cancel"), null)
            .show()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> {
                    if (!isVod) {
                        zap(-1)
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_DOWN -> {
                    if (!isVod) {
                        zap(1)
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_LEFT -> {
                    if (!isVod && currentUrl.isNotBlank()) { currentEpg = null; epgIo.execute { val epg = XtreamClient.shortEpg(currentUrl); if (!epg.isNullOrBlank()) { currentEpg = epg; handler.post { updateMeta() } } } }
        if (isVod) {
                        seekBy(-15_000)
                        return true
                    }
                    openChannelList()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (!isVod && currentUrl.isNotBlank()) { currentEpg = null; epgIo.execute { val epg = XtreamClient.shortEpg(currentUrl); if (!epg.isNullOrBlank()) { currentEpg = epg; handler.post { updateMeta() } } } }
        if (isVod) {
                        seekBy(15_000)
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    val player = PlayerHub.player(this)
                    if (!isVod && currentUrl.isNotBlank()) { currentEpg = null; epgIo.execute { val epg = XtreamClient.shortEpg(currentUrl); if (!epg.isNullOrBlank()) { currentEpg = epg; handler.post { updateMeta() } } } }
        if (isVod) {
                        if (player.isPlaying) player.pause() else player.play()
                    }
                    showOsd(index + 1, osdName.text.toString())
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    val player = PlayerHub.player(this)
                    if (player.isPlaying) player.pause() else player.play()
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun seekBy(deltaMs: Long) {
        val player = PlayerHub.player(this)
        val target = (player.currentPosition + deltaMs)
            .coerceAtLeast(0)
            .coerceAtMost(if (player.duration > 0) player.duration else Long.MAX_VALUE)
        player.seekTo(target)
        vodBar.visibility = View.VISIBLE
        handler.removeCallbacks(hideOsd)
        handler.postDelayed(hideOsd, 3000)
    }

    override fun onStop() {
        super.onStop()
        playerView.player = null
    }

    override fun onDestroy() {
        super.onDestroy()
        epgIo.shutdownNow()
        handler.removeCallbacksAndMessages(null)
        // Oynatıcı uygulama genelinde paylaşıldığı için burada serbest bırakılmaz;
        // geri dönüldüğünde ana sayfadaki arka plan yayını kaldığı yerden devam eder.
    }
}
