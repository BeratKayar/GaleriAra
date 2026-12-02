package com.ktu.galeriara.ml

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

data class ModelDownloadState(
    val isDownloading: Boolean = false,
    val currentFileLabel: String = "",
    val progressFraction: Float = 0f,
    val downloadedMb: Float = 0f,
    val totalMb: Float = 0f,
    val errorMessage: String? = null
)

/**
 * HuggingFace `onnx-community/siglip2-base-patch16-224-ONNX` deposundan
 * INT8 nicelemeli çok dilli (Türkçe destekli) ONNX model dosyalarını indirir.
 */
class ModelDownloadManager(
    context: Context,
    private val engine: SigLip2OnnxEngine
) {
    private val modelDir = File(context.filesDir, "models/siglip2")

    private val _state = MutableStateFlow(ModelDownloadState())
    val state: StateFlow<ModelDownloadState> = _state.asStateFlow()

    private data class RemoteArtifact(
        val label: String,
        val url: String,
        val targetFile: File
    )

    private fun artifacts(): List<RemoteArtifact> = listOf(
        RemoteArtifact(
            label = "Türkçe/Çok Dilli Tokenizer (tokenizer.json)",
            url = "$BASE_URL/tokenizer.json",
            targetFile = engine.tokenizerFile
        ),
        RemoteArtifact(
            label = "SigLIP 2 Görsel Kodlayıcı (INT8 ONNX)",
            url = "$BASE_URL/onnx/vision_model_int8.onnx",
            targetFile = engine.visionModelFile
        ),
        RemoteArtifact(
            label = "SigLIP 2 Metin Kodlayıcı (INT8 ONNX)",
            url = "$BASE_URL/onnx/text_model_int8.onnx",
            targetFile = engine.textModelFile
        )
    )

    suspend fun downloadAll(): Boolean = withContext(Dispatchers.IO) {
        if (!modelDir.exists()) modelDir.mkdirs()
        _state.value = ModelDownloadState(
            isDownloading = true,
            currentFileLabel = "Bağlantı kuruluyor...",
            progressFraction = 0f
        )

        try {
            val list = artifacts()
            list.forEachIndexed { index, artifact ->
                coroutineContext.ensureActive()
                if (artifact.targetFile.exists() && artifact.targetFile.length() > 10_000L) {
                    return@forEachIndexed
                }
                downloadSingle(artifact, index, list.size)
            }
            val loaded = engine.ensureLoaded()
            _state.value = ModelDownloadState(
                isDownloading = false,
                progressFraction = if (loaded) 1f else 0f,
                errorMessage = if (loaded) null else "Model dosyaları doğrulandı ancak ONNX oturumu başlatılamadı."
            )
            loaded
        } catch (ce: CancellationException) {
            _state.value = ModelDownloadState(
                isDownloading = false,
                errorMessage = "İndirme iptal edildi."
            )
            throw ce
        } catch (t: Throwable) {
            _state.value = ModelDownloadState(
                isDownloading = false,
                errorMessage = "İndirme hatası: ${t.localizedMessage ?: t.javaClass.simpleName}"
            )
            false
        }
    }

    private suspend fun downloadSingle(artifact: RemoteArtifact, index: Int, totalFiles: Int) {
        val tempFile = File(artifact.targetFile.parentFile, "${artifact.targetFile.name}.part")
        val connection = (URL(artifact.url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", "GaleriAra-Android/1.0")
        }

        try {
            val code = connection.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code (${artifact.label})")
            }
            val totalBytes = connection.contentLengthLong.coerceAtLeast(-1L)
            var downloaded = 0L
            val buffer = ByteArray(64 * 1024)

            connection.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read

                        val fileFraction = if (totalBytes > 0) {
                            (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0.5f
                        }
                        val overall = (index + fileFraction) / totalFiles.toFloat()
                        _state.value = ModelDownloadState(
                            isDownloading = true,
                            currentFileLabel = "${index + 1}/$totalFiles • ${artifact.label}",
                            progressFraction = overall.coerceIn(0f, 1f),
                            downloadedMb = downloaded / (1024f * 1024f),
                            totalMb = if (totalBytes > 0) totalBytes / (1024f * 1024f) else 0f
                        )
                    }
                }
            }

            if (artifact.targetFile.exists()) artifact.targetFile.delete()
            if (!tempFile.renameTo(artifact.targetFile)) {
                tempFile.copyTo(artifact.targetFile, overwrite = true)
                tempFile.delete()
            }
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        private const val BASE_URL =
            "https://huggingface.co/onnx-community/siglip2-base-patch16-224-ONNX/resolve/main"
    }
}
