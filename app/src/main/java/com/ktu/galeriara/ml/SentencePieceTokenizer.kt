package com.ktu.galeriara.ml

import android.util.JsonReader
import android.util.JsonToken
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.util.Locale

/**
 * HuggingFace `tokenizer.json` (SigLIP 2 / Gemma BPE) dosyasını bellek dostu akış (JsonReader)
 * ile okur; ilk kelimeye fazladan '▁' eklemeden, gerçek `<eos>=1` ve `<pad>=0` kurallarına
 * birebir uygun [1, 64] token ID dizisi üretir.
 */
class SentencePieceTokenizer private constructor(
    private val pieceToId: Map<String, Int>,
    private val maxPieceLen: Int,
    private val unkId: Int,
    private val eosId: Int,
    private val padId: Int
) {

    fun encode(text: String, maxLength: Int = DEFAULT_MAX_LENGTH): LongArray {
        val cleaned = text
            .trim()
            .lowercase(Locale.forLanguageTag("tr-TR"))
            .replace(Regex("\\s+"), " ")

        val ids = ArrayList<Long>(maxLength)
        if (cleaned.isNotEmpty()) {
            // SigLIP 2 / Gemma tokenizer.json normalizer: yalnızca boşluklar '▁' (\u2581) olur,
            // metnin başına fazladan '▁' EKLENMEZ (add_prefix_space = false).
            val spText = cleaned.replace(' ', '\u2581')
            var pos = 0
            while (pos < spText.length && ids.size < maxLength - 1) {
                var matchedId: Int? = null
                var matchedLen = 0
                val upper = minOf(maxPieceLen, spText.length - pos)
                for (len in upper downTo 1) {
                    val sub = spText.substring(pos, pos + len)
                    val id = pieceToId[sub]
                    if (id != null) {
                        matchedId = id
                        matchedLen = len
                        break
                    }
                }
                if (matchedId != null) {
                    ids.add(matchedId.toLong())
                    pos += matchedLen
                } else {
                    // UTF-8 byte fallback (<0xXX>)
                    val chBytes = spText[pos].toString().toByteArray(Charsets.UTF_8)
                    var emittedAny = false
                    for (b in chBytes) {
                        val hexToken = String.format(Locale.US, "<0x%02X>", b.toInt() and 0xFF)
                        val byteId = pieceToId[hexToken]
                        if (byteId != null && ids.size < maxLength - 1) {
                            ids.add(byteId.toLong())
                            emittedAny = true
                        }
                    }
                    if (!emittedAny) {
                        ids.add(unkId.toLong())
                    }
                    pos += 1
                }
            }
        }

        // SigLIP 2: metin sonuna <eos> (1) ekle, kalan yerleri <pad> (0) ile doldur
        if (ids.size < maxLength) {
            ids.add(eosId.toLong())
        } else {
            ids[maxLength - 1] = eosId.toLong()
        }
        while (ids.size < maxLength) {
            ids.add(padId.toLong())
        }
        return ids.toLongArray()
    }

    companion object {
        const val DEFAULT_MAX_LENGTH = 64

        /**
         * 34 MB'lık `tokenizer.json` dosyasını DOM belleğine yüklemeden akışla okuyup
         * yalnızca `model.vocab` ve `added_tokens` alanlarını çeker (~10x daha az RAM).
         */
        fun loadFromFile(file: File): SentencePieceTokenizer {
            val pieceToId = HashMap<String, Int>(262_144)
            var maxLen = 1

            BufferedReader(InputStreamReader(FileInputStream(file), Charsets.UTF_8), 64 * 1024).use { br ->
                JsonReader(br).use { reader ->
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "added_tokens" -> {
                                if (reader.peek() == JsonToken.BEGIN_ARRAY) {
                                    reader.beginArray()
                                    while (reader.hasNext()) {
                                        var content: String? = null
                                        var id = -1
                                        reader.beginObject()
                                        while (reader.hasNext()) {
                                            when (reader.nextName()) {
                                                "content" -> content = reader.nextString()
                                                "id" -> id = reader.nextInt()
                                                else -> reader.skipValue()
                                            }
                                        }
                                        reader.endObject()
                                        if (!content.isNullOrEmpty() && id >= 0) {
                                            pieceToId[content] = id
                                        }
                                    }
                                    reader.endArray()
                                } else {
                                    reader.skipValue()
                                }
                            }
                            "model" -> {
                                reader.beginObject()
                                while (reader.hasNext()) {
                                    if (reader.nextName() == "vocab") {
                                        when (reader.peek()) {
                                            JsonToken.BEGIN_OBJECT -> {
                                                reader.beginObject()
                                                while (reader.hasNext()) {
                                                    val piece = reader.nextName()
                                                    val id = reader.nextInt()
                                                    pieceToId[piece] = id
                                                    if (piece.length > maxLen) maxLen = piece.length
                                                }
                                                reader.endObject()
                                            }
                                            JsonToken.BEGIN_ARRAY -> {
                                                var idx = 0
                                                reader.beginArray()
                                                while (reader.hasNext()) {
                                                    reader.beginArray()
                                                    val piece = reader.nextString()
                                                    while (reader.hasNext()) reader.skipValue()
                                                    reader.endArray()
                                                    if (piece.isNotEmpty()) {
                                                        pieceToId[piece] = idx
                                                        if (piece.length > maxLen) maxLen = piece.length
                                                    }
                                                    idx++
                                                }
                                                reader.endArray()
                                            }
                                            else -> reader.skipValue()
                                        }
                                    } else {
                                        reader.skipValue()
                                    }
                                }
                                reader.endObject()
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
            }

            val padId = pieceToId["<pad>"] ?: 0
            val eosId = pieceToId["<eos>"] ?: 1
            val unkId = pieceToId["<unk>"] ?: 3

            return SentencePieceTokenizer(
                pieceToId = pieceToId,
                maxPieceLen = maxLen.coerceAtMost(32),
                unkId = unkId,
                eosId = eosId,
                padId = padId
            )
        }
    }
}
