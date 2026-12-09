package com.aroplayer.tv

import android.app.Application
import android.util.Log
import com.aroplayer.tv.net.TrustAllSslHelper
import com.aroplayer.tv.ui.Images
import java.io.File
import java.util.Date

/**
 * Süreç açılır açılmaz SSL gevşetmesini ve çökme kaydını kurar.
 * Böylece hangi ekran önce açılırsa açılsın tüm ağ istekleri aynı ayarı kullanır.
 */
class ArOApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        installCrashLog()
        TrustAllSslHelper.install()
        Images.install(this)
    }

    /** Yakalanmayan hataları filesDir/last_crash.txt içine yazar, sonra sistem işleyicisine bırakır. */
    private fun installCrashLog() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                File(filesDir, "last_crash.txt").writeText(
                    buildString {
                        append(Date()).append('\n')
                        append(thread.name).append('\n')
                        append(Log.getStackTraceString(error))
                    }
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }
}
