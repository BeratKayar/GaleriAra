package com.ktu.galeriara.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ktu.galeriara.GaleriAraApp
import com.ktu.galeriara.data.db.AppDatabase
import com.ktu.galeriara.data.db.PhotoIndexEntity
import com.ktu.galeriara.indexing.DemoGalleryGenerator
import com.ktu.galeriara.indexing.GalleryIndexWorker
import com.ktu.galeriara.indexing.IndexingProgress
import com.ktu.galeriara.ml.ModelDownloadState
import com.ktu.galeriara.search.SearchEngineMode
import com.ktu.galeriara.search.SearchResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SearchBenchmarkLog(
    val query: String,
    val resultCount: Int,
    val latencyMs: Double,
    val modeLabel: String
)

data class MainUiState(
    val query: String = "",
    val allPhotosCount: Int = 0,
    val neuralIndexedCount: Int = 0,
    val results: List<SearchResult> = emptyList(),
    val lastLatencyMs: Double = 0.0,
    val activeEngineMode: SearchEngineMode = SearchEngineMode.TURKISH_PREINDEX,
    val indexing: IndexingProgress = IndexingProgress(),
    val modelDownload: ModelDownloadState = ModelDownloadState(),
    val isNeuralModelReady: Boolean = false,
    val modelDiskSizeMb: Float = 0f,
    val databaseSizeKb: Float = 0f,
    val hasGalleryPermission: Boolean = false,
    val selectedResult: SearchResult? = null,
    val benchmarkLogs: List<SearchBenchmarkLog> = emptyList(),
    val statusBanner: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as GaleriAraApp
    private val dao = app.database.photoIndexDao()

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var cachedPhotos: List<PhotoIndexEntity> = emptyList()
    private var searchJob: Job? = null
    private var downloadJob: Job? = null
    private var indexJob: Job? = null

    init {
        refreshModelAndDbMetrics()

        viewModelScope.launch {
            dao.observeAll().collect { photos ->
                cachedPhotos = photos
                val neuralCount = photos.count { it.indexedWithNeural }
                _uiState.update {
                    it.copy(
                        allPhotosCount = photos.size,
                        neuralIndexedCount = neuralCount,
                        databaseSizeKb = readDbSizeKb()
                    )
                }
                executeSearch(_uiState.value.query, recordBenchmark = false)
            }
        }

        viewModelScope.launch {
            app.galleryIndexer.progress.collect { prog ->
                _uiState.update { it.copy(indexing = prog) }
            }
        }

        viewModelScope.launch {
            app.modelDownloadManager.state.collect { dl ->
                _uiState.update { it.copy(modelDownload = dl) }
                if (!dl.isDownloading) {
                    refreshModelAndDbMetrics()
                }
            }
        }
    }

    fun onPermissionChanged(granted: Boolean) {
        _uiState.update { it.copy(hasGalleryPermission = granted) }
    }

    fun onQueryChanged(newQuery: String) {
        _uiState.update { it.copy(query = newQuery) }
        executeSearch(newQuery, recordBenchmark = newQuery.trim().length >= 2)
    }

    fun clearQuery() {
        onQueryChanged("")
    }

    fun selectResult(result: SearchResult?) {
        _uiState.update { it.copy(selectedResult = result) }
    }

    fun dismissBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    private fun executeSearch(query: String, recordBenchmark: Boolean) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val snapshot = cachedPhotos
            val response = withContext(Dispatchers.Default) {
                app.searchEngine.search(query, snapshot)
            }
            _uiState.update { state ->
                val updatedLogs = if (recordBenchmark && response.query.isNotEmpty()) {
                    val entry = SearchBenchmarkLog(
                        query = response.query,
                        resultCount = response.results.size,
                        latencyMs = response.latencyMs,
                        modeLabel = response.engineMode.labelTr
                    )
                    (listOf(entry) + state.benchmarkLogs.filterNot { it.query == entry.query }).take(10)
                } else {
                    state.benchmarkLogs
                }

                state.copy(
                    results = response.results,
                    lastLatencyMs = response.latencyMs,
                    activeEngineMode = response.engineMode,
                    benchmarkLogs = updatedLogs
                )
            }
        }
    }

    fun indexDeviceGallery(forceReindex: Boolean = false) {
        if (indexJob?.isActive == true) return
        indexJob = viewModelScope.launch {
            val summary = app.galleryIndexer.indexGallery(
                includeDeviceGallery = true,
                includeDemoPhotos = false,
                forceReindexAll = forceReindex
            )
            refreshModelAndDbMetrics()
            val msg = if (summary.total == 0) {
                "Cihaz galerisinde fotoğraf bulunamadı. Test için Demo Galeri yükleyebilirsiniz."
            } else {
                "Ön-indeksleme tamamlandı: ${summary.newlyIndexed} yeni, ${summary.skippedCached} önbellekten (${summary.lastDurationMs} ms)."
            }
            _uiState.update { it.copy(statusBanner = msg) }
        }
    }

    fun scheduleBackgroundIndexing() {
        GalleryIndexWorker.enqueueOneTime(app)
        _uiState.update {
            it.copy(statusBanner = "Arka plan artımlı ön-indeksleme görevi (WorkManager) sıraya alındı.")
        }
    }

    fun loadAndIndexDemoGallery() {
        if (indexJob?.isActive == true) return
        indexJob = viewModelScope.launch {
            val summary = app.galleryIndexer.indexGallery(
                includeDeviceGallery = false,
                includeDemoPhotos = true,
                forceReindexAll = false
            )
            refreshModelAndDbMetrics()
            _uiState.update {
                it.copy(
                    statusBanner = "12 örnek demo fotoğraf önceden analiz edilip indekslendi (${summary.lastDurationMs} ms)."
                )
            }
        }
    }

    fun clearDemoGallery() {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteDemoPhotos()
            DemoGalleryGenerator.clearDemoFiles(app)
            withContext(Dispatchers.Main) {
                refreshModelAndDbMetrics()
                _uiState.update { it.copy(statusBanner = "Demo fotoğrafları indeksten kaldırıldı.") }
            }
        }
    }

    fun startNeuralModelDownload() {
        if (downloadJob?.isActive == true) return
        downloadJob = viewModelScope.launch {
            val ok = app.modelDownloadManager.downloadAll()
            refreshModelAndDbMetrics()
            if (ok) {
                _uiState.update {
                    it.copy(statusBanner = "SigLIP 2 Türkçe/Çok Dilli ONNX modeli hazır! Nöral indeksleme başlatılıyor...")
                }
                val hasDemo = cachedPhotos.any { it.isDemo }
                val hasDevice = cachedPhotos.any { !it.isDemo }
                app.galleryIndexer.indexGallery(
                    includeDeviceGallery = hasDevice || _uiState.value.hasGalleryPermission,
                    includeDemoPhotos = hasDemo,
                    forceReindexAll = true
                )
                refreshModelAndDbMetrics()
            }
        }
    }

    fun cancelNeuralModelDownload() {
        downloadJob?.cancel()
    }

    fun deleteNeuralModel() {
        viewModelScope.launch(Dispatchers.IO) {
            app.neuralEngine.deleteModels()
            withContext(Dispatchers.Main) {
                refreshModelAndDbMetrics()
                _uiState.update {
                    it.copy(statusBanner = "SigLIP 2 ONNX model dosyaları cihazdan silindi.")
                }
            }
        }
    }

    private fun refreshModelAndDbMetrics() {
        val ready = app.neuralEngine.areFilesDownloaded()
        val modelMb = app.neuralEngine.totalModelBytesOnDisk() / (1024f * 1024f)
        _uiState.update {
            it.copy(
                isNeuralModelReady = ready,
                modelDiskSizeMb = modelMb,
                databaseSizeKb = readDbSizeKb(),
                activeEngineMode = if (ready && it.neuralIndexedCount > 0) {
                    SearchEngineMode.HYBRID_SIGLIP2
                } else {
                    SearchEngineMode.TURKISH_PREINDEX
                }
            )
        }
    }

    private fun readDbSizeKb(): Float {
        val dbFile = app.getDatabasePath(AppDatabase.DB_NAME)
        val walFile = app.getDatabasePath("${AppDatabase.DB_NAME}-wal")
        val total = (if (dbFile.exists()) dbFile.length() else 0L) +
            (if (walFile.exists()) walFile.length() else 0L)
        return total / 1024f
    }
}
