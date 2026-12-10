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

    /** Ülke adı (büyük harf) -> kod; tam ad eşleşmesi için O(1) arama. */
    private val LABEL_TO_CODE: Map<String, String> by lazy {
        COUNTRIES.entries.associate { it.value.uppercase() to it.key }
    }

    /** Ülke etiketleri, uzundan kısa doğru; ad içinde arama için. */
    private val LABELS_BY_LENGTH: List<Pair<String, String>> by lazy {
        COUNTRIES.entries
            .map { it.value.uppercase() to it.key }
            .sortedByDescending { it.first.length }
    }

    private val SEPARATORS = charArrayOf(':', '|', '-', '_')

    /** Grup adından ülke kodunu çıkarır; bulunamazsa null. */
    fun countryCode(group: String): String? = prefixCode(group)

    /**
     * Ülke kodunu önce grup adından, bulunamazsa kanal adının başındaki
     * koddan (`TR: TRT 1 HD`) veya içindeki ülke adından çıkarır.
     */
    fun countryCodeOf(group: String?, name: String?): String? {
        prefixCode(group.orEmpty())?.let { return it }
        prefixCode(name.orEmpty())?.let { return it }
        val upper = name.orEmpty().uppercase()
        if (upper.isNotBlank()) {
            for ((label, code) in LABELS_BY_LENGTH) {
                if (upper.contains(label)) return code
            }
        }
        return null
    }

    /**
     * Ön ek kodunu tek adımda bulur: ilk ayırıcıya (`:` `|` `-` `_` boşluk)
     * kadar olan 2-3 karakterlik baş kısım ülke tablosunda aranır.
     * Döngü yok, karmaşıklık O(1).
     */
    private fun prefixCode(source: String): String? {
        val trimmed = source.trim()
        if (trimmed.isEmpty()) return null
        val upper = trimmed.uppercase()

        var end = 0
        val limit = minOf(upper.length, 4)
        while (end < limit && upper[end] !in SEPARATORS && upper[end] != ' ') end++
        if (end in 2..3) {
            val head = upper.substring(0, end)
            if (COUNTRIES.containsKey(head)) return head
        }

        return LABEL_TO_CODE[upper]
    }

    /** GB ve UK aynı ülkeyi gösterir; tek kodda birleştirilir. */
    fun normalize(code: String): String =
        if (code.equals("GB", ignoreCase = true)) "UK" else code.uppercase()

    /** Ülke kodunun görünen adı. */
    fun countryName(code: String): String = COUNTRIES[normalize(code)] ?: code

    /** Ülke kodunun bayrak emojisi. */
    fun flag(code: String): String { if (code.equals("AR", ignoreCase = true)) return "🌐";
        val iso = if (code.equals("UK", ignoreCase = true)) "GB" else code.uppercase()
        if (iso.length != 2 || iso.any { it !in 'A'..'Z' }) return "🏳"
        val base = 0x1F1E6 - 'A'.code
        return String(Character.toChars(base + iso[0].code)) +
            String(Character.toChars(base + iso[1].code))
    }

    /** Kanalların ülke kodları, kanal sayısına göre çoktan aza sıralı. */
    fun countriesIn(channels: List<Channel>): List<Pair<String, Int>> {
        val counts = LinkedHashMap<String, Int>()
        for (channel in channels) {
            val code = channel.country
                ?: countryCodeOf(channel.group, channel.name)
                ?: continue
            val key = normalize(code)
            counts[key] = (counts[key] ?: 0) + 1
        }
        return counts.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, Int>> { it.value }
                    .thenBy { countryName(it.key) }
            )
            .map { it.key to it.value }
    }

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
