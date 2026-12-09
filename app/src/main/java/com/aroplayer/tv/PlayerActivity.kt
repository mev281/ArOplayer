package com.aroplayer.tv

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.aroplayer.tv.data.Channel
import com.aroplayer.tv.data.Store
import com.aroplayer.tv.i18n.I18n
import com.aroplayer.tv.player.PlayerHub
import com.aroplayer.tv.ui.ChannelAdapter
import com.aroplayer.tv.ui.Images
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
    private lateinit var osdLogo: ImageView
    private lateinit var osdSpinner: ProgressBar
    private lateinit var vodBar: View
    private lateinit var vodProgress: ProgressBar
    private lateinit var vodTime: TextView
    private lateinit var channelOverlay: View
    private lateinit var overlayList: RecyclerView

    private val handler = Handler(Looper.getMainLooper())
    private val clockFormat = SimpleDateFormat("HH:mm  dd.MM.yyyy", Locale.getDefault())

    private var live: List<Channel> = emptyList()
    private var index = -1
    private var isVod = false
    private var stickyOsd = false
    private var lastStatus = PlayerHub.Status.IDLE

    private lateinit var overlayAdapter: ChannelAdapter

    private val hideOsd = Runnable {
        if (stickyOsd) return@Runnable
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

    private val hubCallback = PlayerHub.Callback { status, message ->
        if (isFinishing || isDestroyed) return@Callback
        lastStatus = status
        when (status) {
            PlayerHub.Status.BUFFERING, PlayerHub.Status.RETRYING -> {
                stickyOsd = true
                osdSpinner.visibility = View.VISIBLE
                osdMeta.text = if (status == PlayerHub.Status.RETRYING) {
                    I18n.t("retrying")
                } else {
                    I18n.t("buffering")
                }
                showOsd(currentNumber(), osdName.text.toString(), keepVisible = true)
            }
            PlayerHub.Status.READY -> {
                stickyOsd = false
                osdSpinner.visibility = View.GONE
                updateMeta()
                scheduleHideOsd(4000)
            }
            PlayerHub.Status.FAILED -> {
                stickyOsd = true
                osdSpinner.visibility = View.GONE
                osdMeta.text = I18n.t("stream_error")
                showOsd(currentNumber(), osdName.text.toString(), keepVisible = true)
            }
            PlayerHub.Status.IDLE -> {
                stickyOsd = false
                osdSpinner.visibility = View.GONE
                if (!message.isNullOrBlank()) osdMeta.text = message
            }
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
        osdLogo = findViewById(R.id.osdLogo)
        osdSpinner = findViewById(R.id.osdSpinner)
        vodBar = findViewById(R.id.vodBar)
        vodProgress = findViewById(R.id.vodProgress)
        vodTime = findViewById(R.id.vodTime)
        channelOverlay = findViewById(R.id.channelOverlay)
        overlayList = findViewById(R.id.overlayList)

        isVod = intent.getStringExtra("kind") == "vod"
        val title = intent.getStringExtra("title") ?: I18n.t("live_now")
        val url = intent.getStringExtra("url")
        val number = intent.getIntExtra("number", 0)

        live = Store.loadPlaylist(this)?.live ?: emptyList()
        index = live.indexOfFirst { it.url == url }

        overlayAdapter = ChannelAdapter { pickedIndex, channel ->
            index = pickedIndex
            hideChannelOverlay()
            PlayerHub.play(this, channel.url)
            showOsd(pickedIndex + 1, channel.name, keepVisible = true)
        }
        overlayList.layoutManager = LinearLayoutManager(this)
        overlayList.setHasFixedSize(true)
        overlayList.setItemViewCacheSize(24)
        overlayList.adapter = overlayAdapter
        findViewById<TextView>(R.id.overlayTitle).text = I18n.t("channels")

        playerView.resizeMode = when (Store.aspect(this)) {
            1 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            2 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }

        val player = PlayerHub.player(this)
        playerView.player = player
        PlayerHub.addCallback(hubCallback)
        if (!url.isNullOrBlank() && PlayerHub.currentUrl() != url) {
            PlayerHub.play(this, url)
        } else if (player.playbackState == Player.STATE_BUFFERING) {
            hubCallback.onStatus(PlayerHub.Status.BUFFERING, null)
        }

        showOsd(number, title)
        if (isVod) {
            vodBar.visibility = View.VISIBLE
            handler.post(tickProgress)
        }
    }

    private fun currentNumber(): Int = if (index >= 0) index + 1 else 0

    private fun showOsd(number: Int, title: String, keepVisible: Boolean = false) {
        osdBar.visibility = View.VISIBLE
        osdNumber.text = if (number > 0) number.toString() else ""
        osdName.text = title
        osdClock.text = clockFormat.format(Date())
        Images.loadOsdLogo(osdLogo, live.getOrNull(index)?.logo)
        if (lastStatus == PlayerHub.Status.READY || lastStatus == PlayerHub.Status.IDLE) {
            updateMeta()
        }
        if (keepVisible) {
            stickyOsd = true
            handler.removeCallbacks(hideOsd)
        } else {
            stickyOsd = lastStatus == PlayerHub.Status.FAILED ||
                lastStatus == PlayerHub.Status.BUFFERING ||
                lastStatus == PlayerHub.Status.RETRYING
            if (stickyOsd) handler.removeCallbacks(hideOsd)
            else scheduleHideOsd(4000)
        }
    }

    private fun scheduleHideOsd(delayMs: Long) {
        handler.removeCallbacks(hideOsd)
        handler.postDelayed(hideOsd, delayMs)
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
        parts.add(I18n.t("live_now"))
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
        stickyOsd = true
        osdSpinner.visibility = View.VISIBLE
        osdMeta.text = I18n.t("buffering")
        showOsd(next + 1, channel.name, keepVisible = true)
        PlayerHub.playDebounced(this, channel.url)
    }

    private fun openChannelList() {
        if (live.isEmpty()) return
        overlayAdapter.submit(live, emptySet()) {
            if (index in live.indices) {
                overlayAdapter.select(index)
                overlayList.scrollToPosition(index)
            }
        }
        channelOverlay.visibility = View.VISIBLE
        overlayList.requestFocus()
    }

    private fun hideChannelOverlay() {
        channelOverlay.visibility = View.GONE
    }

    private fun overlayOpen(): Boolean = channelOverlay.visibility == View.VISIBLE

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (overlayOpen()) {
                when (event.keyCode) {
                    KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> {
                        hideChannelOverlay()
                        return true
                    }
                }
                return super.dispatchKeyEvent(event)
            }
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
                    if (isVod) {
                        seekBy(-15_000)
                        return true
                    }
                    openChannelList()
                    return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT -> {
                    if (isVod) {
                        seekBy(15_000)
                        return true
                    }
                }
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    val player = PlayerHub.player(this)
                    if (isVod) {
                        if (player.isPlaying) player.pause() else player.play()
                    } else if (lastStatus == PlayerHub.Status.FAILED) {
                        val channel = live.getOrNull(index)
                        if (channel != null) PlayerHub.play(this, channel.url)
                    }
                    showOsd(currentNumber(), osdName.text.toString())
                    return true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    val player = PlayerHub.player(this)
                    if (player.isPlaying) player.pause() else player.play()
                    return true
                }
                KeyEvent.KEYCODE_BACK -> {
                    PlayerHub.cancelPending()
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
        stickyOsd = false
        scheduleHideOsd(3000)
    }

    override fun onStop() {
        super.onStop()
        playerView.player = null
    }

    override fun onDestroy() {
        PlayerHub.removeCallback(hubCallback)
        PlayerHub.cancelPending()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
        // Oynatıcı uygulama genelinde paylaşıldığı için burada serbest bırakılmaz;
        // geri dönüldüğünde ana sayfadaki arka plan yayını kaldığı yerden devam eder.
    }
}
