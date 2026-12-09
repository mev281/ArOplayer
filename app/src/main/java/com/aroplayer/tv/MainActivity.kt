package com.aroplayer.tv

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.aroplayer.tv.data.Store
import com.aroplayer.tv.net.TrustAllSslHelper

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        TrustAllSslHelper.applyIpv4Preference()
        TrustAllSslHelper.install()
        super.onCreate(savedInstanceState)
        val next = if (Store.hasPlaylistFast(this)) HomeActivity::class.java
        else SetupActivity::class.java
        startActivity(Intent(this, next))
        finish()
    }
}
