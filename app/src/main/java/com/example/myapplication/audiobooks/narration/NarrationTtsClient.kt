package com.example.myapplication.audiobooks.narration

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.content.TextContent
import java.io.IOException
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Моно 16 бит LE без заголовка. */
class TtsAudio(val pcm: ByteArray, val sampleRate: Int)

class TtsException(
    val kind: Kind,
    message: String,
    val retryAfterMs: Long? = null,
) : IOException(message) {
    enum class Kind { AUTH, CREDITS, RATE_LIMITED, REJECTED, SERVER, FORMAT }

    /** Повтор того же запроса может помочь. */
    val retryable: Boolean get() = kind == Kind.RATE_LIMITED || kind == Kind.SERVER || kind == Kind.FORMAT
}

fun interface Synthesizer {
    suspend fun synthesize(text: String): TtsAudio
}

/** Один кусок текста → PCM. Клиент [http] должен быть без редиректов: в заголовке ключ пользователя. */
class NarrationTtsClient(private val http: HttpClient) {

    suspend fun synthesize(
        engine: NarrationEngine,
        baseUrl: String,
        apiKey: String,
        voice: String,
        text: String,
    ): TtsAudio = when (engine) {
        NarrationEngine.PC -> error("PC narration runs through VcaRunner, not a cloud request")
        NarrationEngine.GEMINI -> {
            val response = send("$baseUrl/interactions", geminiBody(engine.model, voice, text), "x-goog-api-key", apiKey)
            parseWav(geminiAudio(response.bodyAsText()))
        }
        NarrationEngine.OPENROUTER -> {
            val response =
                send("$baseUrl/audio/speech", openRouterBody(engine.model, voice, text), "Authorization", "Bearer $apiKey")
            val pcm = response.body<ByteArray>()
            if (pcm.size < MIN_PCM_BYTES) throw TtsException(TtsException.Kind.FORMAT, "Empty audio")
            val rate = response.headers["x-audio-sample-rate"]?.toIntOrNull() ?: OPENROUTER_SAMPLE_RATE
            TtsAudio(pcm, rate)
        }
    }

    private suspend fun send(url: String, payload: JsonObject, authName: String, authValue: String): HttpResponse {
        val response = http.post(url) {
            header(authName, authValue)
            setBody(TextContent(payload.toString(), ContentType.Application.Json))
        }
        val code = response.status.value
        if (code in 200..299) return response
        val body = runCatching { response.bodyAsText() }.getOrDefault("")
        throw failure(code, body, response.headers["Retry-After"])
    }

    companion object {
        private const val OPENROUTER_SAMPLE_RATE = 44_100
        private const val MIN_PCM_BYTES = 1_000
        private val json = Json { ignoreUnknownKeys = true }

        internal fun openRouterBody(model: String, voice: String, text: String): JsonObject = buildJsonObject {
            put("model", model)
            put("input", text)
            put("voice", voice)
            put("response_format", "pcm")
        }

        internal fun geminiBody(model: String, voice: String, text: String): JsonObject = buildJsonObject {
            put("model", model)
            putJsonArray("input") {
                addJsonObject {
                    put("type", "user_input")
                    putJsonArray("content") {
                        addJsonObject {
                            put("type", "text")
                            put("text", text)
                        }
                    }
                }
            }
            putJsonObject("response_format") { put("type", "audio") }
            putJsonObject("generation_config") {
                putJsonArray("speech_config") { addJsonObject { put("voice", voice) } }
            }
        }

        /** `steps[type=model_output].content[type=audio].data` — последний аудиоблок ответа. */
        internal fun geminiAudio(body: String): ByteArray = runCatching {
            val steps = (json.parseToJsonElement(body) as JsonObject)["steps"] as JsonArray
            val data = steps.filterIsInstance<JsonObject>()
                .filter { it.text("type") == "model_output" }
                .flatMap { (it["content"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>() }
                .last { it.text("type") == "audio" }
                .text("data")!!
            Base64.getDecoder().decode(data)
        }.getOrElse { throw TtsException(TtsException.Kind.FORMAT, "No audio in the response") }

        /** RIFF/WAVE → PCM. Только 16 бит моно: другого Gemini не отдаёт. */
        internal fun parseWav(bytes: ByteArray): TtsAudio {
            fun fail(why: String): Nothing = throw TtsException(TtsException.Kind.FORMAT, why)
            fun ascii(at: Int) = String(bytes, at, 4, Charsets.US_ASCII)
            fun int16(at: Int) = (bytes[at].toInt() and 0xFF) or ((bytes[at + 1].toInt() and 0xFF) shl 8)
            fun int32(at: Int) = int16(at) or (int16(at + 2) shl 16)
            if (bytes.size < 44 || ascii(0) != "RIFF" || ascii(8) != "WAVE") fail("Not a WAV file")
            var at = 12
            var rate = 0
            while (at + 8 <= bytes.size) {
                val id = ascii(at)
                val size = int32(at + 4)
                val start = at + 8
                if (size < 0) fail("Broken WAV")
                if (id == "fmt ") {
                    val mono16 = start + 16 <= bytes.size && int16(start + 2) == 1 && int16(start + 14) == 16
                    if (!mono16) fail("Unsupported WAV")
                    rate = int32(start + 4)
                } else if (id == "data") {
                    if (rate <= 0) fail("WAV without format")
                    val end = minOf(bytes.size.toLong(), start.toLong() + size).toInt()
                    if (end - start < 2) fail("Empty audio")
                    return TtsAudio(bytes.copyOfRange(start, end), rate)
                }
                at = start + size + (size and 1)
            }
            fail("WAV without data")
        }

        internal fun failure(code: Int, body: String, retryAfter: String?): TtsException {
            val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
            val message = (root?.get("error") as? JsonObject)?.text("message")?.take(300) ?: "HTTP $code"
            val kind = when (code) {
                401, 403 -> TtsException.Kind.AUTH
                402 -> TtsException.Kind.CREDITS
                429 -> TtsException.Kind.RATE_LIMITED
                408, in 500..599 -> TtsException.Kind.SERVER
                else -> TtsException.Kind.REJECTED
            }
            // Заголовок в секундах; Google вместо него кладёт "retryDelay": "31s" в тело.
            val seconds = retryAfter?.toLongOrNull()
                ?: RETRY_DELAY.find(body)?.groupValues?.get(1)?.toDoubleOrNull()?.toLong()
            return TtsException(kind, message, seconds?.times(1000))
        }

        private val RETRY_DELAY = Regex("\"retryDelay\"\\s*:\\s*\"(\\d+(?:\\.\\d+)?)s\"")

        private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    }
}
