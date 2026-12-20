package com.ktu.galeriara.search

import android.util.Log
import com.ktu.galeriara.data.db.FloatVectorCodec
import com.ktu.galeriara.data.db.PhotoHeader
import com.ktu.galeriara.nlp.ParsedTurkishQuery
import com.ktu.galeriara.nlp.TurkishTextProcessor
import com.ktu.galeriara.nlp.TurkishToVisualEnglish
import kotlin.math.exp
import kotlin.math.sqrt

enum class SearchEngineMode(val labelTr: String) {
    SIGLIP2_NEURAL("SigLIP 2 ONNX (768-dim Nöral Vektör)"),
    TURKISH_PREINDEX("Ön-İndekslenmiş Türkçe İndeks")
}

data class SearchResult(
    val photo: PhotoHeader,
    val scorePercent: Int,
    val rawScore: Float,
    val matchedReasons: List<String>
)

data class SearchResponse(
    val query: String,
    val results: List<SearchResult>,
    val latencyMs: Double,
    val engineMode: SearchEngineMode,
    val totalSearched: Int
)

/**
 * Ön-indekslenmiş yerel kayıtlar ve RAM'deki 768 boyutlu SigLIP 2 vektör önbelleği
 * üzerinde çalışan Türkçe arama motoru.
 *
 * - Her istemin kendi galeri dağılımına (mean, std) göre Z-skoru + artış payı (excess)
 *   tabanlı kalibrasyon uygular; böylece hem bariz nesneler (%85–%98) hak ettiği puanı alır
 *   hem de daha fazla gerçek eşleşme (kedi, doğa, çiçek) yakalanırken gürültü elenir.
 */
