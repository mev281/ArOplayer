package com.aroplayer.tv

import android.app.Application
import com.aroplayer.tv.net.TrustAllSslHelper

/**
 * Süreç açılır açılmaz SSL gevşetmesini kurar.
 * Böylece hangi ekran önce açılırsa açılsın tüm ağ istekleri aynı ayarı kullanır.
 */
class ArOApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        TrustAllSslHelper.install()
    }
}
