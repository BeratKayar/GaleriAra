package com.ktu.galeriara.indexing

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.ktu.galeriara.GaleriAraApp

/**
 * Arka planda artımlı galeri ön-indeksleme görevini yürüten WorkManager işçisi.
 */
class GalleryIndexWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return runCatching {
            val app = applicationContext as GaleriAraApp
            app.galleryIndexer.indexGallery(
                includeDeviceGallery = true,
                includeDemoPhotos = false,
                forceReindexAll = false
            )
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "galeri_ara_background_preindex"

        fun enqueueOneTime(context: Context) {
            val request = OneTimeWorkRequestBuilder<GalleryIndexWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.KEEP,
                request
            )
        }
    }
}
