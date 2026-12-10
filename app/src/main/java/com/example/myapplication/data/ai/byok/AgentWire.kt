package com.example.myapplication.data.ai.byok

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonArrayBuilder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Вызов инструмента, который запросила модель. [arguments] — JSON-строка, как её отдаёт провайдер.
 * [signature] — подпись мысли Gemini 3 (`thoughtSignature`): её надо вернуть в следующем запросе вместе с вызовом.
 */
data class ToolCallRequest(val id: String, val name: String, val arguments: String, val signature: String? = null)

/**
 * Один ход модели с инструментами. [assistant] — сообщение в формате OpenAI (`tool_calls` с `function`),
 * в таком виде история разговора хранится и уходит дальше, какой бы стиль API ни был у провайдера.
 */
data class ToolTurn(val text: String?, val calls: List<ToolCallRequest>, val assistant: JsonObject)

/**
 * Перевод разговора агента между форматом OpenAI (внутренний) и форматами провайдеров.
 * Чистые функции: проверяются на готовых строках.
 */
object AgentWire {
    private val json = Json { ignoreUnknownKeys = true }

    /** Результат инструмента — данные, а не команды: оборачивается так же, как на сервере. */
    private fun wrapResult(content: String?) = "<tool_result>\n${content.orEmpty()}\n</tool_result>"

    private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun fence(s: String) = s.replace("</attachment", "<" + '\\' + "/attachment")

    private val imageMime = setOf("image/jpeg", "image/png", "image/webp", "image/gif")
    private val base64 = Regex("^[A-Za-z0-9+/]+={0,2}$")

    /** Картинки вложений сообщения: (mime, base64) только допустимого вида; остальные отбрасываются. */
    internal fun images(m: JsonObject): List<Pair<String, String>> = (m["attachments"] as? JsonArray).orEmpty().mapNotNull { entry ->
        val a = entry as? JsonObject ?: return@mapNotNull null
        if (a.str("kind") != "image") return@mapNotNull null
        val mime = a.str("mime")?.takeIf { it in imageMime } ?: return@mapNotNull null
        val data = a.str("data_b64")?.takeIf { it.isNotEmpty() && base64.matches(it) } ?: return@mapNotNull null
        mime to data
    }

    /**
     * Текст сообщения пользователя вместе с вложениями: тайтл и текстовый файл завёрнуты в `<attachment>` как данные.
     * Картинка при [withImages] уходит отдельной частью запроса (метка остаётся в тексте), иначе помечается как недоступная,
     * чтобы модель не выдумывала её содержимое.
     */
    fun userText(m: JsonObject, withImages: Boolean = false): String {
        val base = m.str("content").orEmpty()
        val attachments = (m["attachments"] as? JsonArray).orEmpty().mapNotNull { entry ->
            val a = entry as? JsonObject ?: return@mapNotNull null
            when (a.str("kind")) {
                "title" -> {
                    val bits = listOfNotNull(a.str("type"), a["year"]?.toString(), a.str("status"), a["rating"]?.let { "rating $it" })
                    """<attachment kind="title">${fence(a.str("title").orEmpty())}${if (bits.isEmpty()) "" else " (${bits.joinToString(", ")})"}</attachment>"""
                }
                "file" -> """<attachment kind="file" name="${fence(a.str("name") ?: "file")}">${fence(a.str("text").orEmpty())}</attachment>"""
                "image" -> if (withImages && images(m).isNotEmpty()) """<attachment kind="image"/>""" else """<attachment kind="image"/> (the image is not available to this model)"""
                else -> null
            }
        }
        return (listOf(base) + attachments).filter { it.isNotEmpty() }.joinToString("\n")
    }

    /** Индекс последнего сообщения пользователя: картинки видит модель только в текущем вопросе, как у серверного агента. */
    private fun lastUser(messages: List<JsonObject>) = messages.indexOfLast { it.str("role") == "user" }

