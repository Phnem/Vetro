package com.example.myapplication.media.subtitles.translation

import java.io.File
import java.text.Normalizer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Токенайзер моделей Marian / Opus-MT: SentencePiece unigram для исходного и целевого языка и общий словарь id.
 * Куски и оценки выгружены в `tokenizer.json` скриптом `tools/translate_pack/export_marian.py`; разбиение — поиск
 * лучшей по сумме оценок цепочки кусков (Витерби), как в самом SentencePiece. Нормализация — NFKC, лишние
 * пробелы схлопываются, перед текстом ставится «▁» (так сделана `add_dummy_prefix` у этих моделей).
 */
class MarianTokenizer(
    private val source: PieceTable,
    private val vocab: Map<String, Int>,
    val unkId: Int,
    val eosId: Int,
    val padId: Int,
) {
    private val idToPiece: Array<String?> = arrayOfNulls<String>((vocab.values.maxOrNull() ?: -1) + 1).also { table ->
        vocab.forEach { (piece, id) -> table[id] = piece }
    }

    /** id входа модели: токен языка (если есть), куски исходного текста и EOS. */
    fun encode(text: String): IntArray {
        val trimmed = text.trimStart()
        val code = LANGUAGE_CODE.find(trimmed)
        val body = if (code != null) trimmed.substring(code.value.length) else trimmed
        val ids = ArrayList<Int>()
        if (code != null) ids += vocab[code.value] ?: unkId
        for (piece in source.segment(normalize(body))) ids += vocab[piece] ?: unkId
        ids += eosId
        return ids.toIntArray()
    }

    /** Текст из id ответа модели: служебные токены и токены языка отбрасываются, «▁» становится пробелом. */
    fun decode(ids: List<Int>): String {
        val builder = StringBuilder()
        for (id in ids) {
            if (id == eosId || id == padId || id == unkId) continue
            val piece = idToPiece.getOrNull(id) ?: continue
            if (LANGUAGE_CODE.matches(piece)) continue
            builder.append(piece)
        }
        return builder.toString().replace(DUMMY_PREFIX, ' ').trim()
    }

    private fun normalize(text: String): String {
        val flat = Normalizer.normalize(text, Normalizer.Form.NFKC).trim().replace(WHITESPACE, " ")
        if (flat.isEmpty()) return ""
        return DUMMY_PREFIX.toString() + flat.replace(' ', DUMMY_PREFIX)
    }

    /** Куски одного SentencePiece и их оценки (логарифмы вероятностей). */
    class PieceTable(pieces: List<Pair<String, Float>>) {
        private val scores = HashMap<String, Float>(pieces.size * 2).also { map -> pieces.forEach { (p, s) -> map[p] = s } }
        private val maxLength = pieces.maxOfOrNull { it.first.codePointCount(0, it.first.length) } ?: 1
        private val unkScore = (pieces.minOfOrNull { it.second } ?: 0f) - UNK_PENALTY

        /** Лучшее по сумме оценок разбиение; символ, которого нет среди кусков, остаётся отдельным (станет `<unk>`). */
        fun segment(text: String): List<String> {
            if (text.isEmpty()) return emptyList()
            val chars = text.codePoints().toArray()
            val n = chars.size
            val offset = IntArray(n + 1)
            var at = 0
            for (i in 0 until n) {
                offset[i] = at
                at += Character.charCount(chars[i])
            }
            offset[n] = at

            val best = FloatArray(n + 1) { Float.NEGATIVE_INFINITY }
            val from = IntArray(n + 1)
            best[0] = 0f
            for (end in 1..n) {
                for (len in 1..minOf(maxLength, end)) {
                    val start = end - len
                    if (best[start] == Float.NEGATIVE_INFINITY) continue
                    val score = scores[text.substring(offset[start], offset[end])] ?: if (len == 1) unkScore else continue
                    val total = best[start] + score
                    if (total > best[end]) {
                        best[end] = total
                        from[end] = start
                    }
                }
            }
            val out = ArrayList<String>()
            var end = n
            while (end > 0) {
                val start = from[end]
                out += text.substring(offset[start], offset[end])
                end = start
            }
            out.reverse()
            return out
        }
    }

    companion object {
        private const val DUMMY_PREFIX = '▁'
        private const val UNK_PENALTY = 10f
        private val WHITESPACE = Regex("\\s+")

        /** Токены целевого языка вида `>>pol<<`: в разбиение не входят, ставятся первым токеном. */
        private val LANGUAGE_CODE = Regex("""^>>[^<>\s]+<<""")

        fun parse(tokenizerJson: String, meta: MarianMeta): MarianTokenizer {
            val root = Json.parseToJsonElement(tokenizerJson).jsonObject
            return MarianTokenizer(
                source = table(root.getValue("source").jsonArray),
                vocab = root.getValue("vocab").jsonObject.mapValues { it.value.jsonPrimitive.int },
                unkId = meta.unk,
                eosId = meta.eos,
                padId = meta.pad,
            )
        }

        fun open(dir: File, meta: MarianMeta): MarianTokenizer = parse(File(dir, "tokenizer.json").readText(), meta)

        private fun table(array: JsonArray) = PieceTable(array.map { entry ->
            val pair = entry.jsonArray
            pair[0].jsonPrimitive.content to pair[1].jsonPrimitive.float
        })
    }
}

/** `meta.json` пакета: служебные id модели и длина. Остальные поля читаются только человеком. */
@Serializable
data class MarianMeta(
    val format: Int = 1,
    val pad: Int,
    val eos: Int,
    val unk: Int,
    @SerialName("decoder_start") val decoderStart: Int,
    @SerialName("max_length") val maxLength: Int = 512,
)
