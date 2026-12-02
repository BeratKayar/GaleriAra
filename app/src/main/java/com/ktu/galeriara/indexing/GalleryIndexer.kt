package com.ktu.galeriara.indexing

import android.content.Context
import com.ktu.galeriara.data.db.FloatVectorCodec
import com.ktu.galeriara.data.db.NeuralVectorCache
import com.ktu.galeriara.data.db.PhotoIndexDao
import com.ktu.galeriara.data.db.PhotoIndexEntity
import com.ktu.galeriara.ml.SigLip2OnnxEngine
import com.ktu.galeriara.ml.VisualFeatureExtractor
import com.ktu.galeriara.nlp.TurkishTextProcessor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
 * Fotoğrafları tek seferlik analiz edip Room indeksine kaydeden, duraklatılabilir/devam ettirilebilir
 * ve albüm/adet filtreli artımlı ön-indeksleyici.
 */
class GalleryIndexer(
    private val context: Context,
    private val dao: PhotoIndexDao,
    private val neuralEngine: SigLip2OnnxEngine,
    private val vectorCache: NeuralVectorCache
) {
    private val _progress = MutableStateFlow(IndexingProgress())
    val progress: StateFlow<IndexingProgress> = _progress.asStateFlow()

    suspend fun indexGallery(
        includeDeviceGallery: Boolean = true,
        includeDemoPhotos: Boolean = false,
        forceReindexAll: Boolean = false,
        albumFilter: String? = null,
        maxCount: Int? = null
    ): IndexingProgress = withContext(Dispatchers.IO) {
        val startNs = System.nanoTime()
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

        // Yalnızca hafif üst veri okunur (BLOB yok -> anlık ve güvenli!)
        val existingMeta = dao.getSyncMeta()
        val existingById = existingMeta.associateBy { it.id }

        // Yalnızca tüm galeri filtresiz tarandığında silinen fotoğrafları temizle
        if (includeDeviceGallery && albumFilter.isNullOrBlank() && maxCount == null) {
            val currentMediaIds = candidates.filterNot { it.isDemo }.map { it.id }.toSet()
            val staleIds = existingMeta
                .filter { !it.isDemo && it.id !in currentMediaIds }
                .map { it.id }
            if (staleIds.isNotEmpty()) {
                // SQLite 999 bind-parameter sınırına karşı 500'er parça sil
                staleIds.chunked(500).forEach { chunk ->
                    dao.deleteByIds(chunk)
                    vectorCache.removeAll(chunk)
                }
            }
        }

        val total = candidates.size
        var processed = 0
        var newlyIndexed = 0
        var skipped = 0
        var failed = 0

        _progress.value = IndexingProgress(
            isRunning = true,
            wasPausedByUser = false,
            processed = 0,
            total = total,
            usedNeuralModel = neuralReady
        )

        val batchBuffer = ArrayList<PhotoIndexEntity>(BATCH_SIZE)
        var lastUiEmitMs = 0L

        suspend fun flushBatch() {
            if (batchBuffer.isNotEmpty()) {
                dao.upsertAll(batchBuffer.toList())
                batchBuffer.clear()
            }
        }

        try {
            for (candidate in candidates) {
                coroutineContext.ensureActive()

                val prev = existingById[candidate.id]
                val upToDate = prev != null &&
                    !forceReindexAll &&
                    prev.dateModifiedSeconds == candidate.dateModifiedSeconds &&
                    (!neuralReady || prev.indexedWithNeural)

                if (upToDate) {
                    skipped++
                    processed++
                } else {
                    val outcome = runCatching { analyzeSinglePhoto(candidate, neuralReady) }.getOrNull()
                    if (outcome != null) {
                        val (entity, neuralVec) = outcome
                        batchBuffer.add(entity)
                        if (neuralVec != null) {
                            vectorCache.put(entity.id, neuralVec)
                        }
                        newlyIndexed++
                        if (batchBuffer.size >= BATCH_SIZE) {
                            flushBatch()
                        }
                    } else {
                        failed++
                    }
                    processed++
                }

                val nowMs = System.currentTimeMillis()
                if (nowMs - lastUiEmitMs >= 180L || processed == total) {
                    lastUiEmitMs = nowMs
                    val elapsedSoFarMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    val avgSoFar = if (newlyIndexed > 0) elapsedSoFarMs.toDouble() / newlyIndexed else 0.0
                    _progress.value = _progress.value.copy(
                        processed = processed,
                        newlyIndexed = newlyIndexed,
                        skippedCached = skipped,
                        failedCount = failed,
                        currentFileName = candidate.displayName,
                        avgMsPerPhoto = avgSoFar
                    )
                }
            }

            flushBatch()

            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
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
            // Durdurulduğunda bellekte bekleyen son partiyi de mutlaka veritabanına yaz
            withContext(kotlinx.coroutines.NonCancellable) {
                runCatching { flushBatch() }
            }
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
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

    private fun analyzeSinglePhoto(
        candidate: GalleryPhotoCandidate,
        useNeural: Boolean
    ): Pair<PhotoIndexEntity, FloatArray?>? {
        val bitmap = GalleryScanner.loadFastThumbnailBitmap(context, candidate.contentUri, 256)
            ?: return null
        try {
            val realWidth = if (candidate.width > 0) candidate.width else bitmap.width
            val realHeight = if (candidate.height > 0) candidate.height else bitmap.height

            val visual = VisualFeatureExtractor.extract(bitmap, realWidth, realHeight)
            val timeTags = GalleryScanner.buildTurkishTimeAndSeasonTags(candidate.dateTakenMillis)
            val cleanFileName = candidate.displayName
                .substringBeforeLast('.')
                .replace('_', ' ')
                .replace('-', ' ')

            val neuralVector = if (useNeural) {
                runCatching { neuralEngine.encodeImage(bitmap) }.getOrNull()
            } else {
                null
            }

            val searchable = TurkishTextProcessor.buildSearchableDocument(
                cleanFileName,
                candidate.bucketName,
                visual.dominantColorsTr.joinToString(" "),
                visual.sceneTagsTr.joinToString(" "),
                timeTags.joinToString(" ")
            )

            val entity = PhotoIndexEntity(
                id = candidate.id,
                contentUri = candidate.contentUri.toString(),
                displayName = candidate.displayName,
                bucketName = candidate.bucketName,
                dateTakenMillis = candidate.dateTakenMillis,
                dateModifiedSeconds = candidate.dateModifiedSeconds,
                width = realWidth,
                height = realHeight,
                dominantColorsTr = visual.dominantColorsTr.joinToString(", "),
                sceneTagsTr = visual.sceneTagsTr.joinToString(", "),
                timeAndSeasonTr = timeTags.joinToString(", "),
                searchableText = searchable,
                visualSignature = FloatVectorCodec.encode(visual.visualSignature),
                neuralEmbedding = neuralVector?.let { FloatVectorCodec.encode(it) },
                indexedWithNeural = neuralVector != null,
                indexedAtMillis = System.currentTimeMillis(),
                isDemo = candidate.isDemo
            )
            return entity to neuralVector
        } finally {
            bitmap.recycle()
        }
    }

    companion object {
        private const val BATCH_SIZE = 16
    }
}
