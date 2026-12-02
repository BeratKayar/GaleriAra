package com.ktu.galeriara.ml

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import com.ktu.galeriara.data.db.FloatVectorCodec
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer

/**
 * Cihaz içi SigLIP 2 (Türkçe dahil çok dilli) ONNX Runtime çıkarım motoru.
 *
 * - Vision ve Text oturumlarını ayrı ayrı tembel (lazy) yükler: indeksleme sırasında 283 MB'lık
 *   text modeli RAM'e boşuna yüklenmez; XNNPACK hızlandırması ve yeniden kullanılabilir tamponlarla
 *   yüksek hızda ve düşük bellek baskısıyla çalışır.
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

    // İndeksleme sırasında her fotoğrafta yeniden tahsisat yapmamak için tekrar kullanılan tamponlar
    private val pixelBuffer = IntArray(IMAGE_SIZE * IMAGE_SIZE)
    private val floatInputBuffer = FloatArray(3 * IMAGE_SIZE * IMAGE_SIZE)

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
            // ARM cihazlarda XNNPACK donanım hızlandırmasını dene; desteklenmezse güvenle CPU'ya düş
            runCatching { addXnnpack(mapOf("intra_op_num_threads" to threads.toString())) }
        }
    }

    @Synchronized
    fun ensureVisionLoaded(): Boolean {
        if (visionSession != null) return true
        if (!areFilesDownloaded()) return false
        return try {
            val ortEnv = env ?: OrtEnvironment.getEnvironment().also { env = it }
            val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
            visionSession = ortEnv.createSession(
                visionModelFile.absolutePath,
                buildSessionOptions(threads)
            )
            true
        } catch (_: Throwable) {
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
        } catch (_: Throwable) {
            runCatching { textSession?.close() }
            textSession = null
            false
        }
    }

    fun ensureLoaded(): Boolean = ensureVisionLoaded()

    /**
     * Fotoğrafı 224x224 RGB [-1, 1] tensörüne dönüştürür ve L2-normalize 768-dim vektör döndürür.
     */
    @Synchronized
    fun encodeImage(bitmap: Bitmap): FloatArray? {
        if (!ensureVisionLoaded()) return null
        val ortEnv = env ?: return null
        val session = visionSession ?: return null

        val prepared = centerCropAndResize(bitmap, IMAGE_SIZE)
        prepared.getPixels(pixelBuffer, 0, IMAGE_SIZE, 0, 0, IMAGE_SIZE, IMAGE_SIZE)
        if (prepared !== bitmap) prepared.recycle()

        val planeSize = IMAGE_SIZE * IMAGE_SIZE
        val invHalf = 1f / 127.5f
        for (i in 0 until planeSize) {
            val px = pixelBuffer[i]
            floatInputBuffer[i] = ((px shr 16) and 0xFF) * invHalf - 1.0f
            floatInputBuffer[planeSize + i] = ((px shr 8) and 0xFF) * invHalf - 1.0f
            floatInputBuffer[2 * planeSize + i] = (px and 0xFF) * invHalf - 1.0f
        }

        val inputName = session.inputNames.firstOrNull { it.contains("pixel") }
            ?: session.inputNames.first()

        val shape = longArrayOf(1L, 3L, IMAGE_SIZE.toLong(), IMAGE_SIZE.toLong())
        OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(floatInputBuffer), shape).use { inputTensor ->
            session.run(mapOf(inputName to inputTensor)).use { result ->
                val rawEmbedding = extractEmbedding(result) ?: return null
                return FloatVectorCodec.l2Normalize(rawEmbedding)
            }
        }
    }

    /**
     * Türkçe doğal dil istemini ortak 768-dim gömme uzayına dönüştürür.
     */
    @Synchronized
    fun encodeText(turkishPrompt: String): FloatArray? {
        if (!ensureTextLoaded()) return null
        val ortEnv = env ?: return null
        val session = textSession ?: return null
        val tok = tokenizer ?: return null

        val tokenIds = tok.encode(turkishPrompt, SentencePieceTokenizer.DEFAULT_MAX_LENGTH)
        val inputName = session.inputNames.firstOrNull { it.contains("input_ids") }
            ?: session.inputNames.first()

        val shape = longArrayOf(1L, tokenIds.size.toLong())
        OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(tokenIds), shape).use { inputTensor ->
            val inputs = HashMap<String, OnnxTensor>()
            inputs[inputName] = inputTensor

            val maskName = session.inputNames.firstOrNull { it.contains("attention_mask") }
            var maskTensor: OnnxTensor? = null
            if (maskName != null) {
                val mask = LongArray(tokenIds.size) { idx -> if (tokenIds[idx] == 1L) 0L else 1L }
                maskTensor = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(mask), shape)
                inputs[maskName] = maskTensor
            }

            try {
                session.run(inputs).use { result ->
                    val rawEmbedding = extractEmbedding(result) ?: return null
                    return FloatVectorCodec.l2Normalize(rawEmbedding)
                }
            } finally {
                maskTensor?.close()
            }
        }
    }

    private fun extractEmbedding(result: OrtSession.Result): FloatArray? {
        val preferred = listOf("pooler_output", "image_embeds", "text_embeds")
        for (name in preferred) {
            val opt = result.get(name)
            if (opt.isPresent) {
                val extracted = flattenTo1D(opt.get().value)
                if (extracted != null) return extracted
            }
        }
        for (i in result.size() - 1 downTo 0) {
            val extracted = flattenTo1D(result[i].value)
            if (extracted != null && extracted.size >= 128) return extracted
        }
        return null
    }

    private fun flattenTo1D(value: Any?): FloatArray? {
        return when (value) {
            is FloatArray -> value
            is Array<*> -> {
                val first = value.firstOrNull()
                when (first) {
                    is FloatArray -> first
                    is Array<*> -> (first.firstOrNull() as? FloatArray)
                    else -> null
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
    }

    @Synchronized
    fun deleteModels() {
        close()
        modelDir.deleteRecursively()
    }

    companion object {
        const val IMAGE_SIZE = 224
        const val VISION_FILE_NAME = "vision_model_int8.onnx"
        const val TEXT_FILE_NAME = "text_model_int8.onnx"
        const val TOKENIZER_FILE_NAME = "tokenizer.json"
    }
}
