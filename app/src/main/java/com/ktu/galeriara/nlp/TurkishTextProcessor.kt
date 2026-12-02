package com.ktu.galeriara.nlp

import java.util.Locale

data class ParsedTurkishQuery(
    val rawQuery: String,
    val normalizedTokens: List<String>,
    val stemmedTokens: List<String>,
    val expandedTerms: Map<String, Float>,
    val colorHints: Set<String>,
    val seasonHints: Set<String>,
    val timeHints: Set<String>
)

/**
 * Türkçe doğal dil istemlerini temizleyen, karakter normalizasyonu yapan,
 * hafif ek ayrıştırması (stemming) ve görsel kavram eş anlamlı genişletmesi uygulayan modül.
 */
object TurkishTextProcessor {

    private val TURKISH_LOCALE: Locale = Locale.forLanguageTag("tr-TR")

    private val STOP_WORDS = setOf(
        "bir", "ve", "ile", "icin", "gibi", "olan", "oldugu", "daha", "cok", "az",
        "bu", "su", "o", "de", "da", "mi", "mu", "ne", "en", "her", "tum",
        "fotograf", "fotograflar", "fotografi", "resim", "resimler", "resmi",
        "kare", "gorsel", "goster", "bul", "ara", "cekilen", "cekilmis", "icinde",
        "icindeki", "ustunde", "altinda", "yaninda", "var", "olanlar", "seyler", "bana"
    )

    private val KNOWN_COLORS = setOf(
        "kirmizi", "turuncu", "sari", "yesil", "mavi", "lacivert", "turkuaz",
        "mor", "pembe", "kahverengi", "siyah", "beyaz", "gri", "altin", "pastel"
    )

    private val KNOWN_SEASONS = setOf("ilkbahar", "yaz", "sonbahar", "kis")
    private val KNOWN_TIMES = setOf("sabah", "ogle", "aksam", "gece")

    /**
     * Sık kullanılan Türkçe çekim ekleri (uzundan kısaya sıralı).
     */
    private val SUFFIXES = listOf(
        "larindan", "lerinden", "larinda", "lerinde", "larimiz", "lerimiz",
        "lardaki", "lerdeki", "lardan", "lerden",
        "larda", "lerde", "daki", "deki", "taki", "teki",
        "ndan", "nden", "lari", "leri", "lara", "lere",
        "dan", "den", "tan", "ten", "lar", "ler",
        "nin", "nun", "lik", "luk", "siz", "suz", "cil", "sel", "sal",
        "da", "de", "ta", "te", "li", "lu", "ci", "cu",
        "in", "un", "si", "su", "ya", "ye"
    )

