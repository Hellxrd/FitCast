package com.fitcast.app.localai

import org.json.JSONObject
import java.io.File

/**
 * Pure-Kotlin OpenAI CLIP BPE tokenizer reading Hugging Face `tokenizer.json`.
 * Produces `input_ids` and `attention_mask` of fixed length 77 for `clip_text_quantized.onnx`.
 */
class ClipTokenizer(tokenizerJsonFile: File) {

    private val vocab: Map<String, Long>
    private val bpeRanks: Map<Pair<String, String>, Int>
    private val byteEncoder: Map<Int, Char>
    private val startTokenId: Long
    private val endTokenId: Long
    private val tokenRegex = Regex(
        """<\|startoftext\|>|<\|endoftext\|>|'s|'t|'re|'ve|'m|'ll|'d|[\p{L}]+|[\p{N}]|[^\s\p{L}\p{N}]+""",
        RegexOption.IGNORE_CASE
    )
    private val cache = mutableMapOf<String, List<String>>()

    init {
        val root = JSONObject(tokenizerJsonFile.readText())
        val model = root.getJSONObject("model")
        val vocabObj = model.getJSONObject("vocab")
        val vMap = HashMap<String, Long>(vocabObj.length())
        val keys = vocabObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            vMap[k] = vocabObj.getLong(k)
        }
        vocab = vMap

        val mergesArr = model.getJSONArray("merges")
        val ranks = HashMap<Pair<String, String>, Int>(mergesArr.length())
        for (i in 0 until mergesArr.length()) {
            val entry = mergesArr.getString(i).split(" ")
            if (entry.size == 2) {
                ranks[entry[0] to entry[1]] = i
            }
        }
        bpeRanks = ranks
        byteEncoder = buildByteEncoder()
        startTokenId = vocab["<|startoftext|>"] ?: 49406L
        endTokenId = vocab["<|endoftext|>"] ?: 49407L
    }

    fun encode(text: String, contextLength: Int = MAX_LENGTH): Pair<LongArray, LongArray> {
        val normalized = text.lowercase().trim().replace(Regex("\\s+"), " ")
        val ids = mutableListOf(startTokenId)

        for (match in tokenRegex.findAll(normalized)) {
            val piece = match.value
            val encodedBytes = piece.toByteArray(Charsets.UTF_8).joinToString("") { b ->
                byteEncoder[b.toInt() and 0xFF]?.toString() ?: ""
            }
            for (bpeToken in bpe(encodedBytes)) {
                vocab[bpeToken]?.let { ids.add(it) }
                if (ids.size >= contextLength - 1) break
            }
            if (ids.size >= contextLength - 1) break
        }
        ids.add(endTokenId)

        val inputIds = LongArray(contextLength) { endTokenId }
        val attentionMask = LongArray(contextLength) { 0L }
        val copyLen = minOf(ids.size, contextLength)
        for (i in 0 until copyLen) {
            inputIds[i] = ids[i]
            attentionMask[i] = 1L
        }
        return inputIds to attentionMask
    }

    private fun bpe(token: String): List<String> {
        if (token.isEmpty()) return emptyList()
        cache[token]?.let { return it }

        var word = token.mapIndexed { idx, ch ->
            if (idx == token.length - 1) "$ch</w>" else ch.toString()
        }
        if (word.size <= 1) return word

        while (word.size > 1) {
            var bestPair: Pair<String, String>? = null
            var bestRank = Int.MAX_VALUE
            for (i in 0 until word.size - 1) {
                val pair = word[i] to word[i + 1]
                val rank = bpeRanks[pair] ?: Int.MAX_VALUE
                if (rank < bestRank) {
                    bestRank = rank
                    bestPair = pair
                }
            }
            if (bestPair == null || bestRank == Int.MAX_VALUE) break

            val merged = mutableListOf<String>()
            var i = 0
            while (i < word.size) {
                if (i < word.size - 1 && word[i] == bestPair.first && word[i + 1] == bestPair.second) {
                    merged.add(bestPair.first + bestPair.second)
                    i += 2
                } else {
                    merged.add(word[i])
                    i += 1
                }
            }
            word = merged
        }
        cache[token] = word
        return word
    }

    private fun buildByteEncoder(): Map<Int, Char> {
        val bs = mutableListOf<Int>()
        bs.addAll(33..126)
        bs.addAll(161..172)
        bs.addAll(174..255)
        val cs = bs.toMutableList()
        var n = 0
        for (b in 0..255) {
            if (b !in bs) {
                bs.add(b)
                cs.add(256 + n)
                n++
            }
        }
        return bs.indices.associate { idx -> bs[idx] to cs[idx].toChar() }
    }

    companion object {
        const val MAX_LENGTH = 77
    }
}
