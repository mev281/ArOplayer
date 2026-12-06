package com.aroplayer.tv

import android.os.Bundle
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.media3.ui.PlayerView
import com.aroplayer.tv.player.PlayerHub

class PlayerActivity : AppCompatActivity() {

    private lateinit var playerView: PlayerView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_player)

        playerView = findViewById(R.id.fullPlayer)
        findViewById<TextView>(R.id.fullTitle).text =
            intent.getStringExtra("title") ?: "Canlı Yayın"

        playerView.player = PlayerHub.player(this)
    }

    override fun onStop() {
        super.onStop()
        playerView.player = null
    }

    override fun onDestroy() {
        super.onDestroy()
        // Oynatıcı uygulama genelinde paylaşıldığı için burada serbest bırakılmaz;
        // geri dönüldüğünde ana sayfadaki küçük ekran kaldığı yerden devam eder.
    }
}
