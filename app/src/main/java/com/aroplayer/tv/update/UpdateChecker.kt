package com.aroplayer.tv.update

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import com.aroplayer.tv.BuildConfig
import com.aroplayer.tv.i18n.I18n
import com.aroplayer.tv.net.Http
import java.io.File
import java.util.concurrent.Executors
import okhttp3.Request
import org.json.JSONObject

/**
 * Uygulama içi otomatik güncelleme.
 *
 * GitHub'daki en son sürümü kontrol eder, yeni sürüm varsa kumanda ile
 * seçilebilen bir pencere gösterir, APK'yı cacheDir'e indirir ve
 * FileProvider URI'si ile Android kurulum ekranını açar.
 */
object UpdateChecker {

    private const val API =
        "https://api.github.com/repos/mev281/ArOplayer/releases/latest"
    private const val APK_NAME = "ArOplayer.apk"

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var running = false

    private data class ReleaseInfo(val version: String, val apkUrl: String)

    /** Ana ekran açıldığında arka planda çağrılır; hata olursa sessizce döner. */
    fun check(activity: Activity, manual: Boolean = false) {
        if (running) return
        running = true
        io.execute {
            val info = runCatching { fetchLatest() }.getOrNull()
            running = false
            if (info == null) {
                if (manual) {
                    main.post {
                        if (!activity.isFinishing) {
                            toast(activity, I18n.t("error"))
                        }
                    }
                }
                return@execute
            }
            if (!isNewer(info.version, BuildConfig.VERSION_NAME)) {
                if (manual) {
                    main.post {
                        if (!activity.isFinishing) {
                            toast(activity, I18n.t("up_to_date"))
                        }
                    }
                }
                return@execute
            }
            main.post { if (!activity.isFinishing) prompt(activity, info) }
        }
    }

    private fun toast(activity: Activity, message: String) {
        android.widget.Toast.makeText(activity, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun fetchLatest(): ReleaseInfo? {
        val body = Http.getText(
            API,
            headers = mapOf("Accept" to "application/vnd.github+json")
        )
        val root = JSONObject(body)
        val tag = root.optString("tag_name").trim()
        if (tag.isBlank()) return null

        val assets = root.optJSONArray("assets") ?: return null
        var url: String? = null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name")
            if (name.equals(APK_NAME, ignoreCase = true)) {
                url = asset.optString("browser_download_url")
                break
            }
        }
        if (url.isNullOrBlank()) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    url = asset.optString("browser_download_url")
                    break
                }
            }
        }
        if (url.isNullOrBlank()) return null
        return ReleaseInfo(tag.removePrefix("v").removePrefix("V"), url)
    }

    /** "2.0.5" > "2.0.4" gibi sayısal karşılaştırma. */
    private fun isNewer(remote: String, current: String): Boolean {
        val a = remote.split('.').map { it.toIntOrNull() ?: 0 }
        val b = current.split('.').map { it.toIntOrNull() ?: 0 }
        val size = maxOf(a.size, b.size)
        for (i in 0 until size) {
            val left = a.getOrElse(i) { 0 }
            val right = b.getOrElse(i) { 0 }
            if (left != right) return left > right
        }
        return false
    }

    private fun prompt(activity: Activity, info: ReleaseInfo) {
        AlertDialog.Builder(activity)
            .setTitle(I18n.t("update_title"))
            .setMessage(
                "${info.version}\n" +
                    "${I18n.t("settings_about")}: ${BuildConfig.VERSION_NAME}"
            )
            .setPositiveButton(I18n.t("update_now")) { _, _ -> startDownload(activity, info) }
            .setNegativeButton(I18n.t("later"), null)
            .show()
    }

    private fun startDownload(activity: Activity, info: ReleaseInfo) {
        val density = activity.resources.displayMetrics.density
        val padding = (24 * density).toInt()

        val bar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        val label = TextView(activity).apply {
            text = "${I18n.t("downloading")}… %0"
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, 0)
            addView(
                label,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
            addView(
                bar,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = padding / 2 }
            )
        }

        val dialog = AlertDialog.Builder(activity)
            .setTitle(I18n.t("downloading"))
            .setView(box)
            .setCancelable(false)
            .setNegativeButton(I18n.t("cancel"), null)
            .create()
        dialog.show()

        io.execute {
            val target = File(activity.cacheDir, APK_NAME)
            val result = runCatching {
                if (target.exists()) target.delete()
                download(info.apkUrl, target) { percent ->
                    main.post {
                        bar.progress = percent
                        label.text = "${I18n.t("downloading")}… %$percent"
                    }
                }
                target
            }
            main.post {
                if (dialog.isShowing) dialog.dismiss()
                if (activity.isFinishing) return@post
                result.onSuccess { install(activity, it) }
                    .onFailure {
                        AlertDialog.Builder(activity)
                            .setTitle(I18n.t("error"))
                            .setMessage(Http.describe(it))
                            .setPositiveButton(I18n.t("ok"), null)
                            .show()
                    }
            }
        }
    }

    private fun download(url: String, target: File, onProgress: (Int) -> Unit) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", Http.UA)
            .header("Accept", "application/octet-stream")
            .build()
        Http.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("HTTP ${response.code}")
            }
            val body = response.body ?: throw IllegalStateException("Boş yanıt")
            val total = body.contentLength()
            var written = 0L
            var lastPercent = -1
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        written += read
                        if (total > 0) {
                            val percent = ((written * 100) / total).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                onProgress(percent)
                            }
                        }
                    }
                    output.flush()
                }
            }
            if (written <= 0L) throw IllegalStateException("APK indirilemedi")
        }
    }

    private fun install(activity: Activity, apk: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !activity.packageManager.canRequestPackageInstalls()
        ) {
            AlertDialog.Builder(activity)
                .setTitle(I18n.t("install_permission_title"))
                .setMessage(I18n.t("install_permission_body"))
                .setPositiveButton(I18n.t("open_settings")) { _, _ ->
                    runCatching {
                        activity.startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                Uri.parse("package:${activity.packageName}")
                            )
                        )
                    }
                }
                .setNegativeButton(I18n.t("cancel"), null)
                .show()
            return
        }

        val uri = FileProvider.getUriForFile(
            activity,
            "${activity.packageName}.fileprovider",
            apk
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { activity.startActivity(intent) }
            .onFailure {
                AlertDialog.Builder(activity)
                    .setTitle("Kurulum açılamadı")
                    .setMessage(Http.describe(it))
                    .setPositiveButton("Tamam", null)
                    .show()
            }
    }
}
