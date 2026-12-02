package com.ktu.galeriara.ml

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.ktu.galeriara.data.db.FloatVectorCodec
import com.ktu.galeriara.nlp.TurkishToVisualEnglish
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer

/**
 * Cihaz içi SigLIP 2 (Türkçe dahil çok dilli) ONNX Runtime çıkarım motoru.
 *
 * - 4'lü toplu görsel çıkarım (`encodeImageBatch`) ile yüksek hızda ön-indeksleme yapar.
 * - Arama anında Türkçe istemi görsel-İngilizce şablon köprüsünden geçirip kodlayarak
 *   SigLIP 2'deki "Türkçe metin ekran görüntüsü" sapmasını ortadan kaldırır.
 * - Ayrıca bir kez hesaplanan negatif ekran-görüntüsü/metin/logo vektörüyle
 *   görsel aramalarda alakasız ekran görüntülerini temizler.
 */
class SigLip2OnnxEngine(context: Context) {

    private val modelDir = File(context.filesDir, "models/siglip2")

    @Volatile
    private var env: OrtEnvironment? = null

    @Volatile
    private var visionSession: OrtSession? = null

    @Volatile
    private var textSession: OrtSession? = null

    @Volatile
    private var tokenizer: SentencePieceTokenizer? = null

    @Volatile
    private var batchSupported: Boolean = true

    @Volatile
    private var cachedUiTextNegativeVec: FloatArray? = null

    private val pixelBuffer = IntArray(IMAGE_SIZE * IMAGE_SIZE)

    val visionModelFile: File get() = File(modelDir, VISION_FILE_NAME)
    val textModelFile: File get() = File(modelDir, TEXT_FILE_NAME)
    val tokenizerFile: File get() = File(modelDir, TOKENIZER_FILE_NAME)

    fun areFilesDownloaded(): Boolean {
        return visionModelFile.exists() && visionModelFile.length() > 1_000_000L &&
            textModelFile.exists() && textModelFile.length() > 1_000_000L &&
            tokenizerFile.exists() && tokenizerFile.length() > 10_000L
    }

    fun totalModelBytesOnDisk(): Long {
        if (!modelDir.exists()) return 0L
        return modelDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    private fun buildSessionOptions(threads: Int): OrtSession.SessionOptions {
        return OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(threads)
            setInterOpNumThreads(1)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            runCatching { addXnnpack(mapOf("intra_op_num_threads" to threads.toString())) }
        }
    }

    @Synchronized
    fun ensureVisionLoaded(): Boolean {
        if (visionSession != null) return true
        if (!areFilesDownloaded()) return false
        return try {
            val ortEnv = env ?: OrtEnvironment.getEnvironment().also { env = it }
            val cores = Runtime.getRuntime().availableProcessors()
            val threads = (cores - 2).coerceIn(4, 6)
            visionSession = ortEnv.createSession(
                visionModelFile.absolutePath,
                buildSessionOptions(threads)
            )
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load vision session", t)
            runCatching { visionSession?.close() }
            visionSession = null
            false
        }
    }

    @Synchronized
    fun ensureTextLoaded(): Boolean {
        if (textSession != null && tokenizer != null) return true
        if (!areFilesDownloaded()) return false
        return try {
            val ortEnv = env ?: OrtEnvironment.getEnvironment().also { env = it }
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
            if (tokenizer == null) {
                tokenizer = SentencePieceTokenizer.loadFromFile(tokenizerFile)
            }
            if (textSession == null) {
                textSession = ortEnv.createSession(
                    textModelFile.absolutePath,
                    buildSessionOptions(threads)
                )
            }
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to load text session", t)
            runCatching { textSession?.close() }
            textSession = null
            false
        }
    }

    fun ensureLoaded(): Boolean = ensureVisionLoaded()

