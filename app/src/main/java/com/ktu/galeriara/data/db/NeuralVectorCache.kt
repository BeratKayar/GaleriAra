package com.ktu.galeriara.data.db

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * 768 boyutlu SigLIP 2 vektörlerini Room'dan sayfalı olarak (200'er kayıt) güvenli şekilde
 * RAM'e yükler ve arama anında sıfır tahsisatla (zero-allocation) milisaniyelik erişim sağlar.
 */
class NeuralVectorCache {

    private val vectors = ConcurrentHashMap<String, FloatArray>()

    @Volatile
    private var loadedFromDb = false

    fun put(photoId: String, vector: FloatArray) {
        vectors[photoId] = vector
    }

    fun get(photoId: String): FloatArray? = vectors[photoId]

    fun removeAll(ids: Collection<String>) {
        for (id in ids) vectors.remove(id)
    }

    fun clear() {
        vectors.clear()
        loadedFromDb = false
    }

    fun size(): Int = vectors.size

    fun snapshot(): Map<String, FloatArray> = HashMap(vectors)

    suspend fun ensureLoadedFromDb(dao: PhotoIndexDao) {
        if (loadedFromDb) return
        withContext(Dispatchers.IO) {
            var offset = 0
            val pageSize = 200 // 200 * 3KB = ~600 KB -> 2 MB CursorWindow limitini asla aşmaz
            while (true) {
                val page = dao.getNeuralEmbeddingsPage(limit = pageSize, offset = offset)
                if (page.isEmpty()) break
                for (row in page) {
                    val bytes = row.neuralEmbedding ?: continue
                    val decoded = FloatVectorCodec.decode(bytes)
                    if (decoded.isNotEmpty()) {
                        vectors[row.id] = decoded
                    }
                }
                if (page.size < pageSize) break
                offset += pageSize
            }
            loadedFromDb = true
        }
    }
}
