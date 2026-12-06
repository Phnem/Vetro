package com.example.myapplication.media.subtitles.whisper

import com.example.myapplication.audiobooks.catalog.BookCatalogConfig
import com.example.myapplication.media.source.await
import com.example.myapplication.media.subtitles.cloud.CloudFailure
import com.example.myapplication.media.subtitles.cloud.CloudProtocol
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Облачное распознавание не удалось: [failure] говорит почему (подписка, лимит серий, лимит звука, сеть). */
class CloudWhisperException(val failure: CloudFailure, message: String) : IOException(message)

/**
 * Whisper large-v3-turbo на сервере Vetro (`POST /v1/subs/transcribe`, tools/books-api/src/subs.js): звук режется на куски по минуте,
 * каждый уходит WAV в base64. Только по подписке; серия занимает одно место в месячной квоте на [job], сколько бы кусков ни ушло.
 * Токен установки ставит CatalogAuthInterceptor клиента CATALOG_HTTP.
 */
class VetroCloudWhisper(
    http: OkHttpClient,
    private val apiV1: String = BookCatalogConfig.API_V1,
) {
    private val client by lazy { http.newBuilder().callTimeout(3, TimeUnit.MINUTES).readTimeout(120, TimeUnit.SECONDS).build() }
    private val failure = MutableStateFlow<CloudFailure?>(null)

    /** Почему упало последнее распознавание; null — всё было в порядке. Меню по нему пишет причину, а не просто «не вышло». */
    val lastFailure: StateFlow<CloudFailure?> get() = failure

    fun recognizer(job: String): Recognizer = object : Recognizer {
        override val id = CACHE_ID
        override val cloud = true
        override suspend fun transcribe(pcm: FloatArray, language: String?, threads: Int, onProgress: (Int) -> Unit) =
            this@VetroCloudWhisper.transcribe(job, pcm, language, onProgress)
        override suspend fun transcribeWords(pcm: FloatArray, language: String?, threads: Int) =
            this@VetroCloudWhisper.transcribe(job, pcm, language) {}
    }

    suspend fun transcribe(job: String, pcm: FloatArray, language: String?, onProgress: (Int) -> Unit): Transcription {
        val piece = PIECE_SECONDS * WHISPER_SAMPLE_RATE
        val ranges = (0 until pcm.size step piece).map { it until minOf(pcm.size, it + piece) }
        var detected: String? = null
        val cues = ArrayList<SubtitleCue>()
        ranges.forEachIndexed { i, range ->
            val offsetMs = range.first * 1000L / WHISPER_SAMPLE_RATE
            val lengthMs = (range.last + 1 - range.first) * 1000L / WHISPER_SAMPLE_RATE
            // Обрезок в доли секунды сервер отвергает как слишком короткий звук, а речи в нём нет.
            if (lengthMs < MIN_PIECE_MS) return@forEachIndexed
            val result = request(job, OpenRouterWhisper.wav(pcm, range), language ?: detected, lengthMs)
            detected = detected ?: result.language
            result.cues.mapTo(cues) { it.copy(startMs = it.startMs + offsetMs, endMs = it.endMs + offsetMs) }
            onProgress((i + 1) * 100 / ranges.size)
        }
        failure.value = null
        return Transcription(detected, cues)
    }

    private suspend fun request(job: String, wav: ByteArray, language: String?, lengthMs: Long): Transcription = withContext(Dispatchers.IO) {
        val body = buildBody(job, Base64.getEncoder().encodeToString(wav), language)
        var attempt = 0
        while (true) {
            val call = Request.Builder().url("$apiV1/subs/transcribe".toHttpUrl()).post(body.toRequestBody("application/json".toMediaType())).build()
            val reply = try {
                client.newCall(call).await().use { Triple(it.code, it.body.string(), it.header("Retry-After")) }
            } catch (e: IOException) {
                if (attempt < RETRIES) {
                    attempt++
                    delay(2_000L * attempt)
                    continue
                }
                failure.value = CloudFailure.NETWORK
                throw CloudWhisperException(CloudFailure.NETWORK, "transcribe network")
            }
            val (code, text, retryAfter) = reply
            if (code in 200..299) return@withContext parse(text, lengthMs)
            // Лимит частоты и сбои сервера — пауза и ещё раз; нет подписки, квота, потолок звука — сразу ошибка с причиной.
            if (((code == 429 && retryAfter != null) || code >= 500) && attempt < RETRIES) {
                attempt++
                delay((retryAfter?.trim()?.toDoubleOrNull()?.times(1000)?.toLong() ?: (2_000L * attempt)).coerceIn(1_000L, 20_000L))
                continue
            }
            val reason = if (code == 429 && text.contains("audio_cap_exceeded")) CloudFailure.TOO_LARGE else CloudProtocol.failure(code, text).reason
            failure.value = reason
            throw CloudWhisperException(reason, "transcribe HTTP $code")
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }

    companion object {
        const val CACHE_ID = "VETRO_WHISPER_V3_TURBO"
        private const val PIECE_SECONDS = 60
        private const val RETRIES = 2
        private const val MIN_PIECE_MS = 500L
        private val json = Json { ignoreUnknownKeys = true }

        internal fun buildBody(job: String, audioBase64: String, language: String?): String = buildJsonObject {
            put("audio", audioBase64)
            put("job", job)
            if (language != null) put("language", language)
        }.toString()

        /** Ответ Worker: `{text, language, segments:[{a,b,x}]}`, время в мс от начала куска. */
        internal fun parse(body: String, lengthMs: Long): Transcription {
            val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: throw CloudWhisperException(CloudFailure.SERVER, "bad transcribe body")
            fun JsonObject.long(name: String) = this[name]?.jsonPrimitive?.longOrNull
            val cues = runCatching { root["segments"]?.jsonArray }.getOrNull().orEmpty().mapNotNull { e ->
                val o = e as? JsonObject ?: return@mapNotNull null
                val text = o["x"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                SubtitleCue(o.long("a") ?: return@mapNotNull null, o.long("b") ?: return@mapNotNull null, text)
            }.ifEmpty {
                root["text"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }?.let { listOf(SubtitleCue(0, lengthMs, it)) }.orEmpty()
            }
            return Transcription(OpenRouterWhisper.isoLanguage(root["language"]?.jsonPrimitive?.contentOrNull), cues)
        }
    }
}