    /**
     * Türkçe görsel kavram sözlüğü:
     * Anahtar (ASCII-folded) -> ilişkili kavramlar ve ağırlıkları.
     */
    private val CONCEPT_EXPANSIONS: Map<String, List<Pair<String, Float>>> = mapOf(
        // Gün batımı & gökyüzü
        "gunbatimi" to listOf("gun" to 0.9f, "batimi" to 0.9f, "turuncu" to 0.75f, "kizil" to 0.7f, "aksam" to 0.75f, "sahil" to 0.55f, "sari" to 0.45f, "sicak" to 0.5f),
        "batimi" to listOf("gunbatimi" to 1.0f, "turuncu" to 0.7f, "aksam" to 0.75f, "ufuk" to 0.6f),
        "gunes" to listOf("gunduz" to 0.8f, "gunesli" to 0.95f, "sari" to 0.65f, "parlak" to 0.6f, "yaz" to 0.5f, "sicak" to 0.5f),
        "gunesli" to listOf("gunes" to 0.9f, "gunduz" to 0.8f, "parlak" to 0.7f, "mavi" to 0.45f),
        "gokyuzu" to listOf("mavi" to 0.75f, "bulut" to 0.65f, "acik" to 0.5f, "dis" to 0.5f, "manzara" to 0.5f),
        "bulut" to listOf("gokyuzu" to 0.8f, "beyaz" to 0.5f, "mavi" to 0.55f),
        "yildiz" to listOf("gece" to 0.95f, "karanlik" to 0.8f, "gokyuzu" to 0.7f, "ay" to 0.7f, "lacivert" to 0.6f, "siyah" to 0.5f),
        "yildizli" to listOf("yildiz" to 1.0f, "gece" to 0.95f, "karanlik" to 0.8f, "lacivert" to 0.6f, "ay" to 0.65f),
        "ay" to listOf("gece" to 0.85f, "yildiz" to 0.65f, "karanlik" to 0.7f, "gokyuzu" to 0.55f),

        // Deniz & su
        "deniz" to listOf("mavi" to 0.8f, "sahil" to 0.85f, "plaj" to 0.8f, "su" to 0.8f, "turkuaz" to 0.7f, "okyanus" to 0.85f, "yaz" to 0.5f, "yelkenli" to 0.5f, "tekne" to 0.5f),
        "sahil" to listOf("deniz" to 0.9f, "plaj" to 0.95f, "kumsal" to 0.9f, "mavi" to 0.65f, "gunbatimi" to 0.5f, "yaz" to 0.55f),
        "plaj" to listOf("sahil" to 0.95f, "deniz" to 0.9f, "kumsal" to 0.9f, "yaz" to 0.6f),
        "tekne" to listOf("yelkenli" to 0.95f, "gemi" to 0.85f, "deniz" to 0.85f, "mavi" to 0.6f),
        "yelkenli" to listOf("tekne" to 0.95f, "deniz" to 0.85f, "mavi" to 0.6f),

        // Doğa, orman, dağ, çiçek
        "doga" to listOf("yesil" to 0.85f, "orman" to 0.85f, "agac" to 0.8f, "dag" to 0.7f, "manzara" to 0.75f, "cimen" to 0.65f, "park" to 0.65f),
        "orman" to listOf("yesil" to 0.85f, "agac" to 0.9f, "doga" to 0.9f, "dag" to 0.6f, "manzara" to 0.65f),
        "agac" to listOf("orman" to 0.85f, "yesil" to 0.8f, "doga" to 0.85f, "park" to 0.65f),
        "dag" to listOf("manzara" to 0.8f, "doga" to 0.75f, "kar" to 0.55f, "orman" to 0.55f, "zirve" to 0.85f),
        "cicek" to listOf("bahce" to 0.85f, "bahar" to 0.8f, "ilkbahar" to 0.8f, "pembe" to 0.65f, "mor" to 0.6f, "sari" to 0.6f, "canli" to 0.65f, "bitki" to 0.75f),
        "bahce" to listOf("cicek" to 0.85f, "yesil" to 0.7f, "doga" to 0.7f, "park" to 0.75f),
        "lavanta" to listOf("mor" to 0.95f, "cicek" to 0.85f, "bahce" to 0.8f, "tarla" to 0.75f),
        "aycicegi" to listOf("sari" to 0.95f, "cicek" to 0.85f, "tarla" to 0.85f, "gunes" to 0.65f, "yaz" to 0.65f),

        // Kış & kar
        "kar" to listOf("kis" to 0.95f, "karli" to 1.0f, "beyaz" to 0.85f, "soguk" to 0.75f, "dag" to 0.65f, "buz" to 0.75f),
        "karli" to listOf("kar" to 1.0f, "kis" to 0.95f, "beyaz" to 0.85f, "soguk" to 0.75f, "dag" to 0.65f),
        "kis" to listOf("kar" to 0.85f, "karli" to 0.85f, "soguk" to 0.75f, "beyaz" to 0.65f, "aralik" to 0.5f, "ocak" to 0.5f, "subat" to 0.5f),
        "bahar" to listOf("ilkbahar" to 0.95f, "cicek" to 0.8f, "pembe" to 0.6f, "yesil" to 0.65f),
        "ilkbahar" to listOf("bahar" to 0.95f, "cicek" to 0.8f, "pembe" to 0.6f, "yesil" to 0.65f),
        "yaz" to listOf("gunesli" to 0.7f, "deniz" to 0.65f, "sahil" to 0.65f, "sicak" to 0.6f, "haziran" to 0.5f, "temmuz" to 0.5f, "agustos" to 0.5f),
        "sonbahar" to listOf("turuncu" to 0.7f, "kahverengi" to 0.7f, "sari" to 0.65f, "yaprak" to 0.75f, "eylul" to 0.5f, "ekim" to 0.5f, "kasim" to 0.5f),

        // Zaman & ışık
        "gece" to listOf("karanlik" to 0.9f, "siyah" to 0.7f, "lacivert" to 0.6f, "aksam" to 0.65f, "yildiz" to 0.55f, "ates" to 0.45f),
        "karanlik" to listOf("gece" to 0.9f, "siyah" to 0.75f, "golge" to 0.65f),
        "aksam" to listOf("gunbatimi" to 0.7f, "gece" to 0.65f, "turuncu" to 0.5f),
        "gunduz" to listOf("gunesli" to 0.8f, "parlak" to 0.75f, "aydinlik" to 0.8f, "sabah" to 0.55f, "ogle" to 0.55f),
        "aydinlik" to listOf("parlak" to 0.9f, "gunduz" to 0.8f, "beyaz" to 0.55f),

        // Nesneler & günlük hayat
        "araba" to listOf("otomobil" to 0.95f, "arac" to 0.9f, "spor" to 0.6f, "yol" to 0.65f, "kirmizi" to 0.45f),
        "otomobil" to listOf("araba" to 0.95f, "arac" to 0.9f, "yol" to 0.6f),
        "kahve" to listOf("fincan" to 0.9f, "kafe" to 0.85f, "masa" to 0.75f, "sicak" to 0.75f, "kahverengi" to 0.75f, "icecek" to 0.7f),
        "fincan" to listOf("kahve" to 0.9f, "cay" to 0.8f, "masa" to 0.7f, "sicak" to 0.65f),
        "masa" to listOf("kahve" to 0.65f, "ic" to 0.6f, "kahverengi" to 0.55f),
        "kamp" to listOf("ates" to 0.9f, "cadir" to 0.85f, "gece" to 0.75f, "orman" to 0.65f, "turuncu" to 0.55f),
        "ates" to listOf("kamp" to 0.85f, "alev" to 0.95f, "turuncu" to 0.8f, "sicak" to 0.8f, "gece" to 0.65f),
        "sehir" to listOf("bina" to 0.85f, "sokak" to 0.8f, "siluet" to 0.8f, "mimari" to 0.8f, "gri" to 0.5f),
        "bina" to listOf("sehir" to 0.85f, "mimari" to 0.85f, "sokak" to 0.7f),

        // Renk eş anlamlıları
        "kizil" to listOf("kirmizi" to 0.9f, "turuncu" to 0.75f, "gunbatimi" to 0.7f),
        "bordo" to listOf("kirmizi" to 0.9f),
        "lacivert" to listOf("mavi" to 0.85f, "gece" to 0.6f),
        "turkuaz" to listOf("mavi" to 0.85f, "yesil" to 0.6f, "deniz" to 0.75f),
        "eflatun" to listOf("mor" to 0.95f, "lavanta" to 0.8f),
        "lila" to listOf("mor" to 0.9f, "pembe" to 0.6f),
        "siyah" to listOf("karanlik" to 0.75f, "gece" to 0.65f, "monokrom" to 0.6f),
        "beyaz" to listOf("kar" to 0.6f, "parlak" to 0.6f, "acik" to 0.55f),
        "gri" to listOf("monokrom" to 0.8f, "siyah" to 0.6f, "sehir" to 0.5f),
        "monokrom" to listOf("siyah" to 0.85f, "beyaz" to 0.85f, "gri" to 0.85f),
        "sicak" to listOf("turuncu" to 0.7f, "sari" to 0.65f, "kirmizi" to 0.65f, "kahverengi" to 0.55f),
        "soguk" to listOf("mavi" to 0.75f, "beyaz" to 0.65f, "kar" to 0.75f, "kis" to 0.75f)
    )

