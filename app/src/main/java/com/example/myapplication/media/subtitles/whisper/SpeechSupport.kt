package com.example.myapplication.media.subtitles.whisper

import com.example.myapplication.data.ai.byok.ByokRoute
import com.example.myapplication.network.AppJson
import java.net.URI
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Как звук уходит провайдеру. */
internal enum class SpeechKind {
    /** OpenRouter: JSON с `input_audio` в base64. */
    OPENROUTER_JSON,

    /** OpenAI-совместимый `/audio/transcriptions`: WAV файлом в multipart. */
    MULTIPART,

    /** Gemini: `generateContent` со звуком в `inlineData`, ответ — JSON-массив реплик. */
    GEMINI,
}

internal data class SpeechTarget(val kind: SpeechKind, val model: String)

/**
 * Какие ключи умеют распознавать речь и на какой модели. Выбор по хосту адреса подключения: так подходят и ключи
 * из AI Connect, и старого хранилища, а свой адрес (локальный сервер, прокси) сюда не попадает.
 * У Anthropic API распознавания речи нет — такой ключ не подходит, о чём и честно сказано в интерфейсе.
 * Порядок строк — предпочтение: раньше стоит тот, что быстрее и дешевле отдаёт метки времени.
 */
internal object SpeechSupport {
    private class Entry(val host: String, val target: SpeechTarget)

    private const val GEMINI_DEFAULT = "gemini-2.5-flash"

    private val entries = listOf(
        Entry("openrouter.ai", SpeechTarget(SpeechKind.OPENROUTER_JSON, "openai/whisper-large-v3-turbo")),
        Entry("api.groq.com", SpeechTarget(SpeechKind.MULTIPART, "whisper-large-v3-turbo")),
        Entry("api.openai.com", SpeechTarget(SpeechKind.MULTIPART, "whisper-1")),
        Entry("api.together.xyz", SpeechTarget(SpeechKind.MULTIPART, "openai/whisper-large-v3")),
        Entry("api.deepinfra.com", SpeechTarget(SpeechKind.MULTIPART, "openai/whisper-large-v3-turbo")),
        Entry("api.mistral.ai", SpeechTarget(SpeechKind.MULTIPART, "voxtral-mini-latest")),
        Entry("generativelanguage.googleapis.com", SpeechTarget(SpeechKind.GEMINI, GEMINI_DEFAULT)),
    )

    private fun host(baseUrl: String): String? =
        runCatching { URI(baseUrl.trim()).host }.getOrNull()?.lowercase(Locale.ROOT)

    private fun entry(baseUrl: String): Entry? = host(baseUrl)?.let { h -> entries.firstOrNull { it.host == h } }

    /** Модель для распознавания на этом адресе; null — провайдер речь не распознаёт. У Gemini годится любая его модель. */
    fun target(baseUrl: String, routeModel: String): SpeechTarget? {
        val e = entry(baseUrl) ?: return null
        if (e.target.kind == SpeechKind.GEMINI) {
            val own = routeModel.removePrefix("models/").takeIf { it.startsWith("gemini") && !it.contains("image") }
            return SpeechTarget(SpeechKind.GEMINI, own ?: GEMINI_DEFAULT)
        }
        return e.target
    }

    /** Лучшее подключение для распознавания речи, или null, если подходящего ключа нет. */
    fun pick(routes: List<ByokRoute>): Pair<ByokRoute, SpeechTarget>? = routes
        .mapNotNull { r -> target(r.config.baseUrl, r.model)?.let { r to it } }
        .minByOrNull { (r, _) -> entries.indexOfFirst { it.host == host(r.config.baseUrl) } }

    /**
     * Ответ Gemini → реплики. Модель просили вернуть JSON-массив `[{"start","end","text"}]` в секундах, но она может
     * обернуть его в ``` или вернуть просто текст: тогда одна реплика на весь кусок.
     */
    fun parseGeminiCues(answer: String, lengthMs: Long): List<SubtitleCue> {
        val cleaned = answer.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val array = runCatching { AppJson.parseToJsonElement(cleaned) as? JsonArray }.getOrNull()
        val cues = array.orEmpty().mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val text = o["text"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val start = o["start"]?.jsonPrimitive?.doubleOrNull?.let { (it * 1000).toLong() } ?: return@mapNotNull null
            val end = o["end"]?.jsonPrimitive?.doubleOrNull?.let { (it * 1000).toLong() } ?: (start + 2_000)
            SubtitleCue(start.coerceIn(0, lengthMs), end.coerceIn(start, lengthMs.coerceAtLeast(start)), text)
        }
        if (cues.isNotEmpty()) return cues
        val plain = cleaned.takeIf { it.isNotEmpty() && array == null } ?: return emptyList()
        return listOf(SubtitleCue(0, lengthMs, plain))
    }
}
