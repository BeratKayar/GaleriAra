package com.ktu.galeriara.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Önceden analiz edilip yerel veritabanında indekslenmiş bir galeri fotoğrafını temsil eder.
 * Arama sırasında fotoğraflar yeniden analiz edilmez; yalnızca bu önceden oluşturulmuş
 * Türkçe indeks ve gömme vektörleri sorgulanır.
 */
@Entity(tableName = "photo_index")
data class PhotoIndexEntity(
    @PrimaryKey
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
    val visualSignature: ByteArray,
    val neuralEmbedding: ByteArray?,
    val indexedWithNeural: Boolean,
    val indexedAtMillis: Long,
    val isDemo: Boolean = false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PhotoIndexEntity) return false
        return id == other.id &&
            contentUri == other.contentUri &&
            dateModifiedSeconds == other.dateModifiedSeconds &&
            indexedWithNeural == other.indexedWithNeural &&
            searchableText == other.searchableText
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + contentUri.hashCode()
        result = 31 * result + dateModifiedSeconds.hashCode()
        result = 31 * result + indexedWithNeural.hashCode()
        return result
    }
}
