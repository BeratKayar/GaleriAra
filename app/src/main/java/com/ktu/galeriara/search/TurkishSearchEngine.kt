package com.ktu.galeriara.search

import com.ktu.galeriara.data.db.FloatVectorCodec
import com.ktu.galeriara.data.db.PhotoIndexEntity
import com.ktu.galeriara.nlp.ParsedTurkishQuery
import com.ktu.galeriara.nlp.TurkishTextProcessor

enum class SearchEngineMode(val labelTr: String) {
    HYBRID_SIGLIP2("SigLIP 2 ONNX + Türkçe İndeks (Hibrit)"),
    TURKISH_PREINDEX("Ön-İndekslenmiş Türkçe Anlamsal Motor")
}

data class SearchResult(
    val photo: PhotoIndexEntity,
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
 * Ön-indekslenmiş yerel veritabanı kayıtları üzerinde çalışan Türkçe arama motoru.
 *
 * ÖZGÜNLÜK KRİTERİ: Arama aşamasında ML Kit veya dinamik görüntü taraması KESİNLİKLE
 * kullanılmaz; tüm sorgular önceden hesaplanmış Türkçe indeks ve gömme vektörleri
 * üzerinden milisaniyeler içinde yürütülür.
 */
class TurkishSearchEngine(
    private val textEmbedder: ((String) -> FloatArray?)? = null
) {

    fun search(
        rawQuery: String,
        indexedPhotos: List<PhotoIndexEntity>,
        minThreshold: Float = 0.14f
    ): SearchResponse {
        val startNs = System.nanoTime()
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) {
            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
            return SearchResponse(
                query = "",
                results = indexedPhotos.map { SearchResult(it, 100, 1f, emptyList()) },
                latencyMs = elapsedMs,
                engineMode = SearchEngineMode.TURKISH_PREINDEX,
                totalSearched = indexedPhotos.size
            )
        }

        val parsed = TurkishTextProcessor.parseQuery(trimmed)
        val hasNeuralPhotos = indexedPhotos.any { it.indexedWithNeural && it.neuralEmbedding != null }
        val embedder = textEmbedder
        val queryEmbedding: FloatArray? = if (hasNeuralPhotos && embedder != null) {
            runCatching { embedder.invoke(trimmed) }.getOrNull()
        } else {
            null
        }

        val mode = if (queryEmbedding != null) {
            SearchEngineMode.HYBRID_SIGLIP2
        } else {
            SearchEngineMode.TURKISH_PREINDEX
        }

        val scored = ArrayList<SearchResult>(indexedPhotos.size)

        for (photo in indexedPhotos) {
            val (lexicalScore, reasons) = scoreTurkishPreIndex(parsed, photo)
            var finalScore = lexicalScore
            val allReasons = reasons.toMutableList()

            if (queryEmbedding != null && photo.neuralEmbedding != null) {
                val photoVec = FloatVectorCodec.decode(photo.neuralEmbedding)
                val cos = FloatVectorCodec.cosineSimilarityNormalized(queryEmbedding, photoVec)
                // SigLIP 2 kosinüs benzerliği tipik olarak [0.04, 0.32] bandında ayrışır
                val neuralNorm = ((cos - 0.04f) / 0.26f).coerceIn(0f, 1f)
                finalScore = (0.72f * neuralNorm + 0.28f * lexicalScore).coerceIn(0f, 1f)
                if (neuralNorm >= 0.45f) {
                    allReasons.add(0, "anlamsal vektör")
                }
            }

            if (finalScore >= minThreshold) {
                val pct = (finalScore * 100f).toInt().coerceIn(1, 99)
                scored.add(
                    SearchResult(
                        photo = photo,
                        scorePercent = pct,
                        rawScore = finalScore,
                        matchedReasons = allReasons.distinct().take(3)
                    )
                )
            }
        }

        scored.sortByDescending { it.rawScore }
        val latencyMs = (System.nanoTime() - startNs) / 1_000_000.0

        return SearchResponse(
            query = trimmed,
            results = scored,
            latencyMs = latencyMs,
            engineMode = mode,
            totalSearched = indexedPhotos.size
        )
    }

    private fun scoreTurkishPreIndex(
        parsed: ParsedTurkishQuery,
        photo: PhotoIndexEntity
    ): Pair<Float, List<String>> {
        if (parsed.expandedTerms.isEmpty()) return 0f to emptyList()

        val docTokens = photo.searchableText.split(' ').filter { it.isNotEmpty() }.toSet()
        val colorTokens = TurkishTextProcessor.tokenizeFolded(photo.dominantColorsTr).toSet()
        val sceneTokens = TurkishTextProcessor.tokenizeFolded(photo.sceneTagsTr).toSet()
        val timeTokens = TurkishTextProcessor.tokenizeFolded(photo.timeAndSeasonTr).toSet()
        val nameTokens = TurkishTextProcessor.tokenizeFolded(
            photo.displayName.substringBeforeLast('.') + " " + photo.bucketName
        ).toSet()

        var matchedWeight = 0f
        var maxPossibleWeight = 0f
        var exactPrimaryHits = 0
        val reasons = LinkedHashSet<String>()

        for ((term, weight) in parsed.expandedTerms) {
            maxPossibleWeight += weight

            var termMatch = 0f
            var matchedPretty: String? = null

            when {
                term in nameTokens -> {
                    termMatch = 1.0f
                    matchedPretty = term
                }
                term in sceneTokens -> {
                    termMatch = 0.96f
                    matchedPretty = term
                }
                term in colorTokens -> {
                    termMatch = 0.92f
                    matchedPretty = term
                }
                term in timeTokens -> {
                    termMatch = 0.88f
                    matchedPretty = term
                }
                term in docTokens -> {
                    termMatch = 0.84f
                    matchedPretty = term
                }
                term.length >= 4 && docTokens.any { it.startsWith(term) || term.startsWith(it) && it.length >= 4 } -> {
                    termMatch = 0.65f
                    matchedPretty = term
                }
            }

            if (termMatch > 0f) {
                matchedWeight += weight * termMatch
                if (weight >= 0.95f) exactPrimaryHits++
                if (matchedPretty != null && reasons.size < 4) {
                    reasons.add(prettifyReason(matchedPretty, photo))
                }
            }
        }

        // Birincil sorgu terimlerinin kapsam oranı (coverage) + ağırlıklı benzerlik
        val primaryCount = parsed.normalizedTokens.size.coerceAtLeast(1)
        val primaryCoverage = (exactPrimaryHits.toFloat() / primaryCount.toFloat()).coerceIn(0f, 1f)
        val expandedRatio = if (maxPossibleWeight > 0f) {
            (matchedWeight / maxPossibleWeight).coerceIn(0f, 1f)
        } else {
            0f
        }

        // Renk / mevsim / gün dilimi doğrudan eşleşme bonusu
        var contextBonus = 0f
        if (parsed.colorHints.isNotEmpty() && parsed.colorHints.any { it in colorTokens }) {
            contextBonus += 0.14f
        }
        if (parsed.seasonHints.isNotEmpty() && parsed.seasonHints.any { it in timeTokens || it in sceneTokens }) {
            contextBonus += 0.10f
        }
        if (parsed.timeHints.isNotEmpty() && parsed.timeHints.any { it in timeTokens || it in sceneTokens }) {
            contextBonus += 0.10f
        }

        // Genişletilmiş terimlerin yalnızca küçük bir alt kümesi eşleştiğinde bile anlamlı skor ver
        val combined = (0.52f * primaryCoverage + 0.48f * kotlin.math.sqrt(expandedRatio.toDouble()).toFloat() + contextBonus)
            .coerceIn(0f, 1f)

        // Hiçbir terim eşleşmediyse sıfır döndür
        if (matchedWeight <= 0f) return 0f to emptyList()
        return combined to reasons.toList()
    }

    private fun prettifyReason(foldedTerm: String, photo: PhotoIndexEntity): String {
        val candidates = (photo.sceneTagsTr.split(",") + photo.dominantColorsTr.split(",") + photo.timeAndSeasonTr.split(","))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return candidates.firstOrNull {
            TurkishTextProcessor.foldTurkish(it) == foldedTerm ||
                TurkishTextProcessor.foldTurkish(it).contains(foldedTerm)
        } ?: foldedTerm
    }
}