    fun toTurkishLower(text: String): String = text.lowercase(TURKISH_LOCALE)

    /**
     * Türkçe karakterleri ASCII karşılıklarına katlar (arama yazım hatalarına tolerans).
     */
    fun foldTurkish(text: String): String {
        val lower = toTurkishLower(text)
        val sb = StringBuilder(lower.length)
        for (ch in lower) {
            when (ch) {
                'ç' -> sb.append('c')
                'ğ' -> sb.append('g')
                'ı', 'î' -> sb.append('i')
                'ö' -> sb.append('o')
                'ş' -> sb.append('s')
                'ü', 'û' -> sb.append('u')
                'â' -> sb.append('a')
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Hafif Türkçe ek soyucu: kısa kökleri bozmadan temel çekim eklerini kırpar.
     */
    fun stemTurkish(foldedToken: String): String {
        if (foldedToken.length <= 4) return foldedToken
        // Bazı yerleşik birleşik kelimeleri koru
        if (foldedToken in CONCEPT_EXPANSIONS || foldedToken in KNOWN_COLORS || foldedToken in KNOWN_SEASONS) {
            return foldedToken
        }
        var current = foldedToken
        for (suffix in SUFFIXES) {
            if (current.endsWith(suffix) && current.length - suffix.length >= 3) {
                val candidate = current.removeSuffix(suffix)
                current = candidate
                break
            }
        }
        // Ünsüz yumuşaması geri kazanımı (ör. agaci -> agac, cicegi -> cicek)
        return when {
            current.endsWith("agac") -> "agac"
            current.endsWith("ciceg") -> "cicek"
            current.endsWith("reng") -> "renk"
            current.endsWith("sogug") -> "soguk"
            current.endsWith("sicag") -> "sicak"
            else -> current
        }
    }

    fun tokenizeFolded(text: String): List<String> {
        val folded = foldTurkish(text)
        return folded
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 2 }
    }

    fun parseQuery(rawQuery: String): ParsedTurkishQuery {
        val rawTokens = tokenizeFolded(rawQuery)
        val filtered = rawTokens.filterNot { it in STOP_WORDS }
        val effectiveTokens = filtered.ifEmpty { rawTokens }

        // İki kelimelik birleşik kalıpları da yakala ("gun batimi" -> "gunbatimi", "siyah beyaz" -> "monokrom")
        val compoundTokens = mutableListOf<String>()
        for (i in 0 until effectiveTokens.size - 1) {
            val joined = effectiveTokens[i] + effectiveTokens[i + 1]
            if (joined in CONCEPT_EXPANSIONS) {
                compoundTokens.add(joined)
            }
            if (effectiveTokens[i] == "siyah" && effectiveTokens[i + 1] == "beyaz") {
                compoundTokens.add("monokrom")
            }
        }

        val stems = (effectiveTokens.map { stemTurkish(it) } + compoundTokens).distinct()
        val expanded = LinkedHashMap<String, Float>()

        fun addTerm(term: String, weight: Float) {
            val prev = expanded[term] ?: 0f
            if (weight > prev) expanded[term] = weight
        }

        for (token in effectiveTokens) {
            addTerm(token, 1.0f)
            val stem = stemTurkish(token)
            addTerm(stem, 0.95f)
            CONCEPT_EXPANSIONS[token]?.forEach { (syn, w) -> addTerm(syn, w * 0.72f) }
            CONCEPT_EXPANSIONS[stem]?.forEach { (syn, w) -> addTerm(syn, w * 0.72f) }
        }
        for (compound in compoundTokens) {
            addTerm(compound, 1.15f)
            CONCEPT_EXPANSIONS[compound]?.forEach { (syn, w) -> addTerm(syn, w * 0.8f) }
        }

        val colorHints = expanded.keys.filter { it in KNOWN_COLORS }.toSet()
        val seasonHints = expanded.keys.filter { it in KNOWN_SEASONS }.toSet()
        val timeHints = expanded.keys.filter { it in KNOWN_TIMES }.toSet()

        return ParsedTurkishQuery(
            rawQuery = rawQuery.trim(),
            normalizedTokens = effectiveTokens,
            stemmedTokens = stems,
            expandedTerms = expanded,
            colorHints = colorHints,
            seasonHints = seasonHints,
            timeHints = timeHints
        )
    }

    /**
     * İndekslenecek fotoğraf alanlarından normalize edilmiş aranabilir metin üretir.
     */
    fun buildSearchableDocument(vararg parts: String): String {
        val tokens = LinkedHashSet<String>()
        for (part in parts) {
            for (token in tokenizeFolded(part)) {
                tokens.add(token)
                val stem = stemTurkish(token)
                if (stem != token) tokens.add(stem)
            }
        }
        return tokens.joinToString(" ")
    }
}
