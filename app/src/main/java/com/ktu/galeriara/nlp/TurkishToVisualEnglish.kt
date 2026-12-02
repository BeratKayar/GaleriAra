package com.ktu.galeriara.nlp

data class VisualPromptPlan(
    val positivePrompts: List<String>,
    val isDocumentOrTextQuery: Boolean,
    val explicitSeasonHints: Set<String>,
    val explicitTimeHints: Set<String>
)

/**
 * Türkçe doğal dil istemlerini SigLIP 2'nin en yüksek görsel ayrım gücüne sahip
 * İngilizce görsel kavram şablonlarına çevirir (tamamen çevrimdışı, sıfır harici bağımlılık).
 *
 * Böylece SigLIP 2'deki "Türkçe istem -> Türkçe yazılı ekran görüntüsü / logo eşleşmesi"
 * (dil/OCR sapması) ortadan kaldırılırken, sözlükte olmayan özel isimler/kavramlar da
 * SigLIP 2'nin çok dilli metin kodlayıcısıyla korunur.
 */
object TurkishToVisualEnglish {

    private val DOCUMENT_OR_TEXT_WORDS = setOf(
        "ekran", "goruntu", "goruntusu", "screenshot", "belge", "dokuman", "not", "ders",
        "yazi", "metin", "mesaj", "sohbet", "chat", "whatsapp", "kod", "kitap", "sayfa",
        "kimlik", "kart", "pasaport", "ehliyet", "fatura", "fis", "makbuz", "bilet",
        "menu", "liste", "tablo", "grafik", "slayt", "sunum", "logo", "afis", "poster",
        "gazete", "dergi", "soru", "sinav", "test", "pdf", "form", "sozlesme", "barkod", "qr"
    )

    private val EXPLICIT_SEASONS = setOf("ilkbahar", "bahar", "yaz", "sonbahar", "kis")
    private val EXPLICIT_TIMES = setOf("sabah", "ogle", "aksam", "gece")

    /**
     * Çok kelimeli sık Türkçe görsel ifadeler (önce bunlar eşleştirilir).
     */
    private val PHRASE_MAP: List<Pair<String, String>> = listOf(
        "sahilde gun batimi" to "sunset over the beach and ocean shoreline",
        "denizde gun batimi" to "sunset over the sea and water horizon",
        "gun batimi" to "colorful sunset sky over horizon",
        "gun dogumu" to "sunrise sky in the early morning",
        "ekran goruntusu" to "smartphone screen capture user interface screenshot",
        "spor araba" to "luxury sports car supercar",
        "yildizli gokyuzu" to "starry night sky with stars",
        "siyah beyaz" to "black and white monochrome photography",
        "karli dag" to "snow covered mountain peaks in winter",
        "karli kis" to "snowy winter landscape covered in snow",
        "sicak kahve" to "hot cup of coffee on a table",
        "turk kahvesi" to "cup of turkish coffee",
        "gece sehir" to "city skyline and illuminated streets at night",
        "kamp atesi" to "burning campfire flames at night",
        "ders notu" to "handwritten study notes on paper notebook",
        "belge veya not" to "printed document paper page or handwritten notes",
        "dogum gunu" to "birthday cake celebration party",
        "mezuniyet" to "university graduation ceremony cap and gown",
        "kimlik karti" to "national identity card document",
        "kedi yavrusu" to "cute little kitten cat",
        "kopek yavrusu" to "cute little puppy dog",
        "gunes gozlugu" to "person wearing sunglasses",
        "futbol maci" to "football soccer match stadium",
        "basketbol maci" to "basketball game court",
        "bisiklet surme" to "person riding a bicycle",
        "yemek masasi" to "dining table with delicious food plates",
        "deniz kenari" to "seaside beach coast and blue sea water",
        "mavi deniz" to "deep blue sea ocean water"
    )

