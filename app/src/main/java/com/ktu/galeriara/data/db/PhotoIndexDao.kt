package com.ktu.galeriara.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PhotoIndexDao {

    @Query("SELECT * FROM photo_index ORDER BY dateTakenMillis DESC")
    fun observeAll(): Flow<List<PhotoIndexEntity>>

    @Query("SELECT * FROM photo_index ORDER BY dateTakenMillis DESC")
    suspend fun getAll(): List<PhotoIndexEntity>

    @Query("SELECT * FROM photo_index WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): PhotoIndexEntity?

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
