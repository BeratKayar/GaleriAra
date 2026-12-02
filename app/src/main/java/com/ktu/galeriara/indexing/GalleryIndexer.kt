package com.ktu.galeriara.indexing

import android.content.Context
import android.graphics.Bitmap
import com.ktu.galeriara.data.db.FloatVectorCodec
import com.ktu.galeriara.data.db.NeuralVectorCache
import com.ktu.galeriara.data.db.PhotoIndexDao
import com.ktu.galeriara.data.db.PhotoIndexEntity
import com.ktu.galeriara.ml.SigLip2OnnxEngine
import com.ktu.galeriara.ml.VisualFeatureExtractor
import com.ktu.galeriara.ml.VisualFeatureResult
import com.ktu.galeriara.nlp.TurkishTextProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

data class IndexingProgress(
    val isRunning: Boolean = false,
    val wasPausedByUser: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val newlyIndexed: Int = 0,
    val skippedCached: Int = 0,
    val failedCount: Int = 0,
    val currentFileName: String = "",
    val lastDurationMs: Long = 0L,
    val avgMsPerPhoto: Double = 0.0,
    val usedNeuralModel: Boolean = false
)

/**
 * 4'lü paralel ön-yükleme + 4'lü toplu ONNX çıkarımı (batch=4) kullanan,
 * duraklatılabilir/devam ettirilebilir ve albüm/adet filtreli artımlı ön-indeksleyici.
 */
