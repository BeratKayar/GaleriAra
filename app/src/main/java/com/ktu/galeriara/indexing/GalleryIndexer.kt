package com.ktu.galeriara.indexing

import android.content.Context
import com.ktu.galeriara.data.db.FloatVectorCodec
import com.ktu.galeriara.data.db.PhotoIndexDao
import com.ktu.galeriara.data.db.PhotoIndexEntity
import com.ktu.galeriara.ml.SigLip2OnnxEngine
import com.ktu.galeriara.ml.VisualFeatureExtractor
import com.ktu.galeriara.nlp.TurkishTextProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

data class IndexingProgress(
    val isRunning: Boolean = false,
    val processed: Int = 0,
    val total: Int = 0,
    val newlyIndexed: Int = 0,
    val skippedCached: Int = 0,
    val currentFileName: String = "",
    val lastDurationMs: Long = 0L,
    val avgMsPerPhoto: Double = 0.0,
    val usedNeuralModel: Boolean = false
)

/**
 * Fotoğrafları arama öncesinde bir kez analiz edip Room indeksine kaydeden ön-indeksleyici.
 *
 * - Değişmeyen fotoğrafları tekrar işlemez (artımlı / incremental indeksleme).
 * - SigLIP 2 ONNX modeli kuruluysa her fotoğraf için 768-dim çok dilli vektör gömmesi çıkarır.
 * - Her durumda Türkçe renk, sahne, aydınlatma, zaman/mevsim ve EXIF indeksini oluşturur.
 */
class GalleryIndexer(
    private val context: Context,
    private val dao: PhotoIndexDao,
    private val neuralEngine: SigLip2OnnxEngine
) {
    private val _progress = MutableStateFlow(IndexingProgress())
    val progress: StateFlow<IndexingProgress> = _progress.asStateFlow()

    suspend fun indexGallery(
        includeDeviceGallery: Boolean = true,
        includeDemoPhotos: Boolean = false,
        forceReindexAll: Boolean = false
    ): IndexingProgress = withContext(Dispatchers.IO) {
        val startNs = System.nanoTime()
        val neuralReady = neuralEngine.ensureLoaded()

        val candidates = ArrayList<GalleryPhotoCandidate>()
        if (includeDeviceGallery) {
            candidates.addAll(GalleryScanner.scanDeviceGallery(context))
        }
        if (includeDemoPhotos) {
            candidates.addAll(DemoGalleryGenerator.generateOrLoadDemoPhotos(context))
        }

        val existingList = dao.getAll()
        val existingById = existingList.associateBy { it.id }

        // Cihazdan silinen gerçek fotoğrafları temizle (demo fotoğraflara dokunma)
        if (includeDeviceGallery) {
            val currentMediaIds = candidates.filterNot { it.isDemo }.map { it.id }.toSet()
            val staleIds = existingList
                .filter { !it.isDemo && it.id !in currentMediaIds }
                .map { it.id }
            if (staleIds.isNotEmpty()) {
                dao.deleteByIds(staleIds)
            }
        }

        val total = candidates.size
        var processed = 0
        var newlyIndexed = 0
        var skipped = 0

        _progress.value = IndexingProgress(
            isRunning = true,
            processed = 0,
            total = total,
            usedNeuralModel = neuralReady
        )

        val batchBuffer = ArrayList<PhotoIndexEntity>(16)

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
                _progress.value = _progress.value.copy(
                    processed = processed,
                    skippedCached = skipped,
                    currentFileName = candidate.displayName
                )
                continue
            }

            val entity = analyzeSinglePhoto(candidate, neuralReady)
            if (entity != null) {
                batchBuffer.add(entity)
                newlyIndexed++
                if (batchBuffer.size >= 8) {
                    dao.upsertAll(batchBuffer.toList())
                    batchBuffer.clear()
                }
            }

            processed++
            _progress.value = _progress.value.copy(
                processed = processed,
                newlyIndexed = newlyIndexed,
                skippedCached = skipped,
                currentFileName = candidate.displayName
            )
        }

        if (batchBuffer.isNotEmpty()) {
            dao.upsertAll(batchBuffer)
            batchBuffer.clear()
        }

        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        val avgMs = if (newlyIndexed > 0) elapsedMs.toDouble() / newlyIndexed else 0.0

        val finalState = IndexingProgress(
            isRunning = false,
            processed = processed,
            total = total,
            newlyIndexed = newlyIndexed,
            skippedCached = skipped,
            currentFileName = "",
            lastDurationMs = elapsedMs,
            avgMsPerPhoto = avgMs,
            usedNeuralModel = neuralReady
        )
        _progress.value = finalState
        finalState
    }

    private fun analyzeSinglePhoto(
        candidate: GalleryPhotoCandidate,
        useNeural: Boolean
    ): PhotoIndexEntity? {
        val bitmap = GalleryScanner.loadDownsampledBitmap(context, candidate.contentUri) ?: return null
        try {
            val realWidth = if (candidate.width > 0) candidate.width else bitmap.width
            val realHeight = if (candidate.height > 0) candidate.height else bitmap.height

            val visual = VisualFeatureExtractor.extract(bitmap, realWidth, realHeight)
            val timeTags = GalleryScanner.buildTurkishTimeAndSeasonTags(candidate.dateTakenMillis)
            val cameraHint = GalleryScanner.extractExifCameraHint(context, candidate.contentUri)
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
                timeTags.joinToString(" "),
                cameraHint
            )

            return PhotoIndexEntity(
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
        } finally {
            bitmap.recycle()
        }
    }
}
