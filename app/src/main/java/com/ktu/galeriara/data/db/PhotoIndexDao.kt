package com.ktu.galeriara.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * BLOB alanları hariç hafif fotoğraf başlığı (Android 2 MB CursorWindow sınırına asla takılmaz).
 */
data class PhotoHeader(
    val id: String,
    val contentUri: String,
    val displayName: String,
    val bucketName: String,
    val dateTakenMillis: Long,
    val dateModifiedSeconds: Long,
    val width: Int,
    val height: Int,
    val dominantColorsTr: String,
    val sceneTagsTr: String,
    val timeAndSeasonTr: String,
    val searchableText: String,
    val indexedWithNeural: Boolean,
    val indexedAtMillis: Long,
    val isDemo: Boolean
)

/**
 * Artımlı ön-indeksleme senkronizasyonu için minimal üst veri.
 */
data class PhotoSyncMeta(
    val id: String,
    val dateModifiedSeconds: Long,
    val indexedWithNeural: Boolean,
    val isDemo: Boolean
)

/**
 * Sayfalı (paginated) vektör önbellek yüklemesi için yalnızca kimlik + 768-dim BLOB.
 */
data class PhotoEmbeddingSlice(
    val id: String,
    val neuralEmbedding: ByteArray?
)

@Dao
interface PhotoIndexDao {

    @Query(
        """
        SELECT id, contentUri, displayName, bucketName, dateTakenMillis, dateModifiedSeconds,
               width, height, dominantColorsTr, sceneTagsTr, timeAndSeasonTr, searchableText,
               indexedWithNeural, indexedAtMillis, isDemo
        FROM photo_index
        ORDER BY dateTakenMillis DESC
        """
    )
    fun observeHeaders(): Flow<List<PhotoHeader>>

    @Query(
        """
        SELECT id, contentUri, displayName, bucketName, dateTakenMillis, dateModifiedSeconds,
               width, height, dominantColorsTr, sceneTagsTr, timeAndSeasonTr, searchableText,
               indexedWithNeural, indexedAtMillis, isDemo
        FROM photo_index
        ORDER BY dateTakenMillis DESC
        """
    )
    suspend fun getAllHeaders(): List<PhotoHeader>

    @Query("SELECT id, dateModifiedSeconds, indexedWithNeural, isDemo FROM photo_index")
    suspend fun getSyncMeta(): List<PhotoSyncMeta>

    @Query(
        """
        SELECT id, neuralEmbedding FROM photo_index
        WHERE indexedWithNeural = 1 AND neuralEmbedding IS NOT NULL
        ORDER BY id
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getNeuralEmbeddingsPage(limit: Int, offset: Int): List<PhotoEmbeddingSlice>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PhotoIndexEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<PhotoIndexEntity>)

    @Query("DELETE FROM photo_index WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM photo_index WHERE isDemo = 1")
    suspend fun deleteDemoPhotos()

    @Query("DELETE FROM photo_index")
    suspend fun clearAll()

    @Query("SELECT COUNT(*) FROM photo_index")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM photo_index WHERE indexedWithNeural = 1")
    fun observeNeuralCount(): Flow<Int>
}
