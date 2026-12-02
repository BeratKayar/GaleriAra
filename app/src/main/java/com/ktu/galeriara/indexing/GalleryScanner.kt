package com.ktu.galeriara.indexing

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import java.io.File
import java.util.Calendar
import java.util.Locale

data class GalleryPhotoCandidate(
    val id: String,
    val contentUri: Uri,
    val displayName: String,
    val bucketName: String,
    val dateTakenMillis: Long,
    val dateModifiedSeconds: Long,
    val width: Int,
    val height: Int,
    val isDemo: Boolean = false
)

data class GalleryAlbumInfo(
    val name: String,
    val count: Int
)

/**
 * Android MediaStore üzerinden cihaz galerisindeki fotoğrafları tarar,
 * Android Q+ hazır donanım küçük resim (loadThumbnail) yoluyla yüksek hızda Bitmap okur
 * ve tarih/saat bilgisini Türkçe ay, mevsim ve gün dilimi etiketlerine çevirir.
 */
object GalleryScanner {

    fun scanDeviceGallery(
        context: Context,
        albumFilter: String? = null,
        maxCount: Int? = null
    ): List<GalleryPhotoCandidate> {
        val result = ArrayList<GalleryPhotoCandidate>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT
        )

        val selection = if (!albumFilter.isNullOrBlank()) {
            "${MediaStore.Images.Media.BUCKET_DISPLAY_NAME} = ?"
        } else null
        val selectionArgs = if (!albumFilter.isNullOrBlank()) arrayOf(albumFilter) else null
        val sortOrder = "${MediaStore.Images.Media.DATE_MODIFIED} DESC"

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val bucketCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                val takenCol = cursor.getColumnIndex(MediaStore.Images.Media.DATE_TAKEN)
                val modCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
                val widthCol = cursor.getColumnIndex(MediaStore.Images.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Images.Media.HEIGHT)

                while (cursor.moveToNext()) {
                    val mediaId = cursor.getLong(idCol)
                    val displayName = cursor.getString(nameCol) ?: "foto_$mediaId.jpg"
                    val bucket = if (bucketCol >= 0) cursor.getString(bucketCol) ?: "Galeri" else "Galeri"
                    val dateMod = cursor.getLong(modCol)
                    val dateTakenRaw = if (takenCol >= 0) cursor.getLong(takenCol) else 0L
                    val dateTaken = if (dateTakenRaw > 0L) dateTakenRaw else dateMod * 1000L
                    val width = if (widthCol >= 0) cursor.getInt(widthCol) else 0
                    val height = if (heightCol >= 0) cursor.getInt(heightCol) else 0
                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, mediaId)

                    result.add(
                        GalleryPhotoCandidate(
                            id = "media_$mediaId",
                            contentUri = uri,
                            displayName = displayName,
                            bucketName = bucket,
                            dateTakenMillis = dateTaken,
                            dateModifiedSeconds = dateMod,
                            width = width,
                            height = height,
                            isDemo = false
                        )
                    )
                    if (maxCount != null && maxCount > 0 && result.size >= maxCount) {
                        break
                    }
                }
            }
        }
        return result
    }

    /**
     * Cihaz galerisindeki albümleri (Camera, WhatsApp Images, Screenshots vb.) adetleriyle listeler.
     */
    fun scanAlbums(context: Context): List<GalleryAlbumInfo> {
        val counts = HashMap<String, Int>()
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
        runCatching {
            context.contentResolver.query(collection, projection, null, null, null)?.use { cursor ->
                val bucketCol = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                if (bucketCol >= 0) {
                    while (cursor.moveToNext()) {
                        val name = cursor.getString(bucketCol)?.takeIf { it.isNotBlank() } ?: "Galeri"
                        counts[name] = (counts[name] ?: 0) + 1
                    }
                }
            }
        }
        return counts.entries
            .map { GalleryAlbumInfo(it.key, it.value) }
            .sortedByDescending { it.count }
    }

    /**
     * Android 10+ (Q) cihazlarda doğrudan hızlı küçük resim (256x256) yükler;
     * dosya URI'lerinde veya başarısız olursa güvenli inSampleSize akışına düşer.
     */
    fun loadFastThumbnailBitmap(context: Context, uri: Uri, targetSide: Int = 256): Bitmap? {
        if (uri.scheme != "file" && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val thumb = runCatching {
                context.contentResolver.loadThumbnail(uri, Size(targetSide, targetSide), null)
            }.getOrNull()
            if (thumb != null) {
                return ensureSoftwareArgb(thumb)
            }
        }
        return loadDownsampledBitmap(context, uri, targetSide)
    }

    private fun ensureSoftwareArgb(bitmap: Bitmap): Bitmap {
        val needsCopy = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            bitmap.config == Bitmap.Config.HARDWARE || bitmap.config != Bitmap.Config.ARGB_8888
        } else {
            bitmap.config != Bitmap.Config.ARGB_8888
        }
        if (!needsCopy) return bitmap
        val copy = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        bitmap.recycle()
        return copy
    }

    fun loadDownsampledBitmap(context: Context, uri: Uri, targetMaxSide: Int = 256): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sampleSize = 1
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDim / (sampleSize * 2) >= targetMaxSide) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            openStream(context, uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        }.getOrNull()
    }

    private fun openStream(context: Context, uri: Uri) =
        if (uri.scheme == "file") {
            File(requireNotNull(uri.path)).inputStream()
        } else {
            context.contentResolver.openInputStream(uri)
        }

    fun buildTurkishTimeAndSeasonTags(dateTakenMillis: Long): List<String> {
        if (dateTakenMillis <= 0L) return emptyList()
        val cal = Calendar.getInstance(Locale.forLanguageTag("tr-TR")).apply {
            timeInMillis = dateTakenMillis
        }
        val year = cal.get(Calendar.YEAR).toString()
        val monthIdx = cal.get(Calendar.MONTH)
        val hour = cal.get(Calendar.HOUR_OF_DAY)

        val monthTr = when (monthIdx) {
            Calendar.JANUARY -> "ocak"
            Calendar.FEBRUARY -> "şubat"
            Calendar.MARCH -> "mart"
            Calendar.APRIL -> "nisan"
            Calendar.MAY -> "mayıs"
            Calendar.JUNE -> "haziran"
            Calendar.JULY -> "temmuz"
            Calendar.AUGUST -> "ağustos"
            Calendar.SEPTEMBER -> "eylül"
            Calendar.OCTOBER -> "ekim"
            Calendar.NOVEMBER -> "kasım"
            else -> "aralık"
        }

        val seasonTr = when (monthIdx) {
            Calendar.DECEMBER, Calendar.JANUARY, Calendar.FEBRUARY -> "kış"
            Calendar.MARCH, Calendar.APRIL, Calendar.MAY -> "ilkbahar"
            Calendar.JUNE, Calendar.JULY, Calendar.AUGUST -> "yaz"
            else -> "sonbahar"
        }

        val dayPartTr = when (hour) {
            in 5..10 -> "sabah"
            in 11..16 -> "öğle"
            in 17..20 -> "akşam"
            else -> "gece"
        }

        return listOf(year, monthTr, seasonTr, dayPartTr)
    }
}
