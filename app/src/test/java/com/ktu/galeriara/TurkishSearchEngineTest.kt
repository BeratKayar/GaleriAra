package com.ktu.galeriara

import com.ktu.galeriara.data.db.FloatVectorCodec
import com.ktu.galeriara.data.db.PhotoHeader
import com.ktu.galeriara.nlp.TurkishTextProcessor
import com.ktu.galeriara.search.SearchEngineMode
import com.ktu.galeriara.search.TurkishSearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TurkishSearchEngineTest {

    private fun sampleHeader(
        id: String,
        name: String,
        album: String,
        colors: String,
        scenes: String,
        timeSeason: String,
        indexedWithNeural: Boolean = false
    ): PhotoHeader {
        val searchable = TurkishTextProcessor.buildSearchableDocument(name, album, colors, scenes, timeSeason)
        return PhotoHeader(
            id = id,
            contentUri = "file:///demo/$name",
            displayName = name,
            bucketName = album,
            dateTakenMillis = 1_750_000_000_000L,
            dateModifiedSeconds = 1_750_000_000L,
            width = 640,
            height = 480,
            dominantColorsTr = colors,
            sceneTagsTr = scenes,
            timeAndSeasonTr = timeSeason,
            searchableText = searchable,
            indexedWithNeural = indexedWithNeural,
            indexedAtMillis = 1_750_000_000L,
            isDemo = true
        )
    }

    @Test
    fun `float vector codec roundtrip and cosine similarity are accurate`() {
        val original = FloatVectorCodec.l2Normalize(floatArrayOf(3f, 4f, 0f))
        val decoded = FloatVectorCodec.decode(FloatVectorCodec.encode(original))
        assertEquals(3, decoded.size)
        assertEquals(0.6f, decoded[0], 1e-5f)
        assertEquals(0.8f, decoded[1], 1e-5f)
        assertEquals(1.0f, FloatVectorCodec.cosineSimilarityNormalized(original, decoded), 1e-5f)
    }

    @Test
    fun `preindexed turkish search ranks sunset photo first even without turkish diacritics`() {
        val photos = listOf(
            sampleHeader(
                id = "1",
                name = "sahilde_gun_batimi.jpg",
                album = "Yaz Tatili",
                colors = "turuncu, sarı, mavi",
                scenes = "gün batımı, günbatımı, akşam, sahil, deniz",
                timeSeason = "2026, temmuz, yaz, akşam"
            ),
            sampleHeader(
                id = "2",
                name = "karli_kis_dagi.jpg",
                album = "Kış Tatili",
                colors = "beyaz, mavi, gri",
                scenes = "kar, karlı, kış, dağ, soğuk",
                timeSeason = "2026, ocak, kış, öğle"
            ),
            sampleHeader(
                id = "3",
                name = "masada_sicak_kahve.jpg",
                album = "Kafe",
                colors = "kahverengi, beyaz",
                scenes = "sıcak iç mekan, kahve, fincan",
                timeSeason = "2026, ekim, sonbahar, sabah"
            )
        )

        val engine = TurkishSearchEngine()

        val sunsetRes = engine.search("gun batimi sahil", photos)
        assertTrue(sunsetRes.results.isNotEmpty())
        assertEquals("1", sunsetRes.results.first().photo.id)
        assertEquals(SearchEngineMode.TURKISH_PREINDEX, sunsetRes.engineMode)

        val snowRes = engine.search("karlı kış dağı", photos)
        assertTrue(snowRes.results.isNotEmpty())
        assertEquals("2", snowRes.results.first().photo.id)
    }

    @Test
    fun `pure neural siglip2 mode ignores non-neural photos and ranks semantic vector first`() {
        val photos = listOf(
            sampleHeader(
                id = "cat",
                name = "IMG_001.jpg",
                album = "Kamera",
                colors = "gri, beyaz",
                scenes = "gündüz",
                timeSeason = "2026, mayıs, ilkbahar, öğle",
                indexedWithNeural = true
            ),
            sampleHeader(
                id = "car",
                name = "IMG_002.jpg",
                album = "Kamera",
                colors = "gri, beyaz",
                scenes = "gündüz",
                timeSeason = "2026, mayıs, ilkbahar, öğle",
                indexedWithNeural = true
            ),
            sampleHeader(
                id = "unindexed_noise",
                name = "kedi_sari.jpg",
                album = "WhatsApp",
                colors = "sarı",
                scenes = "kedi",
                timeSeason = "2026, mayıs, ilkbahar, öğle",
                indexedWithNeural = false
            )
        )

        val vectors = mapOf(
            "cat" to FloatVectorCodec.l2Normalize(floatArrayOf(1f, 0f, 0f, 0f)),
            "car" to FloatVectorCodec.l2Normalize(floatArrayOf(0f, 1f, 0f, 0f))
        )

        val engine = TurkishSearchEngine(
            textEmbedder = { _ -> FloatVectorCodec.l2Normalize(floatArrayOf(0.98f, 0.05f, 0f, 0f)) }
        )
        val res = engine.search("uyuyan sevimli kedi", photos, vectors)
        assertEquals(SearchEngineMode.SIGLIP2_NEURAL, res.engineMode)
        assertEquals(1, res.results.size)
        assertEquals("cat", res.results.first().photo.id)
        assertTrue(res.results.first().scorePercent >= 70)

        // Alakasız düşük kosinüs (cos=0.05) asla %91'e esnetilmemeli, elenmeli
        val unrelatedEngine = TurkishSearchEngine(
            textEmbedder = { _ -> FloatVectorCodec.l2Normalize(floatArrayOf(0.05f, 0.04f, 0.99f, 0f)) }
        )
        val noMatchRes = unrelatedEngine.search("kedi", photos, vectors)
        assertEquals(0, noMatchRes.results.size)
    }

    @Test
    fun `large gallery with only mild tail noise returns zero results via peak confidence gate`() {
        val photos = (1..25).map { idx ->
            sampleHeader(
                id = "p$idx",
                name = "IMG_$idx.jpg",
                album = "Kamera",
                colors = "gri",
                scenes = "gündüz",
                timeSeason = "2026, aralık, kış",
                indexedWithNeural = true
            )
        }
        // Sorgu vektörü [1, 0, 0, 0]; fotoğrafların kosinüsü 0.03..0.072 arasında (gerçek eşleşme yok)
        val vectors = photos.associate { p ->
            val idx = p.id.removePrefix("p").toInt()
            val cos = if (idx == 25) 0.075f else 0.035f + (idx % 5) * 0.004f
            val rest = kotlin.math.sqrt(1f - cos * cos)
            p.id to floatArrayOf(cos, rest, 0f, 0f)
        }
        val engine = TurkishSearchEngine(
            textEmbedder = { _ -> floatArrayOf(1f, 0f, 0f, 0f) }
        )
        val res = engine.search("satranç", photos, vectors)
        assertEquals(0, res.results.size)
    }
}
