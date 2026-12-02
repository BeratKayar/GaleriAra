package com.ktu.galeriara.ml

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * HuggingFace `tokenizer.json` (SigLIP 2 / Gemma SentencePiece) dosyasını saf Kotlin ile
 * okuyarak Türkçe/çok dilli metinleri [1, 64] boyutlu token ID dizisine dönüştürür.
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
            // SentencePiece: kelime başlarını '▁' (\u2581) ile işaretle
            val spText = "\u2581" + cleaned.replace(' ', '\u2581')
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
                    // Bilinmeyen karakter için UTF-8 byte fallback (<0xXX>) veya UNK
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

        // SigLIP 2: metin sonuna EOS ekle ve maxLength'e kadar PAD ile doldur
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

        fun loadFromFile(file: File): SentencePieceTokenizer {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            val model = root.getJSONObject("model")
            val pieceToId = HashMap<String, Int>(262_144)
            var maxLen = 1

            val vocabObj = model.opt("vocab")
            when (vocabObj) {
                is JSONObject -> {
                    val keys = vocabObj.keys()
                    while (keys.hasNext()) {
                        val piece = keys.next()
                        val id = vocabObj.getInt(piece)
                        pieceToId[piece] = id
                        if (piece.length > maxLen) maxLen = piece.length
                    }
                }
                is JSONArray -> {
                    // Unigram format: [[piece, score], ...]
                    for (i in 0 until vocabObj.length()) {
                        val entry = vocabObj.optJSONArray(i) ?: continue
                        val piece = entry.optString(0, "")
                        if (piece.isNotEmpty()) {
                            pieceToId[piece] = i
                            if (piece.length > maxLen) maxLen = piece.length
                        }
                    }
                }
            }

            // Ek özel token'lar (added_tokens)
            val added = root.optJSONArray("added_tokens")
            if (added != null) {
                for (i in 0 until added.length()) {
                    val item = added.optJSONObject(i) ?: continue
                    val content = item.optString("content", "")
                    val id = item.optInt("id", -1)
                    if (content.isNotEmpty() && id >= 0) {
                        pieceToId[content] = id
                    }
                }
            }

            val unkId = pieceToId["<unk>"] ?: model.optInt("unk_id", 3)
            val eosId = pieceToId["<eos>"] ?: pieceToId["</s>"] ?: 1
            val padId = pieceToId["<pad>"] ?: 1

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
