package com.example.myapplication.media.subtitles.translation

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.LongBuffer
import kotlinx.serialization.json.Json

/**
 * Переводчик en→xx на модели Marian (Opus-MT) в виде ONNX int8: энкодер один раз читает фразу, декодер по одному
 * токену выписывает перевод. Всё считается на телефоне, сети нет. Декодер без кэша ключей и значений: фраза
 * субтитров занимает считанные десятки токенов, а такой вариант не хранит состояние между шагами.
 *
 * Жадное декодирование даёт те же слова, что `generate(num_beams=1)` у HF (сверено на эталонных фразах).
 * VETRO-TAIL[translator-beam]: поиск по лучам (4) даёт чуть лучшее качество ценой скорости — добавить после замера
 * на телефоне.
 */
class MarianTranslator(
    private val environment: OrtEnvironment,
    private val encoder: OrtSession,
    private val decoder: OrtSession,
    private val tokenizer: MarianTokenizer,
    private val meta: MarianMeta,
) : AutoCloseable {

    /** Переводит одну фразу; [targetToken] — токен целевого языка пакета (`>>pol<<`), пусто — не нужен. */
    fun translate(text: String, targetToken: String = ""): String {
        if (text.isBlank()) return ""
        val source = tokenizer.encode(if (targetToken.isEmpty()) text else "$targetToken $text")
        val limit = minOf(meta.maxLength, source.size * 2 + 16, MAX_TOKENS)
        val mask = LongArray(source.size) { 1L }
        tensor(LongArray(source.size) { source[it].toLong() }, 1, source.size).use { inputIds ->
            tensor(mask, 1, source.size).use { attention ->
                encoder.run(mapOf("input_ids" to inputIds, "attention_mask" to attention)).use { encoded ->
                    val hidden = encoded[0] as OnnxTensor
                    val ids = ArrayList<Long>()
                    ids += meta.decoderStart.toLong()
                    while (ids.size - 1 < limit) {
                        val next = nextToken(hidden, attention, ids)
                        if (next == meta.eos) break
                        ids += next.toLong()
                        if (isRunaway(ids)) break
                    }
                    return tokenizer.decode(ids.drop(1).map { it.toInt() })
                }
            }
        }
    }

    private fun nextToken(hidden: OnnxTensor, attention: OnnxTensor, ids: List<Long>): Int {
        tensor(ids.toLongArray(), 1, ids.size).use { decoderIds ->
            decoder.run(mapOf("decoder_ids" to decoderIds, "hidden" to hidden, "attention_mask" to attention)).use { result ->
                val logits = (result[0] as OnnxTensor).floatBuffer
                var best = -1
                var bestValue = Float.NEGATIVE_INFINITY
                for (i in 0 until logits.remaining()) {
                    // Служебный токен-«пустышка» в ответ не допускается, как и в generate() у Marian.
                    if (i == meta.pad) continue
                    val v = logits.get(i)
                    if (v > bestValue) {
                        bestValue = v
                        best = i
                    }
                }
                return best
            }
        }
    }

    /** Модель зациклилась на одном куске: шесть одинаковых токенов подряд — заканчиваем. */
    private fun isRunaway(ids: List<Long>): Boolean {
        if (ids.size < RUNAWAY_REPEATS + 1) return false
        val last = ids.last()
        return (1 until RUNAWAY_REPEATS).all { ids[ids.size - 1 - it] == last }
    }

    private fun tensor(data: LongArray, vararg shape: Int): OnnxTensor =
        OnnxTensor.createTensor(environment, LongBuffer.wrap(data), LongArray(shape.size) { shape[it].toLong() })

    override fun close() {
        encoder.close()
        decoder.close()
    }

    companion object {
        private const val MAX_TOKENS = 256
        private const val RUNAWAY_REPEATS = 6

        /** Открывает пакет из папки (`encoder.onnx`, `decoder.onnx`, `tokenizer.json`, `meta.json`). */
        fun open(dir: File, threads: Int = 4, environment: OrtEnvironment = OrtEnvironment.getEnvironment()): MarianTranslator {
            val meta = Json { ignoreUnknownKeys = true }.decodeFromString(MarianMeta.serializer(), File(dir, "meta.json").readText())
            val tokenizer = MarianTokenizer.open(dir, meta)

            fun session(name: String): OrtSession = OrtSession.SessionOptions().use { options ->
                options.setIntraOpNumThreads(threads)
                options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                environment.createSession(File(dir, name).path, options)
            }
            val encoder = session("encoder.onnx")
            return try {
                MarianTranslator(environment, encoder, session("decoder.onnx"), tokenizer, meta)
            } catch (e: Throwable) {
                encoder.close()
                throw e
            }
        }
    }
}
