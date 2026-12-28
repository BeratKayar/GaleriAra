package com.ktu.galeriara.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ktu.galeriara.GaleriAraApp
import com.ktu.galeriara.data.db.AppDatabase
import com.ktu.galeriara.data.db.PhotoHeader
import com.ktu.galeriara.indexing.DemoGalleryGenerator
import com.ktu.galeriara.indexing.GalleryAlbumInfo
import com.ktu.galeriara.indexing.GalleryIndexWorker
import com.ktu.galeriara.indexing.GalleryScanner
import com.ktu.galeriara.indexing.IndexingProgress
import com.ktu.galeriara.ml.ModelDownloadState
import com.ktu.galeriara.search.SearchEngineMode
import com.ktu.galeriara.search.SearchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

data class AlbumCardInfo(
    val name: String,
    val count: Int,
    val coverUri: String?
)

enum class IndexLimitOption(val label: String, val maxCount: Int?) {
    RECENT_300("Son 300", 300),
    RECENT_1000("Son 1.000", 1000),
    ALL("Tümü", null)
}

data class MainUiState(
    val query: String = "",
    val allPhotosCount: Int = 0,
    val neuralIndexedCount: Int = 0,
    val results: List<SearchResult> = emptyList(),
    val browsePhotos: List<PhotoHeader> = emptyList(),
    val indexedAlbums: List<AlbumCardInfo> = emptyList(),
    val browsingAlbum: String? = null,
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
    val statusBanner: String? = null,
    val availableAlbums: List<GalleryAlbumInfo> = emptyList(),
    val selectedAlbum: String? = null,
    val selectedLimit: IndexLimitOption = IndexLimitOption.ALL
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as GaleriAraApp
    private val dao = app.database.photoIndexDao()

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private var cachedHeaders: List<PhotoHeader> = emptyList()
    private var searchJob: Job? = null
    private var downloadJob: Job? = null
    private var indexJob: Job? = null

    init {
        refreshModelAndDbMetrics()

        // Mevcut 768-dim vektörleri güvenli sayfalı okumayla RAM önbelleğine yükle
        viewModelScope.launch {
            app.vectorCache.ensureLoadedFromDb(dao)
            refreshModelAndDbMetrics()
            if (_uiState.value.query.isNotBlank()) {
                executeSearch(_uiState.value.query, recordBenchmark = false, debounceMs = 0L)
            }
        }

        // Yalnızca hafif başlıkları (BLOB'suz) gözlemle -> CursorWindow taşması sıfır!
        viewModelScope.launch {
            dao.observeHeaders().collect { headers ->
                cachedHeaders = headers
                val neuralCount = headers.count { it.indexedWithNeural }
                val albums = buildAlbumCards(headers)
                val activeBrowseAlbum = _uiState.value.browsingAlbum
                val filteredBrowse = if (activeBrowseAlbum == null) {
                    headers.take(1500)
                } else {
                    headers.filter { it.bucketName == activeBrowseAlbum }.take(1500)
                }
                _uiState.update {
                    it.copy(
                        allPhotosCount = headers.size,
                        neuralIndexedCount = neuralCount,
                        browsePhotos = filteredBrowse,
                        indexedAlbums = albums,
                        databaseSizeKb = readDbSizeKb(),
                        activeEngineMode = if (it.isNeuralModelReady && neuralCount > 0) {
                            SearchEngineMode.SIGLIP2_NEURAL
                        } else {
                            SearchEngineMode.TURKISH_PREINDEX
                        }
                    )
                }
                // İndeksleme aktifken her 16 fotoğrafta bir aramayı yeniden tetikleme (akıcılık için)
                if (!_uiState.value.indexing.isRunning) {
                    executeSearch(_uiState.value.query, recordBenchmark = false, debounceMs = 0L)
                }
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
        if (granted) {
            refreshDeviceAlbums()
        }
    }

    fun refreshDeviceAlbums() {
        viewModelScope.launch(Dispatchers.IO) {
            val albums = GalleryScanner.scanAlbums(app).take(12)
            _uiState.update { it.copy(availableAlbums = albums) }
        }
    }

    fun onSelectAlbum(album: String?) {
        _uiState.update { it.copy(selectedAlbum = album) }
    }

    fun onOpenAlbum(album: String?) {
        val filtered = if (album == null) {
            cachedHeaders.take(1500)
        } else {
            cachedHeaders.filter { it.bucketName == album }.take(1500)
        }
        _uiState.update {
            it.copy(
                browsingAlbum = album,
                browsePhotos = filtered
            )
        }
    }

    private fun buildAlbumCards(headers: List<PhotoHeader>): List<AlbumCardInfo> {
        if (headers.isEmpty()) return emptyList()
        val map = LinkedHashMap<String, Pair<Int, String>>()
        for (h in headers) {
            val name = h.bucketName.ifBlank { "Galeri" }
            val prev = map[name]
            if (prev == null) {
                map[name] = 1 to h.contentUri
            } else {
                map[name] = (prev.first + 1) to prev.second
            }
        }
        return map.entries
            .map { (name, pair) -> AlbumCardInfo(name = name, count = pair.first, coverUri = pair.second) }
            .sortedByDescending { it.count }
    }

    fun onSelectLimit(limit: IndexLimitOption) {
        _uiState.update { it.copy(selectedLimit = limit) }
    }

    fun onQueryChanged(newQuery: String) {
        _uiState.update { it.copy(query = newQuery) }
        val trimmed = newQuery.trim()
        executeSearch(
            query = newQuery,
            recordBenchmark = trimmed.length >= 2,
            debounceMs = if (trimmed.isEmpty()) 0L else 240L
        )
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

    fun removeSearchHistoryItem(query: String) {
        _uiState.update { state ->
            state.copy(benchmarkLogs = state.benchmarkLogs.filterNot { it.query == query })
        }
    }

    fun clearSearchHistory() {
        _uiState.update { it.copy(benchmarkLogs = emptyList()) }
    }

    private fun executeSearch(query: String, recordBenchmark: Boolean, debounceMs: Long) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            // Önbellek henüz yüklenmediyse tamamlanmasını bekle
            app.vectorCache.ensureLoadedFromDb(dao)

            val snapshotHeaders = cachedHeaders
            val vectorSnapshot = app.vectorCache.snapshot()
            val response = withContext(Dispatchers.Default) {
                app.searchEngine.search(
                    rawQuery = query,
                    indexedPhotos = snapshotHeaders,
                    neuralVectors = vectorSnapshot
                )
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
        val album = _uiState.value.selectedAlbum
        val limit = _uiState.value.selectedLimit.maxCount

        indexJob = viewModelScope.launch {
            try {
                val summary = app.galleryIndexer.indexGallery(
                    includeDeviceGallery = true,
                    includeDemoPhotos = false,
                    forceReindexAll = forceReindex,
                    albumFilter = album,
                    maxCount = limit
                )
                refreshModelAndDbMetrics()
                executeSearch(_uiState.value.query, recordBenchmark = false, debounceMs = 0L)
                val msg = if (summary.total == 0) {
                    "Seçili kapsamda fotoğraf bulunamadı."
                } else {
                    "Ön-indeksleme bitti: ${summary.newlyIndexed} yeni, ${summary.skippedCached} önbellekten atlandı (${summary.lastDurationMs / 1000.0} sn)."
                }
                _uiState.update { it.copy(statusBanner = msg) }
            } catch (_: CancellationException) {
                refreshModelAndDbMetrics()
                executeSearch(_uiState.value.query, recordBenchmark = false, debounceMs = 0L)
                val p = _uiState.value.indexing
                _uiState.update {
                    it.copy(
                        statusBanner = "İndeksleme duraklatıldı (${p.newlyIndexed} yeni fotoğraf kaydedildi). İstediğin zaman kaldığın yerden devam edebilirsin."
                    )
                }
            }
        }
    }

    fun stopIndexing() {
        indexJob?.cancel()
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
            executeSearch(_uiState.value.query, recordBenchmark = false, debounceMs = 0L)
            _uiState.update {
                it.copy(
                    statusBanner = "12 örnek demo fotoğraf analiz edilip indekslendi (${summary.lastDurationMs} ms)."
                )
            }
        }
    }

    fun clearDemoGallery() {
        viewModelScope.launch(Dispatchers.IO) {
            val demoIds = cachedHeaders.filter { it.isDemo }.map { it.id }
            dao.deleteDemoPhotos()
            app.vectorCache.removeAll(demoIds)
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
                    it.copy(statusBanner = "SigLIP 2 modeli hazır! Seçili kapsam için nöral indeksleme başlatılıyor...")
                }
                indexDeviceGallery(forceReindex = false)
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
                    SearchEngineMode.SIGLIP2_NEURAL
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
