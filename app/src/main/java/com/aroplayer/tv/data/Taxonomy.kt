package com.aroplayer.tv.data

/**
 * M3U grup adlarından ülke ve alt kategori çıkarımı.
 *
 * Örnek grup adları: "TR: Haber", "DE| Sport", "UK: News", "US - Movies".
 */
object Taxonomy {

    /** Ülke ön eki -> görünen ad. */
    private val COUNTRIES = linkedMapOf(
        "TR" to "Türkiye",
        "DE" to "Almanya",
        "AT" to "Avusturya",
        "CH" to "İsviçre",
        "UK" to "Birleşik Krallık",
        "GB" to "Birleşik Krallık",
        "US" to "ABD",
        "FR" to "Fransa",
        "NL" to "Hollanda",
        "BE" to "Belçika",
        "AR" to "Arapça",
        "IT" to "İtalya",
        "ES" to "İspanya",
        "PT" to "Portekiz",
        "RU" to "Rusya",
        "PL" to "Polonya",
        "RO" to "Romanya",
        "BG" to "Bulgaristan",
        "GR" to "Yunanistan",
        "AL" to "Arnavutluk",
        "BA" to "Bosna",
        "HR" to "Hırvatistan",
        "RS" to "Sırbistan",
        "MK" to "Makedonya",
        "HU" to "Macaristan",
        "CZ" to "Çekya",
        "SK" to "Slovakya",
        "SE" to "İsveç",
        "NO" to "Norveç",
        "DK" to "Danimarka",
        "FI" to "Finlandiya",
        "IE" to "İrlanda",
        "CA" to "Kanada",
        "AU" to "Avustralya",
        "BR" to "Brezilya",
        "MX" to "Meksika",
        "IN" to "Hindistan",
        "PK" to "Pakistan",
        "AZ" to "Azerbaycan",
        "KZ" to "Kazakistan",
        "UA" to "Ukrayna",
        "IL" to "İsrail",
        "IR" to "İran",
        "SA" to "Suudi Arabistan",
        "AE" to "BAE",
        "EG" to "Mısır",
        "MA" to "Fas",
        "ZA" to "Güney Afrika",
        "CN" to "Çin",
        "JP" to "Japonya",
        "KR" to "Kore",
        "TH" to "Tayland",
        "ID" to "Endonezya"
    )

    /** Alt kategori anahtarları (sıralama burada belirlenir). */
    val SUB_KEYS = listOf(
        "all", "news", "sport", "docu", "cinema", "kids", "music", "national"
    )

    private val SUB_KEYWORDS = mapOf(
        "news" to listOf("HABER", "NEWS", "NACHRICHT", "NOTICIA", "NOTIZIE", "INFO", "ACTUAL"),
        "sport" to listOf("SPOR", "SPORT", "DEPORTE", "FUDBAL", "FUTBOL"),
        "docu" to listOf("BELGESEL", "DOCU", "DOKU", "DOKUMENT", "DISCOVERY", "NAT GEO"),
        "cinema" to listOf("SINEMA", "CINEMA", "KINO", "MOVIE", "FILM", "VOD"),
        "kids" to listOf("COCUK", "KIDS", "KINDER", "INFANTIL", "CARTOON", "ANIME"),
        "music" to listOf("MUZIK", "MUSIC", "MUSIK", "RADYO", "RADIO"),
        "national" to listOf("ULUSAL", "GENEL", "GENERAL", "NATIONAL", "MAIN", "YEREL")
    )

    /** Grup adından ülke kodunu çıkarır; bulunamazsa null. */
    fun countryCode(group: String): String? {
        val head = group.trim().substringBefore(':').substringBefore('|')
            .substringBefore('-').substringBefore('_').trim().uppercase()
        if (head.length in 2..3 && COUNTRIES.containsKey(head)) return head
        val upper = group.uppercase()
        for (code in COUNTRIES.keys) {
            if (                upper.startsWith("$code:") || upper.startsWith("$code|") ||
                upper.startsWith("$code -") || upper.startsWith("${code}_")
            ) {
                return code
            }
        }
        return null
    }

    /** Ülke kodunun görünen adı. */
    fun countryName(code: String): String = COUNTRIES[code] ?: code

    /** Listede geçen ülke kodları, görünen ada göre sıralı. */
    fun countriesIn(groups: List<String>): List<String> =
        groups.mapNotNull { countryCode(it) }
            .distinct()
            .sortedBy { countryName(it) }

    /** Grup adından alt kategori anahtarını çıkarır. */
    fun subKey(group: String): String {
        val upper = group.uppercase()
        for ((key, words) in SUB_KEYWORDS) {
            if (words.any { upper.contains(it) }) return key
        }
        return "national"
    }

    /** Alt kategori anahtarının görünen adı (dil bağımsız anahtar döner). */
    fun subLabelKey(key: String): String = "sub_$key"
}
