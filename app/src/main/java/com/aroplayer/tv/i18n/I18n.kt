package com.aroplayer.tv.i18n

import android.content.Context

/** Arayüz dili. */
enum class Lang(val code: String, val label: String) {
    TR("tr", "Türkçe"),
    DE("de", "Deutsch"),
    EN("en", "English");

    companion object {
        fun from(code: String?): Lang =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: TR
    }
}

/**
 * Uygulama içi çoklu dil.
 *
 * Metinler kod içinde tutulur; dil değiştiğinde ekranlar yeniden bağlanır,
 * uygulama yeniden başlatılmaz.
 */
object I18n {

    private const val PREFS = "aroplayer"
    private const val KEY = "ui_lang"

    @Volatile
    var lang: Lang = Lang.TR
        private set

    fun load(context: Context) {
        val code = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
        lang = Lang.from(code)
    }

    fun set(context: Context, value: Lang) {
        lang = value
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, value.code)
            .apply()
    }

    fun t(key: String): String {
        EXTRA[lang]?.get(key)?.let { return it }
        val table = when (lang) {
            Lang.TR -> TR
            Lang.DE -> DE
            Lang.EN -> EN
        }
        return table[key] ?: TR[key] ?: key
    }

    private val EXTRA: Map<Lang, Map<String, String>> = mapOf(
        Lang.TR to mapOf(
            "install_permission_title" to "Kurulum izni gerekli",
            "install_permission_body" to
                "Güncellemeyi kurmak için bu uygulamaya \"Bilinmeyen kaynaklar\" iznini vermeniz gerekiyor.",
            "open_settings" to "Ayarları Aç"
        ),
        Lang.DE to mapOf(
            "install_permission_title" to "Installationsberechtigung nötig",
            "install_permission_body" to
                "Um das Update zu installieren, muss diese App \"Unbekannte Quellen\" erlauben.",
            "open_settings" to "Einstellungen öffnen"
        ),
        Lang.EN to mapOf(
            "install_permission_title" to "Install permission required",
            "install_permission_body" to
                "To install the update, this app needs permission to install unknown apps.",
            "open_settings" to "Open Settings"
        )
    )

    private val TR = mapOf(
        "tab_live" to "Canlı TV",
        "tab_movies" to "Filmler",
        "tab_series" to "Diziler",
        "tab_settings" to "Ayarlar",
        "favorites" to "★ Favoriler",
        "all" to "Tümü",
        "channels" to "Kanallar",
        "categories" to "Kategoriler",
        "countries" to "Ülkeler",
        "sub_all" to "Tümü",
        "sub_news" to "Haber",
        "sub_sport" to "Spor",
        "sub_docu" to "Belgesel",
        "sub_cinema" to "Sinema",
        "sub_kids" to "Çocuk",
        "sub_music" to "Müzik",
        "sub_national" to "Ulusal / Genel",
        "newest" to "En Yeniler",
        "classics" to "Klasikler",
        "year_range" to "Yıl Aralığı",
        "search" to "Ara",
        "search_hint" to "Film veya dizi ara",
        "no_items" to "İçerik yok",
        "seasons" to "Sezonlar",
        "episodes" to "Bölümler",
        "settings_language" to "Dil Seçimi",
        "settings_aspect" to "Görüntü Oranı",
        "aspect_fit" to "Sığdır",
        "aspect_fill" to "Tam Ekran",
        "aspect_zoom" to "Yakınlaştır",
        "settings_playlist" to "Yeni Playlist / Xtream / Panel",
        "settings_device" to "Cihaz MAC + PIN",
        "settings_update" to "Güncellemeleri Kontrol Et",
        "settings_about" to "Sürüm",
        "loading" to "Yükleniyor...",
        "error" to "Hata",
        "ok" to "Tamam",
        "cancel" to "İptal",
        "now" to "Şimdi",
        "later" to "Daha Sonra",
        "update_title" to "Yeni Güncelleme Mevcut",
        "update_now" to "Şimdi Güncelle",
        "downloading" to "İndiriliyor",
        "up_to_date" to "Uygulama güncel",
        "checking" to "Kontrol ediliyor...",
        "resolution" to "Çözünürlük",
        "live_now" to "Canlı",
        "buffering" to "Bağlanıyor...",
        "retrying" to "Yeniden deneniyor...",
        "stream_error" to "Yayın açılamadı · OK ile tekrar dene"
    )

    private val DE = mapOf(
        "tab_live" to "Live TV",
        "tab_movies" to "Filme",
        "tab_series" to "Serien",
        "tab_settings" to "Einstellungen",
        "favorites" to "★ Favoriten",
        "all" to "Alle",
        "channels" to "Sender",
        "categories" to "Kategorien",
        "countries" to "Länder",
        "sub_all" to "Alle",
        "sub_news" to "Nachrichten",
        "sub_sport" to "Sport",
        "sub_docu" to "Doku",
        "sub_cinema" to "Kino",
        "sub_kids" to "Kinder",
        "sub_music" to "Musik",
        "sub_national" to "National / Allgemein",
        "newest" to "Neueste",
        "classics" to "Klassiker",
        "year_range" to "Jahresbereich",
        "search" to "Suchen",
        "search_hint" to "Film oder Serie suchen",
        "no_items" to "Kein Inhalt",
        "seasons" to "Staffeln",
        "episodes" to "Folgen",
        "settings_language" to "Sprache",
        "settings_aspect" to "Bildformat",
        "aspect_fit" to "Anpassen",
        "aspect_fill" to "Vollbild",
        "aspect_zoom" to "Zoom",
        "settings_playlist" to "Neue Playlist / Xtream / Panel",
        "settings_device" to "Geräte-MAC + PIN",
        "settings_update" to "Nach Updates suchen",
        "settings_about" to "Version",
        "loading" to "Lädt...",
        "error" to "Fehler",
        "ok" to "OK",
        "cancel" to "Abbrechen",
        "now" to "Jetzt",
        "later" to "Später",
        "update_title" to "Neues Update verfügbar",
        "update_now" to "Jetzt aktualisieren",
        "downloading" to "Wird heruntergeladen",
        "up_to_date" to "App ist aktuell",
        "checking" to "Wird geprüft...",
        "resolution" to "Auflösung",
        "live_now" to "Live",
        "buffering" to "Verbinden...",
        "retrying" to "Neuer Versuch...",
        "stream_error" to "Stream fehlgeschlagen · OK zum Wiederholen"
    )

    private val EN = mapOf(
        "tab_live" to "Live TV",
        "tab_movies" to "Movies",
        "tab_series" to "Series",
        "tab_settings" to "Settings",
        "favorites" to "★ Favorites",
        "all" to "All",
        "channels" to "Channels",
        "categories" to "Categories",
        "countries" to "Countries",
        "sub_all" to "All",
        "sub_news" to "News",
        "sub_sport" to "Sport",
        "sub_docu" to "Documentary",
        "sub_cinema" to "Cinema",
        "sub_kids" to "Kids",
        "sub_music" to "Music",
        "sub_national" to "National / General",
        "newest" to "Newest",
        "classics" to "Classics",
        "year_range" to "Year Range",
        "search" to "Search",
        "search_hint" to "Search movie or series",
        "no_items" to "No content",
        "seasons" to "Seasons",
        "episodes" to "Episodes",
        "settings_language" to "Language",
        "settings_aspect" to "Aspect Ratio",
        "aspect_fit" to "Fit",
        "aspect_fill" to "Full Screen",
        "aspect_zoom" to "Zoom",
        "settings_playlist" to "New Playlist / Xtream / Panel",
        "settings_device" to "Device MAC + PIN",
        "settings_update" to "Check for Updates",
        "settings_about" to "Version",
        "loading" to "Loading...",
        "error" to "Error",
        "ok" to "OK",
        "cancel" to "Cancel",
        "now" to "Now",
        "later" to "Later",
        "update_title" to "New Update Available",
        "update_now" to "Update Now",
        "downloading" to "Downloading",
        "up_to_date" to "App is up to date",
        "checking" to "Checking...",
        "resolution" to "Resolution",
        "live_now" to "Live",
        "buffering" to "Connecting...",
        "retrying" to "Retrying...",
        "stream_error" to "Stream failed · OK to retry"
    )
}
