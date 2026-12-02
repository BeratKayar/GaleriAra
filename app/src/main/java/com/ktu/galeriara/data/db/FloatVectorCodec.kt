package com.ktu.galeriara.data.db

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * Gömme vektörlerini (FloatArray) Room SQLite BLOB formatına (ByteArray)
 * kayıpsız ve hızlı şekilde dönüştürür; L2 normalizasyonu ve kosinüs benzerliği hesaplar.
 */
object FloatVectorCodec {

    fun encode(vector: FloatArray): ByteArray {
        val buffer = ByteBuffer.allocate(vector.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (v in vector) {
            buffer.putFloat(v)
        }
        return buffer.array()
    }

    fun decode(bytes: ByteArray): FloatArray {
        if (bytes.isEmpty() || bytes.size % 4 != 0) return FloatArray(0)
        val count = bytes.size / 4
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        return FloatArray(count) { buffer.float }
    }

    fun l2Normalize(vector: FloatArray): FloatArray {
        var sumSq = 0.0
        for (v in vector) {
            sumSq += v * v
        }
        val norm = sqrt(sumSq).toFloat()
        if (norm <= 1e-8f) return vector.copyOf()
        return FloatArray(vector.size) { i -> vector[i] / norm }
    }

    /**
     * L2-normalize edilmiş iki vektör arasındaki kosinüs benzerliğini [-1, 1] aralığında döndürür.
     */
    fun cosineSimilarityNormalized(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || a.size != b.size) return 0f
        var dot = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
        }
        return dot.coerceIn(-1f, 1f)
    }
}