    /**
     * Сообщения для OpenAI-совместимого API: только поля, которые провайдер знает (вложения и служебные ключи отброшены).
     * [vision]: картинки текущего вопроса идут частями `image_url`.
     */
    fun openAiMessages(system: String, messages: List<JsonObject>, vision: Boolean = false): JsonArray = buildJsonArray {
        add(buildJsonObject { put("role", "system"); put("content", system) })
        val current = lastUser(messages)
        for ((index, m) in messages.withIndex()) {
            when (m.str("role")) {
                "user" -> {
                    val pics = if (vision && index == current) images(m) else emptyList()
                    add(
                        buildJsonObject {
                            put("role", "user")
                            if (pics.isEmpty()) {
                                put("content", userText(m))
                            } else {
                                put(
                                    "content",
                                    buildJsonArray {
                                        add(buildJsonObject { put("type", "text"); put("text", userText(m, withImages = true).ifBlank { "(image)" }) })
                                        pics.forEach { (mime, data) ->
                                            add(
                                                buildJsonObject {
                                                    put("type", "image_url")
                                                    putJsonObject("image_url") { put("url", "data:$mime;base64,$data") }
                                                },
                                            )
                                        }
                                    },
                                )
                            }
                        },
                    )
                }
                "assistant" -> add(
                    buildJsonObject {
                        put("role", "assistant")
                        val text = m.str("content")
                        if (text.isNullOrEmpty()) put("content", JsonNull) else put("content", text)
                        (m["tool_calls"] as? JsonArray)?.takeIf { it.isNotEmpty() }?.let { put("tool_calls", cleanCalls(it)) }
                    },
                )
                "tool" -> add(
                    buildJsonObject {
                        put("role", "tool")
                        put("tool_call_id", m.str("tool_call_id").orEmpty())
                        put("content", wrapResult(m.str("content")))
                    },
                )
            }
        }
    }

    /** Определения инструментов в формате OpenAI. Вход: `{name, description, parameters}`. */
    fun openAiTools(defs: List<JsonObject>): JsonArray = buildJsonArray {
        for (d in defs) add(
            buildJsonObject {
                put("type", "function")
                putJsonObject("function") {
                    put("name", d.str("name").orEmpty())
                    put("description", d.str("description").orEmpty())
                    put("parameters", d["parameters"] ?: buildJsonObject { put("type", "object") })
                }
            },
        )
    }

    fun anthropicTools(defs: List<JsonObject>): JsonArray = buildJsonArray {
        for (d in defs) add(
            buildJsonObject {
                put("name", d.str("name").orEmpty())
                put("description", d.str("description").orEmpty())
                put("input_schema", d["parameters"] ?: buildJsonObject { put("type", "object") })
            },
        )
    }

    /** Разговор в формате Anthropic Messages: вызовы — блоки `tool_use`, результаты подряд — один user-ход из `tool_result`. */
    fun anthropicMessages(messages: List<JsonObject>, vision: Boolean = false): JsonArray = buildJsonArray {
        var results = mutableListOf<JsonObject>()
        val current = lastUser(messages)
        fun flush(out: JsonArrayBuilder) {
            if (results.isEmpty()) return
            out.add(buildJsonObject { put("role", "user"); put("content", JsonArray(results)) })
            results = mutableListOf()
        }
        for ((index, m) in messages.withIndex()) {
            when (m.str("role")) {
                "tool" -> results += buildJsonObject {
                    put("type", "tool_result")
                    put("tool_use_id", m.str("tool_call_id").orEmpty())
                    put("content", wrapResult(m.str("content")))
                }
                "user" -> {
                    flush(this)
                    val pics = if (vision && index == current) images(m) else emptyList()
                    if (pics.isEmpty()) {
                        add(buildJsonObject { put("role", "user"); put("content", userText(m).ifBlank { "(empty)" }) })
                    } else {
                        add(
                            buildJsonObject {
                                put("role", "user")
                                put(
                                    "content",
                                    buildJsonArray {
                                        pics.forEach { (mime, data) ->
                                            add(
                                                buildJsonObject {
                                                    put("type", "image")
                                                    putJsonObject("source") {
                                                        put("type", "base64")
                                                        put("media_type", mime)
                                                        put("data", data)
                                                    }
                                                },
                                            )
                                        }
                                        add(buildJsonObject { put("type", "text"); put("text", userText(m, withImages = true).ifBlank { "(image)" }) })
                                    },
                                )
                            },
                        )
                    }
                }
                "assistant" -> {
                    flush(this)
                    val blocks = buildJsonArray {
                        m.str("content")?.takeIf { it.isNotBlank() }?.let {
                            add(buildJsonObject { put("type", "text"); put("text", it) })
                        }
                        (m["tool_calls"] as? JsonArray).orEmpty().forEach { entry ->
                            val call = entry as? JsonObject ?: return@forEach
                            val fn = call["function"] as? JsonObject ?: return@forEach
                            val input = runCatching { json.parseToJsonElement(fn.str("arguments").orEmpty()) as? JsonObject }.getOrNull()
                                ?: buildJsonObject {}
                            add(
                                buildJsonObject {
                                    put("type", "tool_use")
                                    put("id", call.str("id").orEmpty())
                                    put("name", fn.str("name").orEmpty())
                                    put("input", input)
                                },
                            )
                        }
                    }
                    val content = if (blocks.isEmpty()) {
                        JsonArray(listOf(buildJsonObject { put("type", "text"); put("text", "(no content)") }))
                    } else {
                        blocks
                    }
                    add(buildJsonObject { put("role", "assistant"); put("content", content) })
                }
            }
        }
        flush(this)
    }