    /**
     * Tek kelimelik (kök/ASCII-folded) kapsamlı Türkçe -> Görsel İngilizce sözlüğü.
     */
    private val WORD_MAP: Map<String, String> = mapOf(
        // Hayvanlar
        "kedi" to "cat feline",
        "kopek" to "dog canine",
        "kus" to "bird",
        "marti" to "seagull bird",
        "guvercin" to "pigeon bird",
        "at" to "horse",
        "inek" to "cow",
        "koyun" to "sheep",
        "balik" to "fish",
        "kelebek" to "butterfly",
        "hayvan" to "animal pet",
        "tavsan" to "rabbit bunny",
        "kaplumbaga" to "turtle",
        "ordek" to "duck",
        "aslan" to "lion",
        "ayi" to "bear",

        // Doğa, deniz, manzara, hava
        "sahil" to "sandy beach seaside coast ocean shore",
        "plaj" to "sandy beach ocean seaside coast",
        "kumsal" to "sandy beach shoreline sea",
        "deniz" to "blue sea ocean water waves",
        "okyanus" to "ocean sea water",
        "gol" to "lake water landscape",
        "nehir" to "river stream water",
        "dere" to "creek stream river",
        "selale" to "waterfall",
        "su" to "water",
        "doga" to "green nature forest trees mountains outdoor landscape",
        "orman" to "green forest woods trees",
        "agac" to "trees foliage",
        "yaprak" to "leaves foliage",
        "cimen" to "green grass meadow",
        "cayir" to "green meadow field",
        "dag" to "mountain peaks landscape",
        "tepe" to "hill mountain view",
        "vadi" to "valley mountains landscape",
        "manzara" to "scenic outdoor landscape panorama",
        "park" to "green public park trees",
        "bahce" to "garden plants flowers",
        "cicek" to "colorful blooming flowers blossom",
        "gul" to "rose flower",
        "papatya" to "daisy flower",
        "lale" to "tulip flower",
        "lavanta" to "purple lavender flower field",
        "aycicegi" to "yellow sunflower field",
        "bitki" to "green plant",
        "gunbatimi" to "sunset glowing orange sky horizon",
        "gundogumu" to "sunrise morning sky",
        "gunes" to "bright sun sunshine",
        "gunesli" to "sunny bright daylight",
        "gokyuzu" to "blue sky with clouds",
        "bulut" to "clouds in the sky",
        "bulutlu" to "cloudy overcast sky",
        "yagmur" to "rain rainy wet street",
        "yagmurlu" to "rainy weather wet",
        "kar" to "white snow snowy winter outdoor scene",
        "karli" to "snow covered winter landscape",
        "buz" to "ice frozen snow",
        "sis" to "foggy misty landscape",
        "sisli" to "foggy misty weather",
        "yildiz" to "starry night sky",
        "yildizli" to "starry night sky",
        "ay" to "moon in the night sky",
        "dolunay" to "full moon at night",
        "gokkusagi" to "rainbow in the sky",

        // Mevsim & zaman
        "kis" to "winter snow cold season",
        "yaz" to "summer sunny outdoor",
        "ilkbahar" to "spring blooming flowers green",
        "bahar" to "spring flowers fresh green",
        "sonbahar" to "autumn fall orange leaves",
        "gece" to "night dark illuminated lights",
        "aksam" to "evening dusk twilight",
        "sabah" to "morning light",
        "gunduz" to "daytime daylight",
        "karanlik" to "dark low light night",

        // Araçlar & ulaşım
        "araba" to "car automobile vehicle",
        "otomobil" to "car automobile vehicle",
        "arac" to "motor vehicle car",
        "spor" to "sports",
        "motosiklet" to "motorcycle motorbike",
        "motor" to "motorcycle",
        "bisiklet" to "bicycle bike",
        "otobus" to "bus",
        "tren" to "train railway",
        "metro" to "subway metro train",
        "tramvay" to "tram streetcar",
        "ucak" to "airplane aircraft",
        "gemi" to "ship boat on sea",
        "tekne" to "boat yacht on water",
        "yelkenli" to "sailboat on the sea",
        "vapur" to "ferry boat on sea",
        "kamyon" to "truck",
        "taksi" to "taxi cab",
        "yol" to "road street highway",
        "kopru" to "bridge",

        // Mimari & şehir & mekan
        "sehir" to "city urban buildings skyline",
        "sokak" to "city street buildings",
        "cadde" to "city avenue street",
        "bina" to "building architecture",
        "ev" to "house home building",
        "oda" to "indoor room interior",
        "katedral" to "gothic cathedral historic church architecture",
        "kilise" to "historic church architecture",
        "cami" to "mosque dome minarets architecture",
        "kule" to "tall tower landmark",
        "eyfel" to "eiffel tower paris",
        "kale" to "historic castle fortress",
        "saray" to "palace historic architecture",
        "muze" to "museum exhibition hall",
        "kutuphane" to "library bookshelves",
        "okul" to "school classroom campus",
        "universite" to "university campus",
        "hastane" to "hospital",
        "havaalani" to "airport terminal",
        "restoran" to "restaurant dining",
        "kafe" to "cafe coffee shop",
        "magaza" to "shop store",
        "pazar" to "outdoor market stalls",
        "stadyum" to "stadium arena",
        "havuz" to "swimming pool",
        "kamp" to "camping tent outdoors",
        "cadir" to "camping tent",
        "ates" to "fire flames campfire",

        // İnsanlar & etkinlikler
        "insan" to "person people portrait",
        "kisi" to "person portrait",
        "erkek" to "man male portrait",
        "kadin" to "woman female portrait",
        "cocuk" to "child kid",
        "bebek" to "baby infant",
        "aile" to "family group photo",
        "arkadas" to "friends group photo together",
        "selfie" to "selfie portrait face",
        "ozcekim" to "selfie portrait face",
        "portre" to "portrait photo of a person",
        "kalabalik" to "crowd of people",
        "dugun" to "wedding bride groom celebration",
        "konser" to "music concert stage crowd",
        "tatil" to "vacation travel sightseeing",
        "gezi" to "travel sightseeing trip",
        "piknik" to "outdoor picnic grass",
        "yuzme" to "swimming in water",
        "kayak" to "skiing snow",
        "futbol" to "football soccer",
        "basketbol" to "basketball",
        "sporcu" to "athlete",

        // Yiyecek & içecek
        "yemek" to "food meal dish plate",
        "kahvalti" to "breakfast table food",
        "kahve" to "cup of coffee latte",
        "cay" to "glass cup of tea",
        "fincan" to "coffee cup mug",
        "bardak" to "glass drink",
        "suyu" to "juice drink",
        "pizza" to "pizza slice",
        "burger" to "hamburger burger",
        "hamburger" to "hamburger burger",
        "makarna" to "pasta dish",
        "kebap" to "kebab grilled meat food",
        "doner" to "doner kebab food",
        "salata" to "fresh salad bowl",
        "corba" to "soup bowl",
        "tatli" to "dessert sweet cake pastry",
        "pasta" to "cake slice dessert",
        "dondurma" to "ice cream",
        "baklava" to "baklava pastry dessert",
        "meyve" to "fresh fruit",
        "elma" to "apple fruit",
        "ekmek" to "bread bakery",
        "icecek" to "beverage drink",

        // Nesneler & teknoloji & giyim
        "bilgisayar" to "laptop desktop computer monitor",
        "laptop" to "laptop computer on desk",
        "telefon" to "smartphone mobile phone",
        "klavye" to "computer keyboard",
        "ekran" to "computer screen display",
        "masa" to "table desk",
        "sandalye" to "chair",
        "koltuk" to "sofa couch armchair",
        "yatak" to "bed bedroom",
        "pencere" to "window view",
        "kapi" to "door",
        "saat" to "wristwatch clock",
        "gozluk" to "eyeglasses sunglasses",
        "sapka" to "hat cap",
        "canta" to "bag backpack",
        "ayakkabi" to "shoes sneakers",
        "elbise" to "dress clothing",
        "ceket" to "jacket coat",
        "kitap" to "book pages",
        "defter" to "notebook paper",
        "kalem" to "pen pencil",
        "gitar" to "guitar musical instrument",
        "piyano" to "piano",
        "kamera" to "camera photography",
        "hediye" to "gift box",
        "bayrak" to "flag",
        "turk" to "turkish",
        "para" to "money banknotes cash",

        // Belgeler & ekran görüntüsü
        "belge" to "printed document paper",
        "not" to "notes paper text",
        "yazi" to "text writing",
        "sohbet" to "chat messages conversation screenshot",
        "mesaj" to "text message chat screenshot",
        "kimlik" to "id card identity document",
        "fatura" to "receipt invoice bill",
        "fis" to "receipt paper",
        "logo" to "graphic logo emblem",
        "harita" to "map navigation",

        // Renkler & sıfatlar
        "kirmizi" to "red",
        "mavi" to "blue",
        "yesil" to "green",
        "sari" to "yellow",
        "turuncu" to "orange",
        "mor" to "purple",
        "pembe" to "pink",
        "siyah" to "black",
        "beyaz" to "white",
        "gri" to "gray",
        "kahverengi" to "brown",
        "lacivert" to "dark navy blue",
        "turkuaz" to "turquoise cyan",
        "altin" to "golden gold",
        "buyuk" to "large big",
        "kucuk" to "small little",
        "eski" to "old historic vintage",
        "yeni" to "modern new",
        "guzel" to "beautiful",
        "sevimli" to "cute",
        "sicak" to "warm hot",
        "soguk" to "cold",
        "parlak" to "bright",
        "canli" to "vibrant colorful",
        "mutlu" to "happy smiling",
        "gulums" to "smiling happy"
    )

