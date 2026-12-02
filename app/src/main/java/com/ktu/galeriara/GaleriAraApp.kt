package com.ktu.galeriara

import android.app.Application
import com.ktu.galeriara.data.db.AppDatabase
import com.ktu.galeriara.indexing.GalleryIndexer
import com.ktu.galeriara.ml.ModelDownloadManager
import com.ktu.galeriara.ml.SigLip2OnnxEngine
import com.ktu.galeriara.search.TurkishSearchEngine

class GaleriAraApp : Application() {

    lateinit var database: AppDatabase
        private set
    lateinit var neuralEngine: SigLip2OnnxEngine
        private set
    lateinit var modelDownloadManager: ModelDownloadManager
        private set
    lateinit var galleryIndexer: GalleryIndexer
        private set
    lateinit var searchEngine: TurkishSearchEngine
        private set

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        neuralEngine = SigLip2OnnxEngine(this)
        modelDownloadManager = ModelDownloadManager(this, neuralEngine)
        galleryIndexer = GalleryIndexer(this, database.photoIndexDao(), neuralEngine)
        searchEngine = TurkishSearchEngine(
            textEmbedder = { prompt -> neuralEngine.encodeText(prompt) }
        )
    }
}
