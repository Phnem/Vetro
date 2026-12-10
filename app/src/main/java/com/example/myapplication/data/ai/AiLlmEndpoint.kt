package com.example.myapplication.data.ai

import com.example.myapplication.data.ai.byok.AgentWire
import com.example.myapplication.data.ai.byok.ModelCatalogParser
import com.example.myapplication.data.ai.byok.ModelInfo
import com.example.myapplication.data.ai.byok.ProbeOutcome
import com.example.myapplication.data.ai.byok.ToolTurn
import com.example.myapplication.data.ai.byok.classifyFailure
import com.example.myapplication.utils.runSuspendCatching
import com.example.myapplication.network.AppJson
import io.ktor.client.HttpClient
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/**
 * Универсальный клиент к любому [AiProvider]: валидация ключа, текстовый и мультимодальный
 * (image) чат. Инкапсулирует различия 4 форматов API ([AiApiStyle]) и 3 схем авторизации
 * ([AiAuthScheme]) — вызывающий код (Visual Search, дубляж названий, fallback-роутер)
 * работает с единым интерфейсом.
 *
 * HTTP — тот же Ktor [HttpClient], что и в остальной сети (см. coreNetworkModule);
 * `expectSuccess` не включён, поэтому статус проверяется вручную.
 */
class AiLlmEndpoint(
    private val httpClient: HttpClient,
) {
    private val json = AppJson

    /**
     * Проверка работоспособности ключа «дешёвым» запросом (список моделей) — без расхода токенов.
     * 2xx => ключ рабочий; 401/403 => недействителен.
     */
    suspend fun validateApiKey(provider: AiProvider, apiKey: String): Result<Unit> = runSuspendCatching {
        val key = apiKey.trim()
        require(key.isNotEmpty()) { "Empty API key" }
        val config = provider.endpointConfig
        val response = httpClient.get(config.modelsUrl()) { applyAuth(config, key) }
        ensureSuccess(response)
    }

    /**
     * Read-only проверка подключения с разбором статуса: 401 — ключ не принят, 403 и 429 — не доказывают
     * недействительность, 5xx и сеть — временные ошибки. Редиректы не выполняются: ключ уходит только
     * на проверенный адрес. Платных запросов не делает.
     */
    suspend fun probe(config: EndpointConfig, apiKey: String): ProbeOutcome {
        val key = apiKey.trim()
        if (key.isEmpty() && !config.keyOptional) return ProbeOutcome.Rejected
        return try {
            val response = httpClient.get(config.modelsUrl()) { applyAuth(config, key) }
            classifyStatus(response)
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (e: Throwable) {
            classifyFailure(e)
        }
    }

    /**
     * Полный список моделей, доступных этому подключению, с пагинацией (не больше [MAX_MODEL_PAGES] страниц).
     * Список публичного каталога сюда не подмешивается: он не доказывает доступ.
     */
    suspend fun listModels(config: EndpointConfig, apiKey: String): Result<List<ModelInfo>> = runSuspendCatching {
        val key = apiKey.trim()
        require(key.isNotEmpty() || config.keyOptional) { "Empty API key" }
        val all = LinkedHashMap<String, ModelInfo>()
        var token: String? = null
        for (page in 0 until MAX_MODEL_PAGES) {
            val response = httpClient.get(config.modelsUrl()) {
                applyAuth(config, key)
                pageParameters(config.apiStyle, token)
            }
            val text = response.bodyAsText()
            ensureSuccess(response, text)
            val parsed = ModelCatalogParser.parsePage(config.apiStyle, text)
            parsed.models.forEach { all.putIfAbsent(it.id, it) }
            token = parsed.nextToken ?: break
        }
        all.values.toList()
    }

    private fun io.ktor.client.request.HttpRequestBuilder.pageParameters(style: AiApiStyle, token: String?) {
        when (style) {
            AiApiStyle.OPENAI -> Unit
            AiApiStyle.ANTHROPIC -> {
                parameter("limit", PAGE_SIZE)
                token?.let { parameter("after_id", it) }
            }
            AiApiStyle.GEMINI -> {
                parameter("pageSize", PAGE_SIZE)
                token?.let { parameter("pageToken", it) }
            }
            AiApiStyle.COHERE -> {
                parameter("page_size", PAGE_SIZE)
                token?.let { parameter("page_token", it) }
            }
        }
    }

    /** Текстовый запрос. Возвращает сырой текст ответа модели. */
    suspend fun completeText(
        provider: AiProvider,
        apiKey: String,
        userPrompt: String,
        systemPrompt: String? = null,
        jsonMode: Boolean = false,
        maxTokens: Int = DEFAULT_MAX_TOKENS,
        model: String = provider.defaultModel,
    ): Result<String> =
        completeText(provider.endpointConfig, apiKey, userPrompt, systemPrompt, jsonMode, maxTokens, model)

    /** То же для произвольного подключения; [model] обязателен, если у конфигурации нет модели по умолчанию. */
    suspend fun completeText(
        config: EndpointConfig,
        apiKey: String,
        userPrompt: String,
        systemPrompt: String? = null,
        jsonMode: Boolean = false,
        maxTokens: Int = DEFAULT_MAX_TOKENS,
        model: String? = config.defaultModel,
    ): Result<String> = runSuspendCatching {
        val key = apiKey.trim()
        require(key.isNotEmpty() || config.keyOptional) { "Empty API key" }
        val useModel = requireNotNull(model?.takeIf { it.isNotBlank() }) { "${config.label}: no model selected" }
        val body = buildChatBody(config.apiStyle, useModel, systemPrompt, userPrompt, null, null, jsonMode, maxTokens)
        postChat(config, key, useModel, body)
    }

    /**
     * Мультимодальный запрос (текст + изображение). Только для vision-capable провайдеров
     * ([AiProvider.supportsVision]); иначе — ошибка.
     */
    suspend fun completeWithImage(
        provider: AiProvider,
        apiKey: String,
        userPrompt: String,
        imageBase64: String,
        mimeType: String,
        systemPrompt: String? = null,
        jsonMode: Boolean = false,
        maxTokens: Int = DEFAULT_MAX_TOKENS,
    ): Result<String> = completeWithImage(
        provider.endpointConfig, apiKey, provider.effectiveVisionModel,
        userPrompt, imageBase64, mimeType, systemPrompt, jsonMode, maxTokens,
    )

    /** То же для произвольного подключения: [model] должна принимать изображения (решает вызывающий). */
    suspend fun completeWithImage(
        config: EndpointConfig,
        apiKey: String,
        model: String?,
        userPrompt: String,
        imageBase64: String,
        mimeType: String,
        systemPrompt: String? = null,
        jsonMode: Boolean = false,
        maxTokens: Int = DEFAULT_MAX_TOKENS,
    ): Result<String> = runSuspendCatching {
        require(config.supportsVision) { "${config.label} does not support image input" }
        val key = apiKey.trim()
        require(key.isNotEmpty() || config.keyOptional) { "Empty API key" }
        val useModel = requireNotNull(model?.takeIf { it.isNotBlank() }) { "${config.label}: no model selected" }
        val body = buildChatBody(config.apiStyle, useModel, systemPrompt, userPrompt, imageBase64, mimeType, jsonMode, maxTokens)
        postChat(config, key, useModel, body)
    }

    /**
     * Ход разговора с инструментами. Поддержаны все четыре семейства: OpenAI-совместимые API, Anthropic Messages,
     * Gemini generateContent и Cohere v2 Chat; перевод разговора и ответа — в [AgentWire].
     * [messages] — разговор в формате OpenAI, [tools] — `{name, description, parameters}`.
     */
    suspend fun chatTurn(
        config: EndpointConfig,
        apiKey: String,
        model: String?,
        system: String,
        messages: List<JsonObject>,
        tools: List<JsonObject>,
        maxTokens: Int = DEFAULT_MAX_TOKENS,
        vision: Boolean = false,
    ): Result<ToolTurn> = runSuspendCatching {
        val key = apiKey.trim()
        require(key.isNotEmpty() || config.keyOptional) { "Empty API key" }
        val useModel = requireNotNull(model?.takeIf { it.isNotBlank() }) { "${config.label}: no model selected" }
        val body = when (config.apiStyle) {
            AiApiStyle.OPENAI -> buildJsonObject {
                put("model", useModel)
                put("messages", AgentWire.openAiMessages(system, messages, vision))
                if (tools.isNotEmpty()) {
                    put("tools", AgentWire.openAiTools(tools))
                    put("tool_choice", "auto")
                }
            }
            AiApiStyle.ANTHROPIC -> buildJsonObject {
                put("model", useModel)
                put("max_tokens", maxTokens)
                put("system", system)
                put("messages", AgentWire.anthropicMessages(messages, vision))
                if (tools.isNotEmpty()) put("tools", AgentWire.anthropicTools(tools))
            }
            AiApiStyle.GEMINI -> buildJsonObject {
                put("contents", AgentWire.geminiContents(messages, vision))
                putJsonObject("systemInstruction") {
                    putJsonArray("parts") { add(buildJsonObject { put("text", system) }) }
                }
                if (tools.isNotEmpty()) put("tools", AgentWire.geminiTools(tools))
                putJsonObject("generationConfig") {
                    // Мысли тратят тот же бюджет: запас больше, чем у обычного ответа. Flash 2.5 мысли можно выключить, Pro нет.
                    put("maxOutputTokens", maxTokens.coerceAtLeast(2048))
                    if (useModel.contains("2.5") && !useModel.contains("pro")) {
                        putJsonObject("thinkingConfig") { put("thinkingBudget", 0) }
                    }
                }
            }
            AiApiStyle.COHERE -> buildJsonObject {
                put("model", useModel)
                put("messages", AgentWire.cohereMessages(system, messages, vision))
                put("max_tokens", maxTokens)
                if (tools.isNotEmpty()) put("tools", AgentWire.openAiTools(tools))
            }
        }
        val text = postRaw(config, key, useModel, body)
        when (config.apiStyle) {
            AiApiStyle.ANTHROPIC -> AgentWire.parseAnthropicTurn(text)
            AiApiStyle.GEMINI -> AgentWire.parseGeminiTurn(text)
            AiApiStyle.COHERE -> AgentWire.parseCohereTurn(text)
            AiApiStyle.OPENAI -> AgentWire.parseOpenAiTurn(text)
        }
    }

    /**
     * Распознавание речи через OpenAI-совместимый `/audio/transcriptions` (OpenAI, Groq): multipart, WAV.
     * Возвращает сырое тело `verbose_json`; разбирает его вызывающий.
     */
    suspend fun transcribeAudio(
        config: EndpointConfig,
        apiKey: String,
        model: String,
        wav: ByteArray,
        language: String?,
        words: Boolean,
    ): Result<String> = runSuspendCatching {
        val key = apiKey.trim()
        require(key.isNotEmpty() || config.keyOptional) { "Empty API key" }
        val response = httpClient.submitFormWithBinaryData(
            url = "${config.baseUrl}/audio/transcriptions",
            formData = formData {
                append("model", model)
                append("response_format", "verbose_json")
                append("timestamp_granularities[]", if (words) "word" else "segment")
                language?.let { append("language", it) }
                append(
                    "file", wav,
                    Headers.build {
                        append(HttpHeaders.ContentType, "audio/wav")
                        append(HttpHeaders.ContentDisposition, "filename=\"audio.wav\"")
                    },
                )
            },
        ) { applyAuth(config, key) }
        val text = response.bodyAsText()
        ensureSuccess(response, text)
        text
    }

    /**
     * Распознавание речи через Gemini: звук уходит в `generateContent` как `inlineData`, модель отвечает JSON-массивом
     * реплик с метками времени. Возвращает сырой текст ответа модели; разбирает его вызывающий.
     */
    suspend fun transcribeGemini(
        config: EndpointConfig,
        apiKey: String,
        model: String,
        wav: ByteArray,
        language: String?,
    ): Result<String> = runSuspendCatching {
        val key = apiKey.trim()
        require(key.isNotEmpty()) { "Empty API key" }
        val hint = language?.let { " The language is \"$it\"." }.orEmpty()
        val body = buildJsonObject {
            putJsonArray("contents") {
                add(
                    buildJsonObject {
                        put("role", "user")
                        putJsonArray("parts") {
                            add(
                                buildJsonObject {
                                    put(
                                        "text",
                                        "Transcribe the speech in this audio verbatim, in the language spoken.$hint " +
                                            "Return only a JSON array of segments: [{\"start\": seconds, \"end\": seconds, \"text\": \"...\"}], " +
                                            "with start and end in seconds from the beginning of this audio. No commentary.",
                                    )
                                },
                            )
                            add(
                                buildJsonObject {
                                    putJsonObject("inlineData") {
                                        put("mimeType", "audio/wav")
                                        put("data", java.util.Base64.getEncoder().encodeToString(wav))
                                    }
                                },
                            )
                        }
                    },
                )
            }
            putJsonObject("generationConfig") {
                put("responseMimeType", "application/json")
                put("maxOutputTokens", 8192)
                if (model.contains("2.5") && !model.contains("pro")) {
                    putJsonObject("thinkingConfig") { put("thinkingBudget", 0) }
                }
            }
        }
        parseChatText(config, postRaw(config, key, model, body))
    }

    // region HTTP

    private suspend fun postChat(
        config: EndpointConfig,
        apiKey: String,
        model: String,
        body: JsonObject,
    ): String = parseChatText(config, postRaw(config, apiKey, model, body))

    private suspend fun postRaw(
        config: EndpointConfig,
        apiKey: String,
        model: String,
        body: JsonObject,
    ): String {
        val url = when (config.apiStyle) {
            AiApiStyle.GEMINI ->
                "${config.baseUrl}/models/$model:generateContent"
            else -> "${config.baseUrl}${config.chatPath}"
        }
        val response = httpClient.post(url) {
            applyAuth(config, apiKey)
            contentType(ContentType.Application.Json)
            setBody(json.encodeToString(JsonElement.serializer(), body))
        }
        val text = response.bodyAsText()
        ensureSuccess(response, text)
        return text
    }

    /** Ключ идёт только заголовком и только на адрес из [config]. Пустой необязательный ключ не шлётся. */
    private fun io.ktor.client.request.HttpRequestBuilder.applyAuth(config: EndpointConfig, apiKey: String) {
        if (apiKey.isEmpty()) {
            if (config.authScheme == AiAuthScheme.X_API_KEY) header("anthropic-version", ANTHROPIC_VERSION)
            return
        }
        when (config.authScheme) {
            AiAuthScheme.BEARER -> header("Authorization", "Bearer $apiKey")
            AiAuthScheme.X_API_KEY -> {
                header("x-api-key", apiKey)
                header("anthropic-version", ANTHROPIC_VERSION)
            }
            AiAuthScheme.GOOG_API_KEY_HEADER -> header(GOOG_API_KEY_HEADER, apiKey)
        }
    }

    private fun ensureSuccess(response: HttpResponse, bodyText: String? = null) {
        val code = response.status.value
        if (code in 200..299) return
        val message = bodyText?.let { extractError(it) }
        val full = "HTTP $code${message?.let { ": $it" }.orEmpty()}"
        if (code == 429) throw AiRateLimitException(parseRetryAfterMs(response, bodyText), full)
        throw AiHttpException(code, full)
    }

    private fun classifyStatus(response: HttpResponse): ProbeOutcome {
        val code = response.status.value
        return when {
            code in 200..299 -> ProbeOutcome.Valid
            code in 300..399 -> ProbeOutcome.Redirected
            code == 401 -> ProbeOutcome.Rejected
            code == 403 -> ProbeOutcome.Restricted
            code == 404 -> ProbeOutcome.NotFound
            code == 429 -> ProbeOutcome.RateLimited(parseRetryAfterMs(response, null))
            code >= 500 -> ProbeOutcome.ServerError(code)
            else -> ProbeOutcome.Other(code)
        }
    }

    /** Задержка до повтора из 429: заголовок `Retry-After` (секунды) или Gemini `RetryInfo.retryDelay`. */
    private fun parseRetryAfterMs(response: HttpResponse, bodyText: String?): Long {
        response.headers["Retry-After"]?.trim()?.toDoubleOrNull()?.let {
            return (it * 1000).toLong().coerceAtLeast(0L)
        }
        return bodyText?.let { extractGeminiRetryDelayMs(it) } ?: DEFAULT_RATE_LIMIT_BACKOFF_MS
    }

    private fun extractGeminiRetryDelayMs(bodyText: String): Long? = runCatching {
        val details = json.parseToJsonElement(bodyText).jsonObject["error"]?.jsonObject
            ?.get("details")?.jsonArray
        details?.firstNotNullOfOrNull { element ->
            val obj = element as? JsonObject ?: return@firstNotNullOfOrNull null
            val type = obj["@type"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (!type.contains("RetryInfo")) return@firstNotNullOfOrNull null
            obj["retryDelay"]?.jsonPrimitive?.contentOrNull?.let { parseDurationMs(it) }
        }
    }.getOrNull()

    /** "7.7s" / "58s" / "676ms" → миллисекунды. */
    private fun parseDurationMs(raw: String): Long? {
        val t = raw.trim()
        val ms = when {
            t.endsWith("ms") -> t.dropLast(2).toDoubleOrNull()
            t.endsWith("s") -> t.dropLast(1).toDoubleOrNull()?.times(1000)
            else -> t.toDoubleOrNull()?.times(1000)
        }
        return ms?.toLong()?.coerceAtLeast(0L)
    }

    private fun extractError(bodyText: String): String? = runCatching {
        val root = json.parseToJsonElement(bodyText).jsonObject
        root["error"]?.let { err ->
            (err as? JsonObject)?.get("message")?.jsonPrimitive?.content
                ?: err.jsonPrimitive.content
        } ?: root["message"]?.jsonPrimitive?.content
    }.getOrNull()

    // endregion

    // region Request body builders

    private fun buildChatBody(
        style: AiApiStyle,
        model: String,
        systemPrompt: String?,
        userPrompt: String,
        imageBase64: String?,
        mimeType: String?,
        jsonMode: Boolean,
        maxTokens: Int,
    ): JsonObject = when (style) {
        AiApiStyle.OPENAI -> buildOpenAiBody(model, systemPrompt, userPrompt, imageBase64, mimeType, jsonMode)
        AiApiStyle.ANTHROPIC -> buildAnthropicBody(model, systemPrompt, userPrompt, imageBase64, mimeType, maxTokens)
        AiApiStyle.GEMINI -> buildGeminiBody(model, systemPrompt, userPrompt, imageBase64, mimeType, jsonMode, maxTokens)
        AiApiStyle.COHERE -> buildCohereBody(model, systemPrompt, userPrompt, jsonMode)
    }

    private fun buildOpenAiBody(
        model: String,
        systemPrompt: String?,
        userPrompt: String,
        imageBase64: String?,
        mimeType: String?,
        jsonMode: Boolean,
    ): JsonObject = buildJsonObject {
        put("model", model)
        putJsonArray("messages") {
            if (systemPrompt != null) {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", systemPrompt)
                })
            }
            add(buildJsonObject {
                put("role", "user")
                if (imageBase64 != null && mimeType != null) {
                    putJsonArray("content") {
                        add(buildJsonObject {
                            put("type", "text")
                            put("text", userPrompt)
                        })
                        add(buildJsonObject {
                            put("type", "image_url")
                            putJsonObject("image_url") {
                                put("url", "data:$mimeType;base64,$imageBase64")
                            }
                        })
                    }
                } else {
                    put("content", userPrompt)
                }
            })
        }
        if (jsonMode) {
            putJsonObject("response_format") { put("type", "json_object") }
        }
    }

    private fun buildAnthropicBody(
        model: String,
        systemPrompt: String?,
        userPrompt: String,
        imageBase64: String?,
        mimeType: String?,
        maxTokens: Int,
    ): JsonObject = buildJsonObject {
        put("model", model)
        put("max_tokens", maxTokens)
        if (systemPrompt != null) put("system", systemPrompt)
        putJsonArray("messages") {
            add(buildJsonObject {
                put("role", "user")
                putJsonArray("content") {
                    if (imageBase64 != null && mimeType != null) {
                        add(buildJsonObject {
                            put("type", "image")
                            putJsonObject("source") {
                                put("type", "base64")
                                put("media_type", mimeType)
                                put("data", imageBase64)
                            }
                        })
                    }
                    add(buildJsonObject {
                        put("type", "text")
                        put("text", userPrompt)
                    })
                }
            })
        }
    }

    private fun buildGeminiBody(
        model: String,
        systemPrompt: String?,
        userPrompt: String,
        imageBase64: String?,
        mimeType: String?,
        jsonMode: Boolean,
        maxTokens: Int,
    ): JsonObject = buildJsonObject {
        putJsonArray("contents") {
            add(buildJsonObject {
                putJsonArray("parts") {
                    add(buildJsonObject { put("text", userPrompt) })
                    if (imageBase64 != null && mimeType != null) {
                        add(buildJsonObject {
                            putJsonObject("inline_data") {
                                put("mime_type", mimeType)
                                put("data", imageBase64)
                            }
                        })
                    }
                }
            })
        }
        if (systemPrompt != null) {
            putJsonObject("systemInstruction") {
                putJsonArray("parts") {
                    add(buildJsonObject { put("text", systemPrompt) })
                }
            }
        }
        // gemini-2.5* по умолчанию тратит budget на thinking и часто отдаёт пустой text.
        putJsonObject("generationConfig") {
            put("maxOutputTokens", maxTokens.coerceAtLeast(512))
            if (model.contains("2.5")) {
                putJsonObject("thinkingConfig") { put("thinkingBudget", 0) }
            }
            if (jsonMode) put("responseMimeType", "application/json")
        }
    }

    private fun buildCohereBody(
        model: String,
        systemPrompt: String?,
        userPrompt: String,
        jsonMode: Boolean,
    ): JsonObject = buildJsonObject {
        put("model", model)
        putJsonArray("messages") {
            if (systemPrompt != null) {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", systemPrompt)
                })
            }
            add(buildJsonObject {
                put("role", "user")
                put("content", userPrompt)
            })
        }
        if (jsonMode) {
            putJsonObject("response_format") { put("type", "json_object") }
        }
    }

    // endregion

    // region Response parsing

    private fun parseChatText(config: EndpointConfig, bodyText: String): String {
        val root = json.parseToJsonElement(bodyText).jsonObject
        val text = when (config.apiStyle) {
            AiApiStyle.OPENAI -> root["choices"]?.jsonArray
                ?.firstOrNull()?.jsonObject
                ?.get("message")?.jsonObject
                ?.get("content")?.jsonPrimitive?.content

            AiApiStyle.ANTHROPIC -> root["content"]?.jsonArray
                ?.firstNonEmptyText()

            AiApiStyle.GEMINI -> root["candidates"]?.jsonArray
                ?.firstOrNull()?.jsonObject
                ?.get("content")?.jsonObject
                ?.get("parts")?.jsonArray
                ?.firstNonThoughtText()

            AiApiStyle.COHERE -> root["message"]?.jsonObject
                ?.get("content")?.jsonArray
                ?.firstNonEmptyText()
        }
        return text?.trim()?.takeIf { it.isNotEmpty() }
            ?: error("${config.label}: empty response")
    }

    /** Первый непустой `text` в массиве content-частей (Anthropic/Gemini/Cohere). */
    private fun JsonArray.firstNonEmptyText(): String? = firstNotNullOfOrNull { element ->
        (element as? JsonObject)?.get("text")?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
    }

    /** Gemini 2.5 может отдавать thought-части — их пропускаем, берём обычный text. */
    private fun JsonArray.firstNonThoughtText(): String? = firstNotNullOfOrNull { element ->
        val obj = element as? JsonObject ?: return@firstNotNullOfOrNull null
        val thought = obj["thought"]?.jsonPrimitive
        val isThought = thought?.booleanOrNull == true ||
            thought?.contentOrNull.equals("true", ignoreCase = true)
        if (isThought) return@firstNotNullOfOrNull null
        obj["text"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
    }

    // endregion

    private companion object {
        const val DEFAULT_MAX_TOKENS = 4096
        const val ANTHROPIC_VERSION = "2023-06-01"
        const val GOOG_API_KEY_HEADER = "x-goog-api-key"
        const val DEFAULT_RATE_LIMIT_BACKOFF_MS = 30_000L
        const val MAX_MODEL_PAGES = 10
        const val PAGE_SIZE = 1000
    }
}

/** Провайдер вернул не-2xx (кроме 429, для него [AiRateLimitException]). Текст как раньше: `HTTP <код>: <сообщение>`. */
class AiHttpException(val code: Int, message: String) : Exception(message)

/** Провайдер вернул HTTP 429 (rate limit / quota). [retryAfterMs] — рекомендованная пауза до повтора. */
class AiRateLimitException(val retryAfterMs: Long, message: String) : Exception(message)