class TurkishSearchEngine(
    private val textEmbedder: ((String) -> FloatArray?)? = null,
    private val negativeUiTextEmbedder: (() -> FloatArray?)? = null
) {

    fun search(
        rawQuery: String,
        indexedPhotos: List<PhotoHeader>,
        neuralVectors: Map<String, FloatArray> = emptyMap(),
        maxResults: Int = 100
    ): SearchResponse {
        val startNs = System.nanoTime()
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) {
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
            return SearchResponse(
                query = "",
                results = indexedPhotos.take(300).map { SearchResult(it, 100, 1f, emptyList()) },
                latencyMs = elapsedMs,
                engineMode = if (neuralVectors.isNotEmpty()) {
                    SearchEngineMode.SIGLIP2_NEURAL
                } else {
                    SearchEngineMode.TURKISH_PREINDEX
                },
                totalSearched = indexedPhotos.size
            )
        }

        val parsed = TurkishTextProcessor.parseQuery(trimmed)
        val embedder = textEmbedder
        val queryEmbedding: FloatArray? = if (neuralVectors.isNotEmpty() && embedder != null) {
            runCatching { embedder.invoke(trimmed) }.getOrNull()
        } else {
            null
        }

        if (queryEmbedding != null) {
            return searchNeural(
                trimmed = trimmed,
                parsed = parsed,
                queryEmbedding = queryEmbedding,
                indexedPhotos = indexedPhotos,
                neuralVectors = neuralVectors,
                maxResults = maxResults,
                startNs = startNs
            )
        }

        return searchLexicalPreIndex(
            trimmed = trimmed,
            parsed = parsed,
            indexedPhotos = indexedPhotos,
            maxResults = maxResults,
            startNs = startNs
        )
    }

    private fun searchNeural(
        trimmed: String,
        parsed: ParsedTurkishQuery,
        queryEmbedding: FloatArray,
        indexedPhotos: List<PhotoHeader>,
        neuralVectors: Map<String, FloatArray>,
        maxResults: Int,
        startNs: Long
    ): SearchResponse {
        val plan = TurkishToVisualEnglish.buildPromptPlan(trimmed)
        val negEmbedder = negativeUiTextEmbedder
        val negUiVec: FloatArray? = if (!plan.isDocumentOrTextQuery && negEmbedder != null) {
            runCatching { negEmbedder.invoke() }.getOrNull()
        } else {
            null
        }

        val candidates = ArrayList<Triple<PhotoHeader, Float, Float>>(neuralVectors.size)
        var sum = 0.0
        var sumSq = 0.0
        var maxEff = -1f

        for (photo in indexedPhotos) {
            val vec = neuralVectors[photo.id] ?: continue
            val rawCos = FloatVectorCodec.cosineSimilarityNormalized(queryEmbedding, vec)

            // Görsel aramada ekran görüntüsü / sohbet / logo / belgeyi net biçimde bastır
            // (Sözlük dışı ham Türkçe fallback sorgularda Türkçe metin/tabela sapmasını ekstra bastır)
            var penalty = 0f
            if (negUiVec != null) {
                val uiCos = FloatVectorCodec.cosineSimilarityNormalized(negUiVec, vec)
                val uiThreshold = if (plan.wasTranslated) 0.072f else 0.062f
                val uiSlope = if (plan.wasTranslated) 0.62f else 0.78f
                if (uiCos > uiThreshold) {
                    penalty += (uiCos - uiThreshold) * uiSlope
                }
                val bucketFold = TurkishTextProcessor.foldTurkish(photo.bucketName)
                if (bucketFold.contains("screenshot") || bucketFold.contains("ekran")) {
                    penalty += 0.020f
                }
            }

            val effCos = rawCos - penalty
            candidates.add(Triple(photo, rawCos, effCos))
            sum += effCos
            sumSq += effCos * effCos
            if (effCos > maxEff) maxEff = effCos
        }

        if (candidates.isEmpty()) {
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
            return SearchResponse(
                query = trimmed,
                results = emptyList(),
                latencyMs = elapsedMs,
                engineMode = SearchEngineMode.SIGLIP2_NEURAL,
                totalSearched = 0
            )
        }

        val n = candidates.size.toDouble()
        val mean = (sum / n).toFloat()
        val variance = ((sumSq / n) - mean * mean).coerceAtLeast(1e-6)
        val std = sqrt(variance).toFloat()

        // Gerçek telefon (5.719 fotoğraf) kalibrasyonlu çift kapı + tepe güven doğrulaması:
        // 1) Galeride hiç olmayan nesnelerde (ör. "satranç" %43-%47 kuyruk gürültüsü) en iyi tek
        //    fotoğraf bile tepe güven kapısını (z >= 2.55, eff >= 0.082) geçemez -> 0 sonuç döner.
        // 2) Gerçek görsel eşleşmelerde z >= 2.35 ve delta >= 0.034 kapısı alakasız kuyrukları
        //    temizlerken gerçek kedi/araba/halı saha/gün batımı eşleşmelerini korur.
        val useStatsGate = candidates.size >= 15
        val peakGate = if (useStatsGate) {
            maxOf(0.082f, mean + 0.038f, mean + 2.55f * std)
        } else {
            0.085f
        }
        if (useStatsGate && maxEff < peakGate) {
            val latencyMs = (System.nanoTime() - startNs) / 1_000_000.0
            return SearchResponse(
                query = trimmed,
                results = emptyList(),
                latencyMs = latencyMs,
                engineMode = SearchEngineMode.SIGLIP2_NEURAL,
                totalSearched = candidates.size
            )
        }

        val minEffectiveFloor = if (useStatsGate) {
            maxOf(0.074f, mean + 0.034f, mean + 2.35f * std)
        } else {
            maxOf(0.085f, maxEff * 0.55f)
        }

        val scored = ArrayList<SearchResult>()

        for ((photo, _, effCos) in candidates) {
            if (effCos < minEffectiveFloor) continue

            val displayPct = if (useStatsGate) {
                val z = (effCos - mean) / std.coerceAtLeast(0.008f)
                val delta = (effCos - mean).coerceAtLeast(0f)
                // Z-skoru + mutlak artış payı birlikte değerlendirilir:
                //   z=2.1, delta=0.032 -> ~%42 (ikincil gerçek eşleşme)
                //   z=3.2, delta=0.048 -> ~%74 (net eşleşme)
                //   z=4.5+, delta=0.068+ -> %92-%98 (bariz köpek / kedi / doğa / günbatımı!)
                val combinedEvidence = 0.65 * z + 0.35 * (delta / 0.015)
                val prob = 1.0 / (1.0 + exp(-(combinedEvidence - 2.35) * 1.15))
                (prob * 100.0).toInt().coerceIn(25, 99)
            } else {
                val logit = (effCos * 92.0 - 9.2)
                val prob = 1.0 / (1.0 + exp(-logit))
                (prob * 100.0).toInt().coerceIn(25, 99)
            }

            // Yalnızca kullanıcının AÇIKÇA yazdığı mevsim/zaman/albüm kelimelerine ufak bağlam bonusu
            val timeAlbumTokens = TurkishTextProcessor.tokenizeFolded(
                "${photo.bucketName} ${photo.timeAndSeasonTr}"
            ).toSet()
            var tieBreak = 0f
            val reasons = ArrayList<String>(3)
            reasons.add("SigLIP 2")

            if (plan.explicitSeasonHints.any { it in timeAlbumTokens }) {
                tieBreak += 0.008f
                plan.explicitSeasonHints.firstOrNull { it in timeAlbumTokens }?.let { reasons.add(it) }
            }
            if (plan.explicitTimeHints.any { it in timeAlbumTokens }) {
                tieBreak += 0.008f
                plan.explicitTimeHints.firstOrNull { it in timeAlbumTokens }?.let { reasons.add(it) }
            }
            val matchedAlbum = parsed.normalizedTokens.firstOrNull {
                it.length >= 4 && it in TurkishTextProcessor.tokenizeFolded(photo.bucketName)
            }
            if (matchedAlbum != null && photo.bucketName !in reasons) {
                tieBreak += 0.01f
                reasons.add(photo.bucketName)
            }

            scored.add(
                SearchResult(
                    photo = photo,
                    scorePercent = displayPct,
                    rawScore = effCos + tieBreak,
                    matchedReasons = reasons.distinct().take(3)
                )
            )
        }

        scored.sortByDescending { it.rawScore }
        val finalResults = if (scored.size > maxResults) scored.subList(0, maxResults) else scored
        val latencyMs = (System.nanoTime() - startNs) / 1_000_000.0

        runCatching {
            val topPreview = finalResults.take(3).joinToString {
                "${it.photo.displayName}(eff=${"%.3f".format(it.rawScore)}, %${it.scorePercent})"
            }
            Log.d(
                TAG,
                "Query='$trimmed' n=${candidates.size} mean=${"%.3f".format(mean)} std=${"%.3f".format(std)} max=${"%.3f".format(maxEff)} floor=${"%.3f".format(minEffectiveFloor)} hits=${finalResults.size} top=[$topPreview]"
            )
        }

        return SearchResponse(
            query = trimmed,
            results = finalResults,
            latencyMs = latencyMs,
            engineMode = SearchEngineMode.SIGLIP2_NEURAL,
            totalSearched = candidates.size
        )
    }

    private fun searchLexicalPreIndex(
        trimmed: String,
        parsed: ParsedTurkishQuery,
        indexedPhotos: List<PhotoHeader>,
        maxResults: Int,
        startNs: Long
    ): SearchResponse {
        val scored = ArrayList<SearchResult>()

        for (photo in indexedPhotos) {
            val (score, reasons) = scoreTurkishPreIndex(parsed, photo)
            if (score >= 0.34f) {
                val pct = (score * 100f).toInt().coerceIn(1, 99)
                scored.add(
                    SearchResult(
                        photo = photo,
                        scorePercent = pct,
                        rawScore = score,
                        matchedReasons = reasons.distinct().take(3)
                    )
                )
            }
        }

        scored.sortByDescending { it.rawScore }
        val finalResults = if (scored.size > maxResults) scored.subList(0, maxResults) else scored
        val latencyMs = (System.nanoTime() - startNs) / 1_000_000.0

        return SearchResponse(
            query = trimmed,
            results = finalResults,
            latencyMs = latencyMs,
            engineMode = SearchEngineMode.TURKISH_PREINDEX,
            totalSearched = indexedPhotos.size
        )
    }

    private fun scoreTurkishPreIndex(
        parsed: ParsedTurkishQuery,
        photo: PhotoHeader
    ): Pair<Float, List<String>> {
        if (parsed.normalizedTokens.isEmpty()) return 0f to emptyList()

        val docTokens = photo.searchableText.split(' ').filter { it.isNotEmpty() }.toSet()
        val colorTokens = TurkishTextProcessor.tokenizeFolded(photo.dominantColorsTr).toSet()
        val sceneTokens = TurkishTextProcessor.tokenizeFolded(photo.sceneTagsTr).toSet()
        val timeTokens = TurkishTextProcessor.tokenizeFolded(photo.timeAndSeasonTr).toSet()
        val nameTokens = TurkishTextProcessor.tokenizeFolded(
            photo.displayName.substringBeforeLast('.') + " " + photo.bucketName
        ).toSet()

        var primaryHits = 0
        var matchedWeight = 0f
        var maxPossibleWeight = 0f
        val reasons = LinkedHashSet<String>()

        for (token in parsed.normalizedTokens) {
            val stem = TurkishTextProcessor.stemTurkish(token)
            val hit = token in nameTokens || stem in nameTokens ||
                token in sceneTokens || stem in sceneTokens ||
                token in colorTokens || stem in colorTokens ||
                token in timeTokens || stem in timeTokens ||
                token in docTokens || stem in docTokens
            if (hit) primaryHits++
        }

        if (primaryHits == 0 && parsed.normalizedTokens.size >= 2) {
            return 0f to emptyList()
        }

        for ((term, weight) in parsed.expandedTerms) {
            maxPossibleWeight += weight
            val termMatch = when {
                term in nameTokens -> 1.0f
                term in sceneTokens -> 0.96f
                term in colorTokens -> 0.85f
                term in timeTokens -> 0.88f
                term in docTokens -> 0.82f
                else -> 0f
            }
            if (termMatch > 0f) {
                matchedWeight += weight * termMatch
                if (reasons.size < 3) {
                    reasons.add(prettifyReason(term, photo))
                }
            }
        }

        if (matchedWeight <= 0f) return 0f to emptyList()

        val primaryCoverage = primaryHits.toFloat() / parsed.normalizedTokens.size.toFloat()
        val expandedRatio = (matchedWeight / maxPossibleWeight.coerceAtLeast(1e-4f)).coerceIn(0f, 1f)
        val combined = (0.65f * primaryCoverage + 0.35f * sqrt(expandedRatio.toDouble()).toFloat())
            .coerceIn(0f, 1f)

        return combined to reasons.toList()
    }

    private fun prettifyReason(foldedTerm: String, photo: PhotoHeader): String {
        val candidates = (photo.sceneTagsTr.split(",") + photo.dominantColorsTr.split(",") + photo.timeAndSeasonTr.split(","))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return candidates.firstOrNull {
            TurkishTextProcessor.foldTurkish(it) == foldedTerm ||
                TurkishTextProcessor.foldTurkish(it).contains(foldedTerm)
        } ?: foldedTerm
    }

    companion object {
        private const val TAG = "GaleriAra.Search"
    }
}