    @Synchronized
    fun encodeImageBatch(bitmaps: List<Bitmap>): List<FloatArray?> {
        if (bitmaps.isEmpty()) return emptyList()
        if (!ensureVisionLoaded()) return List(bitmaps.size) { null }
        if (bitmaps.size == 1 || !batchSupported) {
            return bitmaps.map { runCatching { encodeImageSingle(it) }.getOrNull() }
        }

        return try {
            val ortEnv = env ?: return List(bitmaps.size) { null }
            val session = visionSession ?: return List(bitmaps.size) { null }
            val batchSize = bitmaps.size
            val singleFloats = 3 * IMAGE_SIZE * IMAGE_SIZE
            val batchBuffer = FloatArray(batchSize * singleFloats)

            for (b in 0 until batchSize) {
                fillChwFloatBuffer(bitmaps[b], batchBuffer, b * singleFloats)
            }

            val inputName = session.inputNames.firstOrNull { it.contains("pixel") }
                ?: session.inputNames.first()
            val shape = longArrayOf(batchSize.toLong(), 3L, IMAGE_SIZE.toLong(), IMAGE_SIZE.toLong())

            OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(batchBuffer), shape).use { inputTensor ->
                session.run(mapOf(inputName to inputTensor)).use { result ->
                    val rows = extractBatchEmbeddings(result, batchSize)
                    if (rows != null && rows.size == batchSize) {
                        rows.map { FloatVectorCodec.l2Normalize(it) }
                    } else {
                        batchSupported = false
                        bitmaps.map { runCatching { encodeImageSingle(it) }.getOrNull() }
                    }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Batch vision inference fell back to single mode: ${t.message}")
            batchSupported = false
            bitmaps.map { runCatching { encodeImageSingle(it) }.getOrNull() }
        }
    }

    @Synchronized
    fun encodeImage(bitmap: Bitmap): FloatArray? {
        if (!ensureVisionLoaded()) return null
        return runCatching { encodeImageSingle(bitmap) }.getOrNull()
    }

    private fun encodeImageSingle(bitmap: Bitmap): FloatArray? {
        val ortEnv = env ?: return null
        val session = visionSession ?: return null
        val singleBuffer = FloatArray(3 * IMAGE_SIZE * IMAGE_SIZE)
        fillChwFloatBuffer(bitmap, singleBuffer, 0)

        val inputName = session.inputNames.firstOrNull { it.contains("pixel") }
            ?: session.inputNames.first()
        val shape = longArrayOf(1L, 3L, IMAGE_SIZE.toLong(), IMAGE_SIZE.toLong())

        OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(singleBuffer), shape).use { inputTensor ->
            session.run(mapOf(inputName to inputTensor)).use { result ->
                val raw = extractBatchEmbeddings(result, 1)?.firstOrNull() ?: return null
                return FloatVectorCodec.l2Normalize(raw)
            }
        }
    }

    private fun fillChwFloatBuffer(bitmap: Bitmap, target: FloatArray, offset: Int) {
        val prepared = centerCropAndResize(bitmap, IMAGE_SIZE)
        prepared.getPixels(pixelBuffer, 0, IMAGE_SIZE, 0, 0, IMAGE_SIZE, IMAGE_SIZE)
        if (prepared !== bitmap) prepared.recycle()

        val planeSize = IMAGE_SIZE * IMAGE_SIZE
        val invHalf = 1f / 127.5f
        for (i in 0 until planeSize) {
            val px = pixelBuffer[i]
            target[offset + i] = ((px shr 16) and 0xFF) * invHalf - 1.0f
            target[offset + planeSize + i] = ((px shr 8) and 0xFF) * invHalf - 1.0f
            target[offset + 2 * planeSize + i] = (px and 0xFF) * invHalf - 1.0f
        }
    }

    /**
     * Türkçe istemi görsel kavram şablonlarına dönüştürüp ortalama L2-normalize vektör üretir.
     */
    @Synchronized
    fun encodeText(turkishPrompt: String): FloatArray? {
        if (!ensureTextLoaded()) return null
        val plan = TurkishToVisualEnglish.buildPromptPlan(turkishPrompt)
        if (plan.positivePrompts.isEmpty()) return null
        Log.d(TAG, "Prompt '$turkishPrompt' -> ${plan.positivePrompts} (doc=${plan.isDocumentOrTextQuery})")
        return encodePromptEnsemble(plan.positivePrompts)
    }

    /**
     * Ekran görüntüsü / metin sayfası / sohbet / logo tespiti için tek seferlik önbelleklenen
     * negatif referans vektörü (görsel aramalarda alakasız metin görsellerini bastırmak için).
     */
    @Synchronized
    fun getUiTextNegativeEmbedding(): FloatArray? {
        cachedUiTextNegativeVec?.let { return it }
        if (!ensureTextLoaded()) return null
        val vec = encodePromptEnsemble(
            listOf(
                "a smartphone screenshot of text messages, chat, app interface, or web page",
                "a document page, printed text, emblem logo, or identity card with words"
            )
        )
        cachedUiTextNegativeVec = vec
        return vec
    }

