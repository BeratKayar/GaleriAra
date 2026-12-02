package com.ktu.galeriara.search

import com.ktu.galeriara.data.db.FloatVectorCodec
import com.ktu.galeriara.data.db.PhotoHeader
import com.ktu.galeriara.nlp.ParsedTurkishQuery
import com.ktu.galeriara.nlp.TurkishTextProcessor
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
 * SigLIP 2 aktifken alakasız renk eşleşmelerini tamamen dışarıda bırakarak saf anlamsal
 * kosinüs benzerliği + adaptif istatistiksel kalibrasyon ile sıralama yapar.
 */
class TurkishSearchEngine(
    private val textEmbedder: ((String) -> FloatArray?)? = null
) {

    fun search(
        rawQuery: String,
        indexedPhotos: List<PhotoHeader>,
        neuralVectors: Map<String, FloatArray> = emptyMap(),
        maxResults: Int = 120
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
        // Yalnızca nöral vektörü çıkarılmış fotoğrafları değerlendir (renk kirliliğini sıfırla)
        val candidates = ArrayList<Pair<PhotoHeader, Float>>(neuralVectors.size)
        var sum = 0.0
        var sumSq = 0.0
        var maxCos = -1f

        for (photo in indexedPhotos) {
            val vec = neuralVectors[photo.id] ?: continue
            val cos = FloatVectorCodec.cosineSimilarityNormalized(queryEmbedding, vec)
            candidates.add(photo to cos)
            sum += cos
            sumSq += cos * cos
            if (cos > maxCos) maxCos = cos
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

        // Küçük koleksiyonlarda (ör. test veya <10 foto) z-skoru yerine doğrudan kosinüs sırası kullan
        val useStatsThreshold = candidates.size >= 12
        val dynamicFloor = if (useStatsThreshold) {
            maxOf(0.055f, mean + 0.75f * std)
        } else {
            maxOf(0.055f, maxCos * 0.55f)
        }
        val normBottom = (mean + 0.35f * std).coerceAtMost(maxCos - 0.01f)
        val normSpan = (maxCos - normBottom).coerceAtLeast(0.04f)

        val scored = ArrayList<SearchResult>(minOf(candidates.size, maxResults))

        for ((photo, cos) in candidates) {
            val passes = if (useStatsThreshold) {
                cos >= dynamicFloor || cos >= maxCos * 0.82f
            } else {
                cos >= dynamicFloor
            }
            if (!passes) continue

            // Albüm/yıl/mevsim gibi bağlamsal ipucu varsa küçük (+0.025) eşitlik bozucu ekle
            val timeAlbumTokens = TurkishTextProcessor.tokenizeFolded(
                "${photo.bucketName} ${photo.timeAndSeasonTr}"
            ).toSet()
            var tieBreak = 0f
            val reasons = ArrayList<String>(3)
            reasons.add("SigLIP 2")

            if (parsed.seasonHints.any { it in timeAlbumTokens } || parsed.timeHints.any { it in timeAlbumTokens }) {
                tieBreak += 0.02f
                val matchedTime = (parsed.seasonHints + parsed.timeHints).firstOrNull { it in timeAlbumTokens }
                if (matchedTime != null) reasons.add(matchedTime)
            }
            val matchedAlbum = parsed.normalizedTokens.firstOrNull { it in timeAlbumTokens }
            if (matchedAlbum != null && matchedAlbum !in reasons) {
                tieBreak += 0.02f
                reasons.add(photo.bucketName)
            }

            val rawNorm = ((cos - normBottom) / normSpan).coerceIn(0f, 1f)
            val displayPct = (45f + rawNorm * 54f).toInt().coerceIn(40, 99)

            scored.add(
                SearchResult(
                    photo = photo,
                    scorePercent = displayPct,
                    rawScore = cos + tieBreak,
                    matchedReasons = reasons.distinct().take(3)
                )
            )
        }

        scored.sortByDescending { it.rawScore }
        val finalResults = if (scored.size > maxResults) scored.subList(0, maxResults) else scored
        val latencyMs = (System.nanoTime() - startNs) / 1_000_000.0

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

        // Çok kelimeli sorguda hiç birincil kelime eşleşmiyorsa sadece renk eş anlamlısıyla eşleştirme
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
}