class GalleryIndexer(
    private val context: Context,
    private val dao: PhotoIndexDao,
    private val neuralEngine: SigLip2OnnxEngine,
    private val vectorCache: NeuralVectorCache
) {
    private val _progress = MutableStateFlow(IndexingProgress())
    val progress: StateFlow<IndexingProgress> = _progress.asStateFlow()

    private data class PreparedPhoto(
        val candidate: GalleryPhotoCandidate,
        val bitmap: Bitmap,
        val realWidth: Int,
        val realHeight: Int,
        val visual: VisualFeatureResult,
        val timeTags: List<String>
    )

    suspend fun indexGallery(
        includeDeviceGallery: Boolean = true,
        includeDemoPhotos: Boolean = false,
        forceReindexAll: Boolean = false,
        albumFilter: String? = null,
        maxCount: Int? = null
    ): IndexingProgress = withContext(Dispatchers.IO) {
        val neuralReady = neuralEngine.ensureVisionLoaded()

        val candidates = ArrayList<GalleryPhotoCandidate>()
        if (includeDeviceGallery) {
            candidates.addAll(
                GalleryScanner.scanDeviceGallery(
                    context = context,
                    albumFilter = albumFilter,
                    maxCount = maxCount
                )
            )
        }
        if (includeDemoPhotos) {
            candidates.addAll(DemoGalleryGenerator.generateOrLoadDemoPhotos(context))
        }

        val existingMeta = dao.getSyncMeta()
        val existingById = existingMeta.associateBy { it.id }

        if (includeDeviceGallery && albumFilter.isNullOrBlank() && maxCount == null) {
            val currentMediaIds = candidates.filterNot { it.isDemo }.map { it.id }.toSet()
            val staleIds = existingMeta
                .filter { !it.isDemo && it.id !in currentMediaIds }
                .map { it.id }
            if (staleIds.isNotEmpty()) {
                staleIds.chunked(500).forEach { chunk ->
                    dao.deleteByIds(chunk)
                    vectorCache.removeAll(chunk)
                }
            }
        }

        // Önce zaten güncel olanları anında ayır (gerçek ETA ölçümünü bozmamak için)
        val toProcess = ArrayList<GalleryPhotoCandidate>(candidates.size)
        var skipped = 0
        for (c in candidates) {
            val prev = existingById[c.id]
            val upToDate = prev != null &&
                !forceReindexAll &&
                prev.dateModifiedSeconds == c.dateModifiedSeconds &&
                (!neuralReady || prev.indexedWithNeural)
            if (upToDate) {
                skipped++
            } else {
                toProcess.add(c)
            }
        }

        val total = candidates.size
        var processed = skipped
        var newlyIndexed = 0
        var failed = 0

        _progress.value = IndexingProgress(
            isRunning = true,
            wasPausedByUser = false,
            processed = processed,
            total = total,
            skippedCached = skipped,
            usedNeuralModel = neuralReady
        )

        val workStartNs = System.nanoTime()
        val dbBatch = ArrayList<PhotoIndexEntity>(DB_FLUSH_SIZE)

        suspend fun flushDb() {
            if (dbBatch.isNotEmpty()) {
                dao.upsertAll(dbBatch.toList())
                dbBatch.clear()
            }
        }

        try {
            // 4'lü mikro-partiler: paralel thumbnail decode + toplu ONNX vision çıkarımı
            val microChunks = toProcess.chunked(INFERENCE_BATCH_SIZE)
            for (chunk in microChunks) {
                coroutineContext.ensureActive()

                val preparedList = coroutineScope {
                    chunk.map { cand ->
                        async(Dispatchers.IO) { preparePhoto(cand) }
                    }.awaitAll()
                }

                val validPrepared = preparedList.filterNotNull()
                failed += (chunk.size - validPrepared.size)

                try {
                    val embeddings = if (neuralReady && validPrepared.isNotEmpty()) {
                        neuralEngine.encodeImageBatch(validPrepared.map { it.bitmap })
                    } else {
                        List(validPrepared.size) { null }
                    }

                    for (i in validPrepared.indices) {
                        val prep = validPrepared[i]
                        val neuralVec = embeddings.getOrNull(i)
                        val cleanFileName = prep.candidate.displayName
                            .substringBeforeLast('.')
                            .replace('_', ' ')
                            .replace('-', ' ')
                        val searchable = TurkishTextProcessor.buildSearchableDocument(
                            cleanFileName,
                            prep.candidate.bucketName,
                            prep.visual.dominantColorsTr.joinToString(" "),
                            prep.visual.sceneTagsTr.joinToString(" "),
                            prep.timeTags.joinToString(" ")
                        )
                        val entity = PhotoIndexEntity(
                            id = prep.candidate.id,
                            contentUri = prep.candidate.contentUri.toString(),
                            displayName = prep.candidate.displayName,
                            bucketName = prep.candidate.bucketName,
                            dateTakenMillis = prep.candidate.dateTakenMillis,
                            dateModifiedSeconds = prep.candidate.dateModifiedSeconds,
                            width = prep.realWidth,
                            height = prep.realHeight,
                            dominantColorsTr = prep.visual.dominantColorsTr.joinToString(", "),
                            sceneTagsTr = prep.visual.sceneTagsTr.joinToString(", "),
                            timeAndSeasonTr = prep.timeTags.joinToString(", "),
                            searchableText = searchable,
                            visualSignature = FloatVectorCodec.encode(prep.visual.visualSignature),
                            neuralEmbedding = neuralVec?.let { FloatVectorCodec.encode(it) },
                            indexedWithNeural = neuralVec != null,
                            indexedAtMillis = System.currentTimeMillis(),
                            isDemo = prep.candidate.isDemo
                        )
                        dbBatch.add(entity)
                        if (neuralVec != null) {
                            vectorCache.put(entity.id, neuralVec)
                        }
                        newlyIndexed++
                    }
                } finally {
                    validPrepared.forEach { runCatching { it.bitmap.recycle() } }
                }

                processed += chunk.size
                if (dbBatch.size >= DB_FLUSH_SIZE) {
                    flushDb()
                }

                val elapsedMs = ((System.nanoTime() - workStartNs) / 1_000_000L).coerceAtLeast(1L)
                val avgMs = if (newlyIndexed > 0) elapsedMs.toDouble() / newlyIndexed else 0.0
                _progress.value = _progress.value.copy(
                    processed = processed,
                    newlyIndexed = newlyIndexed,
                    skippedCached = skipped,
                    failedCount = failed,
                    currentFileName = chunk.last().displayName,
                    avgMsPerPhoto = avgMs
                )
            }

            flushDb()

            val elapsedMs = ((System.nanoTime() - workStartNs) / 1_000_000L).coerceAtLeast(1L)
            val avgMs = if (newlyIndexed > 0) elapsedMs.toDouble() / newlyIndexed else 0.0
            val finalState = IndexingProgress(
                isRunning = false,
                wasPausedByUser = false,
                processed = processed,
                total = total,
                newlyIndexed = newlyIndexed,
                skippedCached = skipped,
                failedCount = failed,
                currentFileName = "",
                lastDurationMs = elapsedMs,
                avgMsPerPhoto = avgMs,
                usedNeuralModel = neuralReady
            )
            _progress.value = finalState
            finalState
        } catch (ce: CancellationException) {
            withContext(NonCancellable) {
                runCatching { flushDb() }
            }
            val elapsedMs = ((System.nanoTime() - workStartNs) / 1_000_000L).coerceAtLeast(1L)
            val avgMs = if (newlyIndexed > 0) elapsedMs.toDouble() / newlyIndexed else 0.0
            _progress.value = IndexingProgress(
                isRunning = false,
                wasPausedByUser = true,
                processed = processed,
                total = total,
                newlyIndexed = newlyIndexed,
                skippedCached = skipped,
                failedCount = failed,
                currentFileName = "",
                lastDurationMs = elapsedMs,
                avgMsPerPhoto = avgMs,
                usedNeuralModel = neuralReady
            )
            throw ce
        }
    }

    private fun preparePhoto(candidate: GalleryPhotoCandidate): PreparedPhoto? {
        val bitmap = GalleryScanner.loadFastThumbnailBitmap(context, candidate.contentUri, 224)
            ?: return null
        return try {
            val realWidth = if (candidate.width > 0) candidate.width else bitmap.width
            val realHeight = if (candidate.height > 0) candidate.height else bitmap.height
            val visual = VisualFeatureExtractor.extract(bitmap, realWidth, realHeight)
            val timeTags = GalleryScanner.buildTurkishTimeAndSeasonTags(candidate.dateTakenMillis)
            PreparedPhoto(candidate, bitmap, realWidth, realHeight, visual, timeTags)
        } catch (_: Throwable) {
            bitmap.recycle()
            null
        }
    }

    companion object {
        private const val INFERENCE_BATCH_SIZE = 4
        private const val DB_FLUSH_SIZE = 16
    }
}
