package com.aroplayer.tv

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.aroplayer.tv.data.Store

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val next = if (Store.hasPlaylist(this)) HomeActivity::class.java else SetupActivity::class.java
        startActivity(Intent(this, next))
        finish()
    }
}