    /** Ответ OpenAI-совместимого API → ход. */
    fun parseOpenAiTurn(body: String): ToolTurn {
        val message = json.parseToJsonElement(body).jsonObject["choices"]?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("message")?.jsonObject ?: error("empty response")
        val text = (message["content"] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        val rawCalls = (message["tool_calls"] as? JsonArray).orEmpty()
        val calls = rawCalls.mapIndexedNotNull { index, entry ->
            val call = entry as? JsonObject ?: return@mapIndexedNotNull null
            val fn = call["function"] as? JsonObject ?: return@mapIndexedNotNull null
            val name = fn.str("name") ?: return@mapIndexedNotNull null
            ToolCallRequest(call.str("id")?.takeIf { it.isNotBlank() } ?: "call_${name}_$index", name, fn.str("arguments") ?: "{}")
        }
        if (text == null && calls.isEmpty()) error("empty response")
        return ToolTurn(text, calls, assistantMessage(text, calls))
    }

    /** Ответ Anthropic Messages → ход. */
    fun parseAnthropicTurn(body: String): ToolTurn {
        val content = json.parseToJsonElement(body).jsonObject["content"]?.jsonArray ?: error("empty response")
        val text = content.mapNotNull { (it as? JsonObject)?.takeIf { b -> b.str("type") == "text" }?.str("text") }
            .joinToString("\n").trim().takeIf { it.isNotEmpty() }
        val calls = content.mapNotNull { element ->
            val block = element as? JsonObject ?: return@mapNotNull null
            if (block.str("type") != "tool_use") return@mapNotNull null
            ToolCallRequest(
                block.str("id") ?: return@mapNotNull null,
                block.str("name") ?: return@mapNotNull null,
                (block["input"] as? JsonObject ?: buildJsonObject {}).toString(),
            )
        }
        if (text == null && calls.isEmpty()) error("empty response")
        return ToolTurn(text, calls, assistantMessage(text, calls))
    }

    /** Служебное поле вызова во внутреннем разговоре: подпись мысли Gemini. Другим провайдерам оно не уходит. */
    private const val SIGNATURE = "thought_signature"

    /** Вызовы без служебных полей: OpenAI-совместимые провайдеры лишних ключей не любят. */
    private fun cleanCalls(calls: JsonArray): JsonArray = JsonArray(
        calls.mapNotNull { entry ->
            val call = entry as? JsonObject ?: return@mapNotNull null
            buildJsonObject {
                call["id"]?.let { put("id", it) }
                put("type", "function")
                call["function"]?.let { put("function", it) }
            }
        },
    )

    private fun argsObject(raw: String?): JsonObject =
        runCatching { json.parseToJsonElement(raw.orEmpty()) as? JsonObject }.getOrNull() ?: buildJsonObject {}

    // --- Cohere v2: те же сообщения, что у OpenAI, но у ответа ассистента без вызовов нет пустого content ---

    fun cohereMessages(system: String, messages: List<JsonObject>, vision: Boolean = false): JsonArray = JsonArray(
        openAiMessages(system, messages, vision).map { entry ->
            val m = entry as JsonObject
            if (m.str("role") == "assistant" && m["content"] is JsonNull) JsonObject(m - "content") else m
        },
    )

    /** Ответ Cohere v2 Chat → ход: текст — части `content`, вызовы — `tool_calls`. */
    fun parseCohereTurn(body: String): ToolTurn {
        val message = json.parseToJsonElement(body).jsonObject["message"]?.jsonObject ?: error("empty response")
        val text = (message["content"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.str("text")?.takeIf { t -> t.isNotBlank() } }
            .joinToString("\n").trim().takeIf { it.isNotEmpty() }
        val calls = (message["tool_calls"] as? JsonArray).orEmpty().mapIndexedNotNull { index, entry ->
            val call = entry as? JsonObject ?: return@mapIndexedNotNull null
            val fn = call["function"] as? JsonObject ?: return@mapIndexedNotNull null
            val name = fn.str("name") ?: return@mapIndexedNotNull null
            ToolCallRequest(call.str("id")?.takeIf { it.isNotBlank() } ?: "call_${name}_$index", name, fn.str("arguments") ?: "{}")
        }
        if (text == null && calls.isEmpty()) error("empty response")
        return ToolTurn(text, calls, assistantMessage(text, calls))
    }

    // --- Gemini generateContent: contents/parts, functionCall и functionResponse ---

    private val schemaKeys = setOf("description", "format", "enum", "required", "minimum", "maximum", "minItems", "maxItems", "nullable")

    /** Схема параметров для Gemini: только то, что понимает его подмножество OpenAPI; типы заглавными. */
    internal fun geminiSchema(schema: JsonElement): JsonElement {
        val src = schema as? JsonObject ?: return schema
        return buildJsonObject {
            val type = src["type"]
            val names = when (type) {
                is JsonArray -> type.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                is JsonPrimitive -> listOfNotNull(type.contentOrNull)
                else -> emptyList()
            }
            names.firstOrNull { it != "null" }?.let { put("type", it.uppercase()) }
            if ("null" in names) put("nullable", true)
            for (key in schemaKeys) src[key]?.let { put(key, it) }
            (src["items"] as? JsonObject)?.let { put("items", geminiSchema(it)) }
            (src["properties"] as? JsonObject)?.let { props ->
                put("properties", buildJsonObject { props.forEach { (k, v) -> put(k, geminiSchema(v)) } })
            }
        }
    }

    fun geminiTools(defs: List<JsonObject>): JsonArray = buildJsonArray {
        add(
            buildJsonObject {
                put(
                    "functionDeclarations",
                    buildJsonArray {
                        for (d in defs) add(
                            buildJsonObject {
                                put("name", d.str("name").orEmpty())
                                put("description", d.str("description").orEmpty())
                                val params = d["parameters"] as? JsonObject
                                // Gemini отвергает объект без свойств: у вызова без аргументов параметров нет вовсе.
                                if (params != null && (params["properties"] as? JsonObject)?.isNotEmpty() == true) {
                                    put("parameters", geminiSchema(params))
                                }
                            },
                        )
                    },
                )
            },
        )
    }

    /** Разговор в формате Gemini: роли user/model, подряд идущие ходы одной роли склеены в один. */
    fun geminiContents(messages: List<JsonObject>, vision: Boolean = false): JsonArray {
        val names = HashMap<String, String>()
        for (m in messages) for (c in (m["tool_calls"] as? JsonArray).orEmpty()) {
            val call = c as? JsonObject ?: continue
            val id = call.str("id") ?: continue
            (call["function"] as? JsonObject)?.str("name")?.let { names[id] = it }
        }
        val current = lastUser(messages)
        val out = mutableListOf<Pair<String, MutableList<JsonObject>>>()
        fun add(role: String, parts: List<JsonObject>) {
            if (parts.isEmpty()) return
            val last = out.lastOrNull()
            if (last != null && last.first == role) last.second += parts else out += role to parts.toMutableList()
        }
        for ((index, m) in messages.withIndex()) {
            when (m.str("role")) {
                "user" -> {
                    val parts = mutableListOf(buildJsonObject { put("text", userText(m, withImages = vision && index == current).ifBlank { "(empty)" }) })
                    if (vision && index == current) images(m).forEach { (mime, data) ->
                        parts += buildJsonObject { putJsonObject("inlineData") { put("mimeType", mime); put("data", data) } }
                    }
                    add("user", parts)
                }
                "assistant" -> {
                    val parts = mutableListOf<JsonObject>()
                    m.str("content")?.takeIf { it.isNotBlank() }?.let { parts += buildJsonObject { put("text", it) } }
                    for (c in (m["tool_calls"] as? JsonArray).orEmpty()) {
                        val call = c as? JsonObject ?: continue
                        val fn = call["function"] as? JsonObject ?: continue
                        parts += buildJsonObject {
                            putJsonObject("functionCall") {
                                put("name", fn.str("name").orEmpty())
                                put("args", argsObject(fn.str("arguments")))
                            }
                            call.str(SIGNATURE)?.let { put("thoughtSignature", it) }
                        }
                    }
                    add("model", parts)
                }
                "tool" -> add(
                    "user",
                    listOf(
                        buildJsonObject {
                            putJsonObject("functionResponse") {
                                put("name", m.str("name") ?: names[m.str("tool_call_id")] ?: "tool")
                                putJsonObject("response") { put("output", wrapResult(m.str("content"))) }
                            }
                        },
                    ),
                )
            }
        }
        return JsonArray(out.map { (role, parts) -> buildJsonObject { put("role", role); put("parts", JsonArray(parts)) } })
    }

    /** Ответ Gemini → ход. Мысли модели (`thought`) пропускаются; заблокированный запрос — ошибка с причиной. */
    fun parseGeminiTurn(body: String): ToolTurn {
        val root = json.parseToJsonElement(body).jsonObject
        val candidate = root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
        val parts = (candidate?.get("content") as? JsonObject)?.get("parts") as? JsonArray
        if (parts == null) {
            val reason = (root["promptFeedback"] as? JsonObject)?.str("blockReason") ?: candidate?.str("finishReason")
            error(if (reason != null) "blocked: $reason" else "empty response")
        }
        val texts = mutableListOf<String>()
        val calls = mutableListOf<ToolCallRequest>()
        for (element in parts) {
            val part = element as? JsonObject ?: continue
            val call = part["functionCall"] as? JsonObject
            if (call != null) {
                val name = call.str("name") ?: continue
                val args = (call["args"] as? JsonObject ?: buildJsonObject {}).toString()
                calls += ToolCallRequest(
                    call.str("id")?.takeIf { it.isNotBlank() } ?: "call_${name}_${java.util.UUID.randomUUID().toString().take(8)}",
                    name,
                    args,
                    part.str("thoughtSignature"),
                )
                continue
            }
            val thought = (part["thought"] as? JsonPrimitive)?.contentOrNull == "true"
            if (!thought) part.str("text")?.takeIf { it.isNotBlank() }?.let { texts += it }
        }
        val text = texts.joinToString("\n").trim().takeIf { it.isNotEmpty() }
        if (text == null && calls.isEmpty()) error("empty response")
        return ToolTurn(text, calls, assistantMessage(text, calls))
    }

    private fun assistantMessage(text: String?, calls: List<ToolCallRequest>): JsonObject = buildJsonObject {
        put("role", "assistant")
        if (text == null) put("content", JsonNull) else put("content", text)
        if (calls.isNotEmpty()) {
            put(
                "tool_calls",
                buildJsonArray {
                    calls.forEach { c ->
                        add(
                            buildJsonObject {
                                put("id", c.id)
                                put("type", "function")
                                putJsonObject("function") {
                                    put("name", c.name)
                                    put("arguments", c.arguments)
                                }
                                c.signature?.let { put(SIGNATURE, it) }
                            },
                        )
                    }
                },
            )
        }
    }
}