    private fun encodePromptEnsemble(prompts: List<String>): FloatArray? {
        val vectors = prompts.mapNotNull { runCatching { encodeSingleText(it) }.getOrNull() }
        if (vectors.isEmpty()) return null
        if (vectors.size == 1) return vectors.first()

        val dim = vectors.first().size
        val avg = FloatArray(dim)
        for (v in vectors) {
            for (i in 0 until dim) avg[i] += v[i]
        }
        return FloatVectorCodec.l2Normalize(avg)
    }

    private fun encodeSingleText(prompt: String): FloatArray? {
        val ortEnv = env ?: return null
        val session = textSession ?: return null
        val tok = tokenizer ?: return null

        val tokenIds = tok.encode(prompt, SentencePieceTokenizer.DEFAULT_MAX_LENGTH)
        val inputName = session.inputNames.firstOrNull { it.contains("input_ids") }
            ?: session.inputNames.first()

        val shape = longArrayOf(1L, tokenIds.size.toLong())
        OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(tokenIds), shape).use { inputTensor ->
            val inputs = HashMap<String, OnnxTensor>()
            inputs[inputName] = inputTensor

            val maskName = session.inputNames.firstOrNull { it.contains("attention_mask") }
            var maskTensor: OnnxTensor? = null
            if (maskName != null) {
                val mask = LongArray(tokenIds.size) { idx -> if (tokenIds[idx] == 0L) 0L else 1L }
                maskTensor = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(mask), shape)
                inputs[maskName] = maskTensor
            }

            try {
                session.run(inputs).use { result ->
                    val raw = extractBatchEmbeddings(result, 1)?.firstOrNull() ?: return null
                    return FloatVectorCodec.l2Normalize(raw)
                }
            } finally {
                maskTensor?.close()
            }
        }
    }

    private fun extractBatchEmbeddings(result: OrtSession.Result, expectedBatch: Int): List<FloatArray>? {
        val preferred = listOf("pooler_output", "image_embeds", "text_embeds")
        for (name in preferred) {
            val opt = result.get(name)
            if (opt.isPresent) {
                val rows = to2DFloatRows(opt.get().value, expectedBatch)
                if (rows != null) return rows
            }
        }
        for (i in result.size() - 1 downTo 0) {
            val rows = to2DFloatRows(result[i].value, expectedBatch)
            if (rows != null && rows.first().size >= 128) return rows
        }
        return null
    }

    private fun to2DFloatRows(value: Any?, expectedBatch: Int): List<FloatArray>? {
        return when (value) {
            is FloatArray -> if (expectedBatch == 1) listOf(value) else null
            is Array<*> -> {
                if (value.isEmpty()) return null
                val first = value[0]
                if (first is FloatArray) {
                    val out = ArrayList<FloatArray>(value.size)
                    for (item in value) {
                        val row = item as? FloatArray ?: return null
                        out.add(row)
                    }
                    out
                } else {
                    null
                }
            }
            else -> null
        }
    }

    private fun centerCropAndResize(src: Bitmap, targetSize: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w == targetSize && h == targetSize) return src
        val side = minOf(w, h)
        val x = (w - side) / 2
        val y = (h - side) / 2
        val cropped = if (w == h) src else Bitmap.createBitmap(src, x, y, side, side)
        if (side == targetSize) return cropped
        val scaled = Bitmap.createScaledBitmap(cropped, targetSize, targetSize, true)
        if (cropped !== src) cropped.recycle()
        return scaled
    }

    @Synchronized
    fun close() {
        runCatching { visionSession?.close() }
        runCatching { textSession?.close() }
        visionSession = null
        textSession = null
        tokenizer = null
        cachedUiTextNegativeVec = null
    }

    @Synchronized
    fun deleteModels() {
        close()
        modelDir.deleteRecursively()
    }

    companion object {
        private const val TAG = "GaleriAra.SigLIP2"
        const val IMAGE_SIZE = 224
        const val VISION_FILE_NAME = "vision_model_int8.onnx"
        const val TEXT_FILE_NAME = "text_model_int8.onnx"
        const val TOKENIZER_FILE_NAME = "tokenizer.json"
    }
}
