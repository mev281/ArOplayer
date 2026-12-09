package com.aroplayer.tv

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.aroplayer.tv.data.Playlist
import com.aroplayer.tv.data.Store
import com.aroplayer.tv.net.Http
import com.aroplayer.tv.net.M3uParser
import com.aroplayer.tv.net.PanelClient
import com.aroplayer.tv.net.XtreamClient
import java.util.concurrent.Executors

class SetupActivity : AppCompatActivity() {

    private lateinit var status: TextView
    private lateinit var panelM3u: View
    private lateinit var panelXtream: View
    private lateinit var panelPanel: View
    private lateinit var tabM3u: TextView
    private lateinit var tabXtream: TextView
    private lateinit var tabPanel: TextView

    private var loaded: Playlist? = null
    private var saving = false
    private val io = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setup)

        status = findViewById(R.id.setupStatus)
        panelM3u = findViewById(R.id.panelM3u)
        panelXtream = findViewById(R.id.panelXtream)
        panelPanel = findViewById(R.id.panelPanel)
        tabM3u = findViewById(R.id.tabM3u)
        tabXtream = findViewById(R.id.tabXtream)
        tabPanel = findViewById(R.id.tabPanel)

        val mac = Store.mac(this)
        val pin = Store.pin(this)
        findViewById<TextView>(R.id.deviceMac).text = mac
        findViewById<TextView>(R.id.devicePin).text = pin
        findViewById<TextView>(R.id.panelInfo).text =
            "MAC: $mac\nPIN: $pin\n\nPanelden bu cihaza M3U adresi atandıysa aşağıdaki butonla çekebilirsiniz."

        tabM3u.setOnClickListener { showTab(0) }
        tabXtream.setOnClickListener { showTab(1) }
        tabPanel.setOnClickListener { showTab(2) }
        showTab(0)

        findViewById<Button>(R.id.btnLoadM3u).setOnClickListener {
            val url = findViewById<EditText>(R.id.inputM3u).text.toString().trim()
            if (url.isBlank()) {
                status.text = "M3U adresi boş"
                return@setOnClickListener
            }
            loadM3u(url)
        }

        findViewById<Button>(R.id.btnLoadXtream).setOnClickListener {
            val server = findViewById<EditText>(R.id.inputServer).text.toString().trim()
            val user = findViewById<EditText>(R.id.inputUser).text.toString().trim()
            val pass = findViewById<EditText>(R.id.inputPass).text.toString().trim()
            if (server.isBlank() || user.isBlank() || pass.isBlank()) {
                status.text = "Sunucu, kullanıcı ve şifre gerekli"
                return@setOnClickListener
            }
            loadXtream(server, user, pass)
        }

        findViewById<Button>(R.id.btnRefreshPanel).setOnClickListener {
            loadPanel(mac, pin)
        }

        findViewById<Button>(R.id.btnStart).setOnClickListener {
            val playlist = loaded
            if (playlist == null) {
                status.text = "Önce bir liste yükleyin"
                return@setOnClickListener
            }
            saveAndStart(playlist)
        }

        tabM3u.requestFocus()
    }

    private fun showTab(index: Int) {
        panelM3u.visibility = if (index == 0) View.VISIBLE else View.GONE
        panelXtream.visibility = if (index == 1) View.VISIBLE else View.GONE
        panelPanel.visibility = if (index == 2) View.VISIBLE else View.GONE
        tabM3u.isSelected = index == 0
        tabXtream.isSelected = index == 1
        tabPanel.isSelected = index == 2
    }

    private fun loadM3u(url: String) {
        status.text = getString(R.string.loading)
        runAsync(
            work = {
                val channels = M3uParser.parse(Http.getText(url))
                if (channels.isEmpty()) throw IllegalStateException("Listede kanal bulunamadı")
                Playlist(channels, url)
            },
            onOk = { playlist ->
                loaded = playlist
                status.text = "${playlist.channels.size} kanal, ${playlist.groups.size} kategori hazır"
            },
            onError = { message -> status.text = "Hata: $message" }
        )
    }

    private fun loadXtream(server: String, user: String, pass: String) {
        status.text = getString(R.string.loading)
        runAsync(
            work = {
                val live = XtreamClient.live(server, user, pass)
                val movies = runCatching {
                    XtreamClient.movies(server, user, pass)
                }.getOrDefault(emptyList())
                val series = runCatching {
                    XtreamClient.seriesList(server, user, pass)
                }.getOrDefault(emptyList())
                val all = live + movies + series
                if (all.isEmpty()) throw IllegalStateException("Xtream listesi boş")
                Playlist(all, server)
            },
            onOk = { playlist ->
                loaded = playlist
                status.text = "${playlist.channels.size} kanal, ${playlist.groups.size} kategori hazır"
            },
            onError = { message -> status.text = "Hata: $message" }
        )
    }

    private fun loadPanel(mac: String, pin: String) {
        status.text = getString(R.string.loading)
        runAsync(
            work = {
                val url = PanelClient.fetchPlaylistUrl(mac, pin)
                    ?: throw IllegalStateException("Panelde bu cihaz için liste yok")
                val channels = M3uParser.parse(Http.getText(url))
                if (channels.isEmpty()) throw IllegalStateException("Listede kanal bulunamadı")
                Playlist(channels, url)
            },
            onOk = { playlist ->
                loaded = playlist
                status.text = "Panelden alındı: ${playlist.channels.size} kanal"
            },
            onError = { message -> status.text = "Hata: $message" }
        )
    }

    /**
     * Kaydetme işlemi arka plan iş parçacığında yapılır; 93.000+ kanalda
     * UI thread kilitlenmez ve olası hata çökme yerine dialog olarak gösterilir.
     */
    private fun saveAndStart(playlist: Playlist) {
        if (saving) return
        saving = true
        val button = findViewById<Button>(R.id.btnStart)
        button.isEnabled = false
        status.text = getString(R.string.loading)
        io.execute {
            try {
                Store.savePlaylist(this, playlist)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    saving = false
                    button.isEnabled = true
                    startActivity(Intent(this, HomeActivity::class.java))
                    finish()
                }
            } catch (t: Throwable) {
                val detail = "${t.javaClass.simpleName}: ${t.message.orEmpty()}".trim()
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    saving = false
                    button.isEnabled = true
                    status.text = "Hata: $detail"
                    AlertDialog.Builder(this)
                        .setTitle("Hata")
                        .setMessage(detail)
                        .setPositiveButton("Tamam", null)
                        .show()
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        io.shutdown()
    }

    private fun <T> runAsync(
        work: () -> T,
        onOk: (T) -> Unit,
        onError: (String) -> Unit
    ) {
        Thread {
            try {
                val result = work()
                runOnUiThread { if (!isFinishing) onOk(result) }
            } catch (e: Exception) {
                val message = "${e.javaClass.simpleName}: ${e.message ?: "bilinmeyen hata"}"
                runOnUiThread { if (!isFinishing) onError(message) }
            }
        }.start()
    }
}