    fun buildPromptPlan(rawTurkishQuery: String): VisualPromptPlan {
        val trimmed = rawTurkishQuery.trim()
        val parsed = TurkishTextProcessor.parseQuery(trimmed)
        val tokens = parsed.normalizedTokens

        val isDocOrText = tokens.any { tok ->
            tok in DOCUMENT_OR_TEXT_WORDS || TurkishTextProcessor.stemTurkish(tok) in DOCUMENT_OR_TEXT_WORDS
        }

        // Yalnızca kullanıcının DOĞRUDAN yazdığı mevsim/zaman ifadeleri (eş anlamlıdan gelenler değil!)
        val explicitSeasons = tokens.mapNotNull { tok ->
            val s = TurkishTextProcessor.stemTurkish(tok)
            when {
                tok in EXPLICIT_SEASONS -> if (tok == "bahar") "ilkbahar" else tok
                s in EXPLICIT_SEASONS -> if (s == "bahar") "ilkbahar" else s
                else -> null
            }
        }.toSet()

        val explicitTimes = tokens.mapNotNull { tok ->
            val s = TurkishTextProcessor.stemTurkish(tok)
            when {
                tok in EXPLICIT_TIMES -> tok
                s in EXPLICIT_TIMES -> s
                else -> null
            }
        }.toSet()

        // 1. Çok kelimeli kalıpları çevir
        val foldedFull = tokens.joinToString(" ")
        var remaining = foldedFull
        val translatedParts = ArrayList<String>()

        for ((trPhrase, enPhrase) in PHRASE_MAP) {
            if (remaining.contains(trPhrase)) {
                translatedParts.add(enPhrase)
                remaining = remaining.replace(trPhrase, " ").trim()
            }
        }

        // 2. Kalan kelimeleri kökleriyle birlikte çevir
        val remTokens = remaining.split(Regex("\\s+")).filter { it.length >= 2 }
        var untranslatedCount = 0
        for (tok in remTokens) {
            val stem = TurkishTextProcessor.stemTurkish(tok)
            val mapped = WORD_MAP[tok] ?: WORD_MAP[stem]
            if (mapped != null) {
                translatedParts.add(mapped)
            } else {
                // Özel isim veya sözlükte olmayan kelime (örn. eyfel, trabzon, ferrari)
                translatedParts.add(tok)
                untranslatedCount++
            }
        }

        val prompts = LinkedHashSet<String>()
        val enJoined = translatedParts.joinToString(" ").replace(Regex("\\s+"), " ").trim()
        val hadDictionaryHit = translatedParts.isNotEmpty() && untranslatedCount < remTokens.size.coerceAtLeast(1) ||
            translatedParts.size > remTokens.size

        if (enJoined.isNotEmpty() && hadDictionaryHit) {
            if (isDocOrText) {
                prompts.add("a photo of $enJoined")
                prompts.add(enJoined)
            } else {
                // SigLIP 2'nin en yüksek görsel ayrım verdiği doğal fotoğraf şablonları
                prompts.add("a real photograph of $enJoined")
                prompts.add("a photo of $enJoined")
            }
        } else {
            // Sözlükte olmayan nadir Türkçe kavram / özel isimler için doğrudan çok dilli SigLIP 2
            prompts.add("a photo of ${trimmed.lowercase()}")
            prompts.add(trimmed.lowercase())
        }

        return VisualPromptPlan(
            positivePrompts = prompts.toList(),
            isDocumentOrTextQuery = isDocOrText,
            explicitSeasonHints = explicitSeasons,
            explicitTimeHints = explicitTimes
        )
    }
}
