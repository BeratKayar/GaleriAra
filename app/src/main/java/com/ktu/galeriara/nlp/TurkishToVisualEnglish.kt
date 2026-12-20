package com.ktu.galeriara.nlp

data class VisualPromptPlan(
    val positivePrompts: List<String>,
    val isDocumentOrTextQuery: Boolean,
    val explicitSeasonHints: Set<String>,
    val explicitTimeHints: Set<String>,
    val wasTranslated: Boolean = true
)

/**
 * Türkçe doğal dil istemlerini SigLIP 2'nin en yüksek görsel ayrım gücüne sahip
 * kısa ve keskin İngilizce görsel şablonlara çevirir (tamamen çevrimdışı).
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
     * Çok kelimeli Türkçe görsel kalıplar -> kısa, keskin 1-2 alternatif İngilizce şablon.
     */
    private val PHRASE_MAP: List<Pair<String, List<String>>> = listOf(
        "sahilde gun batimi" to listOf("sunset over the beach and sea", "sunset on the ocean coast"),
        "denizde gun batimi" to listOf("sunset over the sea", "orange sunset on water"),
        "gun batimi" to listOf("a photo of a sunset", "colorful sunset sky"),
        "gun dogumu" to listOf("a photo of a sunrise", "sunrise morning sky"),
        "ekran goruntusu" to listOf("a smartphone screenshot", "mobile app screen capture"),
        "spor araba" to listOf("a photo of a sports car", "luxury supercar"),
        "havai fisek gosterisi" to listOf("fireworks exploding in the night sky", "colorful fireworks show at night"),
        "havai fisek" to listOf("fireworks in the night sky", "colorful exploding fireworks"),
        "anit kabir" to listOf("Anitkabir Ataturk mausoleum in Ankara", "monumental stone columned mausoleum hall"),
        "galata kulesi" to listOf("Galata Tower in Istanbul", "historic stone tower"),
        "kiz kulesi" to listOf("Maiden's Tower on the sea in Istanbul", "small island tower on water"),
        "eyfel kulesi" to listOf("Eiffel Tower in Paris", "iron lattice tower"),
        "deniz feneri" to listOf("a lighthouse by the sea", "coastal lighthouse"),
        "yildizli gokyuzu" to listOf("starry night sky", "stars in the dark sky"),
        "siyah beyaz" to listOf("black and white photograph", "monochrome photo"),
        "karli dag" to listOf("snow covered mountain", "winter snowy mountain peaks"),
        "karli kis" to listOf("snowy winter scene", "snow covered trees and ground"),
        "sicak kahve" to listOf("a cup of hot coffee", "coffee cup on a table"),
        "turk kahvesi" to listOf("a cup of turkish coffee", "coffee cup"),
        "gece sehir" to listOf("city lights at night", "illuminated city street at night"),
        "kamp atesi" to listOf("a campfire at night", "burning fire flames outdoors"),
        "ders notu" to listOf("handwritten study notes on paper", "notebook page with notes"),
        "belge veya not" to listOf("printed document or handwritten notes", "paper document page"),
        "dogum gunu" to listOf("birthday cake with candles", "birthday party celebration"),
        "kimlik karti" to listOf("identity card document", "ID card"),
        "kedi yavrusu" to listOf("a cute kitten", "baby cat"),
        "kopek yavrusu" to listOf("a cute puppy", "baby dog"),
        "gunes gozlugu" to listOf("person wearing sunglasses", "sunglasses"),
        "futbol maci" to listOf("football soccer match", "soccer stadium"),
        "hali saha" to listOf("astroturf outdoor mini soccer field with players", "artificial turf football pitch"),
        "basketbol maci" to listOf("basketball game", "basketball court"),
        "dugun pastasi" to listOf("wedding cake", "tiered celebration cake"),
        "turk bayragi" to listOf("red Turkish flag with white crescent and star", "Turkish national flag"),
        "kardan adam" to listOf("a snowman in the snow"),
        "cay bardagi" to listOf("Turkish glass of tea", "tulip glass of black tea"),
        "yuzme havuzu" to listOf("a swimming pool with blue water"),
        "yemek masasi" to listOf("dining table with food", "table full of food dishes"),
        "deniz kenari" to listOf("seaside beach and sea", "ocean coastline"),
        "mavi deniz" to listOf("blue sea water", "deep blue ocean"),
        "bilgisayar oyunu" to listOf("video game screen", "pc gaming monitor"),
        "trafik isigi" to listOf("traffic light on a street"),
        "alkollu icecek" to listOf("beer bottle or alcoholic drink", "alcohol glass bottle bar")
    )

    /**
     * Tek kelimelik (kök/ASCII-folded) kısa ve keskin Türkçe -> İngilizce görsel sözlük.
     * NOT: Her girdiyi 1-3 kelimeyle sınırlı tutarak SigLIP 2 vektör seyrelmesini önler.
     */
    private val WORD_MAP: Map<String, List<String>> = mapOf(
        // Hayvanlar
        "kedi" to listOf("a cat", "a pet cat"),
        "kopek" to listOf("a dog", "a pet dog"),
        "kus" to listOf("a bird"),
        "marti" to listOf("a seagull"),
        "guvercin" to listOf("a pigeon"),
        "at" to listOf("a horse"),
        "inek" to listOf("a cow"),
        "koyun" to listOf("sheep"),
        "kuzu" to listOf("a lamb"),
        "keci" to listOf("a goat"),
        "balik" to listOf("a fish"),
        "kelebek" to listOf("a butterfly"),
        "hayvan" to listOf("an animal"),
        "tavsan" to listOf("a rabbit"),
        "kaplumbaga" to listOf("a turtle"),
        "ordek" to listOf("a duck"),
        "tavuk" to listOf("a chicken"),
        "horoz" to listOf("a rooster"),
        "papagan" to listOf("a parrot"),
        "aslan" to listOf("a lion"),
        "ayi" to listOf("a bear"),
        "kurt" to listOf("a wolf"),
        "tilki" to listOf("a fox"),
        "geyik" to listOf("a deer"),
        "sincap" to listOf("a squirrel"),
        "maymun" to listOf("a monkey"),
        "fil" to listOf("an elephant"),
        "bocek" to listOf("an insect"),
        "yilan" to listOf("a snake"),
        "penguen" to listOf("a penguin bird"),
        "yunus" to listOf("a dolphin"),
        "balina" to listOf("a whale"),
        "zurafa" to listOf("a giraffe"),
        "zebra" to listOf("a zebra"),
        "kanguru" to listOf("a kangaroo"),
        "baykus" to listOf("an owl"),
        "kartal" to listOf("an eagle"),

        // Doğa, deniz, manzara, hava
        "sahil" to listOf("a beach and sea", "sandy ocean coastline"),
        "plaj" to listOf("a sandy beach", "beach by the sea"),
        "kumsal" to listOf("a sandy beach"),
        "deniz" to listOf("the blue sea", "ocean water"),
        "okyanus" to listOf("the ocean"),
        "gol" to listOf("a lake"),
        "nehir" to listOf("a river"),
        "dere" to listOf("a stream creek"),
        "selale" to listOf("a waterfall"),
        "su" to listOf("water"),
        "dalga" to listOf("ocean waves"),
        "doga" to listOf("green nature landscape", "mountains and forest trees"),
        "orman" to listOf("a green forest", "woods and trees"),
        "agac" to listOf("trees"),
        "yaprak" to listOf("tree leaves"),
        "cimen" to listOf("green grass"),
        "cayir" to listOf("green meadow"),
        "yayla" to listOf("green highland mountains"),
        "dag" to listOf("mountains", "mountain landscape"),
        "tepe" to listOf("green hills"),
        "vadi" to listOf("a mountain valley"),
        "kanyon" to listOf("a canyon"),
        "magara" to listOf("a cave"),
        "ada" to listOf("an island in the sea"),
        "manzara" to listOf("scenic landscape view"),
        "park" to listOf("a green park"),
        "bahce" to listOf("a garden"),
        "tarla" to listOf("agricultural field"),
        "cicek" to listOf("flowers", "a blooming flower"),
        "gul" to listOf("a rose flower"),
        "papatya" to listOf("daisy flowers"),
        "lale" to listOf("tulip flowers"),
        "orkide" to listOf("an orchid flower"),
        "lavanta" to listOf("purple lavender flowers"),
        "aycicegi" to listOf("yellow sunflowers"),
        "bitki" to listOf("green plant"),
        "palmiye" to listOf("palm trees"),
        "gunbatimi" to listOf("a sunset", "sunset sky"),
        "gundogumu" to listOf("a sunrise"),
        "gunes" to listOf("bright sun"),
        "gunesli" to listOf("sunny daylight"),
        "gokyuzu" to listOf("blue sky with clouds"),
        "bulut" to listOf("clouds in the sky"),
        "bulutlu" to listOf("cloudy sky"),
        "yagmur" to listOf("rainy wet weather"),
        "yagmurlu" to listOf("rainy day"),
        "firtina" to listOf("storm clouds lightning"),
        "simsek" to listOf("lightning bolt in sky"),
        "kar" to listOf("white snow", "snowy winter"),
        "karli" to listOf("snow covered winter"),
        "buz" to listOf("ice and snow"),
        "sis" to listOf("foggy misty landscape"),
        "sisli" to listOf("foggy weather"),
        "yildiz" to listOf("starry night sky"),
        "yildizli" to listOf("starry night sky"),
        "ay" to listOf("moon in the night sky"),
        "dolunay" to listOf("full moon"),
        "gokkusagi" to listOf("a rainbow"),

        // Mevsim & zaman
        "kis" to listOf("winter snow"),
        "yaz" to listOf("sunny summer"),
        "ilkbahar" to listOf("spring flowers"),
        "bahar" to listOf("spring nature"),
        "sonbahar" to listOf("autumn orange leaves"),
        "gece" to listOf("night scene with lights"),
        "aksam" to listOf("evening dusk"),
        "sabah" to listOf("morning light"),
        "gunduz" to listOf("bright daytime"),
        "karanlik" to listOf("dark night"),

        // Araçlar & ulaşım
        "araba" to listOf("a car", "an automobile"),
        "otomobil" to listOf("a car"),
        "arac" to listOf("a car vehicle"),
        "spor" to listOf("sports"),
        "motosiklet" to listOf("a motorcycle"),
        "motor" to listOf("a motorcycle"),
        "bisiklet" to listOf("a bicycle"),
        "otobus" to listOf("a bus"),
        "tren" to listOf("a train"),
        "metro" to listOf("a subway train"),
        "tramvay" to listOf("a street tram"),
        "ucak" to listOf("an airplane"),
        "helikopter" to listOf("a helicopter"),
        "gemi" to listOf("a ship on the sea"),
        "tekne" to listOf("a boat on water"),
        "yelkenli" to listOf("a sailboat"),
        "vapur" to listOf("a ferry boat"),
        "yat" to listOf("a yacht boat"),
        "kamyon" to listOf("a truck"),
        "taksi" to listOf("a taxi"),
        "yol" to listOf("a road highway"),
        "kopru" to listOf("a bridge"),
        "liman" to listOf("a harbor port"),
        "iskele" to listOf("a wooden pier dock"),

        // Mimari, şehir & Türk simge yapıları
        "anitkabir" to listOf("Anitkabir Ataturk mausoleum in Ankara", "grand stone columned monument hall"),
        "anit" to listOf("a stone monument memorial"),
        "heykel" to listOf("a statue sculpture"),
        "ayasofya" to listOf("Hagia Sophia mosque dome in Istanbul"),
        "galata" to listOf("Galata Tower in Istanbul"),
        "bogaz" to listOf("Bosphorus strait bridge and sea in Istanbul"),
        "kapadokya" to listOf("Cappadocia hot air balloons and fairy chimneys"),
        "pamukkale" to listOf("Pamukkale white travertine pools"),
        "sumela" to listOf("Sumela monastery on mountain cliff"),
        "uzungol" to listOf("Uzungol lake surrounded by green mountains"),
        "efes" to listOf("Ephesus ancient ruins"),
        "ataturk" to listOf("Mustafa Kemal Ataturk portrait or statue"),
        "sehir" to listOf("city buildings skyline"),
        "sokak" to listOf("a city street"),
        "cadde" to listOf("a city avenue"),
        "bina" to listOf("a building"),
        "ev" to listOf("a house"),
        "koy" to listOf("a rural village"),
        "oda" to listOf("an indoor room"),
        "katedral" to listOf("a gothic cathedral"),
        "kilise" to listOf("a historic church"),
        "cami" to listOf("a mosque with dome and minarets"),
        "kule" to listOf("a tall tower"),
        "eyfel" to listOf("the Eiffel Tower"),
        "kale" to listOf("a historic castle"),
        "saray" to listOf("a grand palace"),
        "muze" to listOf("a museum"),
        "kutuphane" to listOf("a library with bookshelves"),
        "okul" to listOf("a school building"),
        "universite" to listOf("a university campus"),
        "hastane" to listOf("a hospital"),
        "havaalani" to listOf("an airport"),
        "restoran" to listOf("a restaurant"),
        "kafe" to listOf("a coffee shop cafe"),
        "bar" to listOf("a bar pub with drinks"),
        "magaza" to listOf("a retail store"),
        "pazar" to listOf("an outdoor market"),
        "stadyum" to listOf("a sports stadium"),
        "havuz" to listOf("a swimming pool"),
        "kamp" to listOf("camping tent outdoors"),
        "cadir" to listOf("a camping tent"),
        "ates" to listOf("fire flames"),
        "fisek" to listOf("fireworks in the night sky"),
        "havai" to listOf("fireworks in the night sky"),
        "gosteri" to listOf("live show performance"),
        "kutlama" to listOf("party celebration"),
        "yilbasi" to listOf("New Year celebration lights"),

        // İnsanlar & etkinlikler
        "insan" to listOf("a person"),
        "kisi" to listOf("a person"),
        "erkek" to listOf("a man"),
        "kadin" to listOf("a woman"),
        "cocuk" to listOf("a child"),
        "bebek" to listOf("a baby"),
        "aile" to listOf("a family group photo"),
        "arkadas" to listOf("friends together"),
        "selfie" to listOf("a selfie portrait"),
        "ozcekim" to listOf("a selfie"),
        "portre" to listOf("a person portrait"),
        "kalabalik" to listOf("a crowd of people"),
        "dugun" to listOf("a wedding celebration"),
        "mezuniyet" to listOf("graduation cap and gown"),
        "konser" to listOf("a live music concert"),
        "tatil" to listOf("vacation travel"),
        "gezi" to listOf("travel sightseeing"),
        "piknik" to listOf("an outdoor picnic"),
        "yuzme" to listOf("swimming in water"),
        "kayak" to listOf("skiing on snow"),
        "futbol" to listOf("football soccer"),
        "basketbol" to listOf("basketball"),
        "voleybol" to listOf("volleyball game"),
        "tenis" to listOf("tennis court match"),
        "satranc" to listOf("a chessboard with chess pieces", "playing chess game"),
        "tavla" to listOf("a backgammon board game"),
        "astronot" to listOf("an astronaut in spacesuit"),
        "mangal" to listOf("barbecue grill with meat and fire"),

        // Yiyecek & İçecek & Alkol
        "alkol" to listOf("beer bottle or alcoholic beverage", "glass of alcohol wine or beer"),
        "icki" to listOf("alcoholic drink bottle or glass", "beer wine cocktail"),
        "bira" to listOf("a bottle or glass of beer", "beer can"),
        "sarap" to listOf("a glass or bottle of wine"),
        "raki" to listOf("glass of raki drink on table"),
        "viski" to listOf("glass or bottle of whiskey"),
        "votka" to listOf("a bottle of vodka"),
        "kokteyl" to listOf("a cocktail glass drink"),
        "sise" to listOf("a glass bottle"),
        "yemek" to listOf("a plate of food"),
        "kahvalti" to listOf("breakfast food on table"),
        "kahve" to listOf("a cup of coffee"),
        "cay" to listOf("a glass of tea"),
        "fincan" to listOf("a coffee cup"),
        "bardak" to listOf("a drinking glass"),
        "pizza" to listOf("a pizza"),
        "burger" to listOf("a hamburger"),
        "hamburger" to listOf("a hamburger"),
        "makarna" to listOf("a plate of pasta"),
        "kebap" to listOf("grilled kebab food"),
        "doner" to listOf("doner kebab"),
        "kofte" to listOf("grilled meatballs food"),
        "pide" to listOf("turkish flatbread pide"),
        "lahmacun" to listOf("lahmacun flatbread"),
        "salata" to listOf("a bowl of salad"),
        "corba" to listOf("a bowl of soup"),
        "tatli" to listOf("sweet dessert pastry"),
        "pasta" to listOf("a cake"),
        "dondurma" to listOf("ice cream"),
        "cikolata" to listOf("chocolate bar"),
        "baklava" to listOf("baklava pastry"),
        "meyve" to listOf("fresh fruit"),
        "elma" to listOf("an apple"),
        "karpuz" to listOf("a red watermelon fruit", "sliced watermelon"),
        "kavun" to listOf("a melon fruit"),
        "cilek" to listOf("red strawberries"),
        "muz" to listOf("yellow bananas"),
        "portakal" to listOf("orange citrus fruit"),
        "uzum" to listOf("grapes fruit"),
        "kiraz" to listOf("red cherries"),
        "ekmek" to listOf("bread"),
        "simit" to listOf("sesame bagel simit"),
        "icecek" to listOf("a beverage drink"),

        // Nesneler, teknoloji, giyim, belge
        "bilgisayar" to listOf("a computer laptop"),
        "laptop" to listOf("a laptop computer"),
        "telefon" to listOf("a smartphone"),
        "klavye" to listOf("a computer keyboard"),
        "kulaklik" to listOf("headphones"),
        "televizyon" to listOf("a television screen"),
        "ekran" to listOf("a display screen"),
        "oyun" to listOf("a video game"),
        "masa" to listOf("a table"),
        "sandalye" to listOf("a chair"),
        "koltuk" to listOf("a sofa couch"),
        "yatak" to listOf("a bed"),
        "pencere" to listOf("a window"),
        "kapi" to listOf("a door"),
        "balkon" to listOf("a balcony"),
        "merdiven" to listOf("stairs"),
        "lamba" to listOf("a lamp light"),
        "mum" to listOf("a lit candle"),
        "saat" to listOf("a wristwatch clock"),
        "gozluk" to listOf("eyeglasses"),
        "sapka" to listOf("a hat"),
        "canta" to listOf("a bag backpack"),
        "ayakkabi" to listOf("shoes sneakers"),
        "elbise" to listOf("a dress"),
        "ceket" to listOf("a jacket coat"),
        "kitap" to listOf("a book"),
        "defter" to listOf("a notebook"),
        "kalem" to listOf("a pen"),
        "gitar" to listOf("a guitar"),
        "piyano" to listOf("a piano"),
        "kamera" to listOf("a camera"),
        "hediye" to listOf("a gift box"),
        "bayrak" to listOf("a flag"),
        "para" to listOf("paper money banknotes"),
        "ilac" to listOf("medicine box tablets pills"),
        "belge" to listOf("a printed document"),
        "not" to listOf("handwritten notes"),
        "yazi" to listOf("written text"),
        "sohbet" to listOf("chat message screenshot"),
        "mesaj" to listOf("text message screenshot"),
        "kimlik" to listOf("an identity card"),
        "fatura" to listOf("a paper receipt invoice"),
        "fis" to listOf("a store receipt"),
        "logo" to listOf("a graphic logo"),
        "harita" to listOf("a map"),

        // Renkler & sıfatlar
        "kirmizi" to listOf("red"),
        "mavi" to listOf("blue"),
        "yesil" to listOf("green"),
        "sari" to listOf("yellow"),
        "turuncu" to listOf("orange"),
        "mor" to listOf("purple"),
        "pembe" to listOf("pink"),
        "siyah" to listOf("black"),
        "beyaz" to listOf("white"),
        "gri" to listOf("gray"),
        "kahverengi" to listOf("brown"),
        "lacivert" to listOf("dark blue"),
        "turkuaz" to listOf("turquoise"),
        "altin" to listOf("gold"),
        "buyuk" to listOf("large"),
        "kucuk" to listOf("small"),
        "eski" to listOf("historic old"),
        "yeni" to listOf("modern"),
        "guzel" to listOf("beautiful"),
        "sevimli" to listOf("cute"),
        "sicak" to listOf("warm"),
        "soguk" to listOf("cold"),
        "parlak" to listOf("bright"),
        "canli" to listOf("colorful"),
        "mutlu" to listOf("happy smiling")
    )

    fun buildPromptPlan(rawTurkishQuery: String): VisualPromptPlan {
        val trimmed = rawTurkishQuery.trim()
        val parsed = TurkishTextProcessor.parseQuery(trimmed)
        val tokens = parsed.normalizedTokens

        val isDocOrText = tokens.any { tok ->
            tok in DOCUMENT_OR_TEXT_WORDS || TurkishTextProcessor.stemTurkish(tok) in DOCUMENT_OR_TEXT_WORDS
        }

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

        val foldedFull = tokens.joinToString(" ")
        var remaining = foldedFull
        val matchedPhraseAlts = ArrayList<List<String>>()

        for ((trPhrase, enAlts) in PHRASE_MAP) {
            if (remaining.contains(trPhrase)) {
                matchedPhraseAlts.add(enAlts)
                remaining = remaining.replace(trPhrase, " ").trim()
            }
        }

        val remTokens = remaining.split(Regex("\\s+")).filter { it.length >= 2 }
        val wordAlts = ArrayList<List<String>>()
        var translatedHits = matchedPhraseAlts.size

        for (tok in remTokens) {
            val stem = TurkishTextProcessor.stemTurkish(tok)
            val mapped = WORD_MAP[tok] ?: WORD_MAP[stem]
            if (mapped != null) {
                wordAlts.add(mapped)
                translatedHits++
            } else {
                wordAlts.add(listOf(tok))
            }
        }

        val prompts = LinkedHashSet<String>()

        if (translatedHits > 0) {
            // 1. ana kısa şablon (tüm parçaların ilk karşılığı)
            val primaryParts = matchedPhraseAlts.map { it.first() } + wordAlts.map { it.first() }
            val primaryEn = primaryParts.joinToString(" ").replace(Regex("\\s+"), " ").trim()
            if (primaryEn.isNotEmpty()) {
                prompts.add("a photo of $primaryEn")
            }

            // 2. alternatif şablon (varsa ikinci varyantı kullan -> daha dengeli anlamsal kapsama)
            val altParts = matchedPhraseAlts.map { it.last() } + wordAlts.map { it.last() }
            val altEn = altParts.joinToString(" ").replace(Regex("\\s+"), " ").trim()
            if (altEn.isNotEmpty() && altEn != primaryEn) {
                prompts.add("a photo of $altEn")
            } else if (primaryEn.isNotEmpty()) {
                prompts.add(primaryEn)
            }
        } else {
            // Sözlükte olmayan nadir/özel kelime için çok dilli SigLIP 2
            val lower = trimmed.lowercase()
            prompts.add("a photo of $lower")
            prompts.add(lower)
        }

        return VisualPromptPlan(
            positivePrompts = prompts.toList(),
            isDocumentOrTextQuery = isDocOrText,
            explicitSeasonHints = explicitSeasons,
            explicitTimeHints = explicitTimes,
            wasTranslated = translatedHits > 0
        )
    }
}
