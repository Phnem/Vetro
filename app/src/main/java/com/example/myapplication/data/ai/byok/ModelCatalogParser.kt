package com.example.myapplication.data.ai.byok

import com.example.myapplication.data.ai.AiApiStyle
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Разбор ответов «список моделей» четырёх семейств API в единый [ModelInfo].
 * Чистые функции без сети. Пропущенное поле остаётся [Cap.UNKNOWN] или null, а не «нет».
 */
object ModelCatalogParser {
    private val json = Json { ignoreUnknownKeys = true }

    fun parsePage(style: AiApiStyle, body: String): ModelPage {
        val root = json.parseToJsonElement(body)
        return when (style) {
            AiApiStyle.OPENAI -> parseOpenAi(root)
            AiApiStyle.ANTHROPIC -> parseAnthropic(root.asObject())
            AiApiStyle.GEMINI -> parseGemini(root.asObject())
            AiApiStyle.COHERE -> parseCohere(root.asObject())
        }
    }

    // region OpenAI-совместимые (OpenAI, OpenRouter, Groq, Together, vLLM, Ollama…)

    private fun parseOpenAi(root: JsonElement): ModelPage {
        val items: JsonArray = when (root) {
            // Together отдаёт голый массив.
            is JsonArray -> root
            is JsonObject -> root.arr("data") ?: root.arr("models") ?: JsonArray(emptyList())
            else -> JsonArray(emptyList())
        }
        val models = items.mapNotNull { (it as? JsonObject)?.let(::openAiModel) }
        return ModelPage(models, nextToken = null)
    }

    private fun openAiModel(o: JsonObject): ModelInfo? {
        val id = o.str("id") ?: o.str("name") ?: return null
        val supported = o.arr("supported_parameters")?.strings()?.toSet()
        val arch = o.obj("architecture")
        val inputs = arch?.arr("input_modalities")?.strings()?.mapNotNull(::modalityOf)?.toSet()
        val embeddings = if (EMBED_ID.containsMatchIn(id)) Cap.YES else Cap.UNKNOWN
        val caps = ModelCapabilities(
            chat = if (embeddings == Cap.YES) Cap.NO else Cap.UNKNOWN,
            tools = supported.capOf("tools"),
            vision = if (inputs != null) yesNo(Modality.IMAGE in inputs) else Cap.UNKNOWN,
            reasoning = supported.capOf("reasoning", "include_reasoning"),
            structuredOutput = supported.capOf("structured_outputs", "response_format"),
            embeddings = embeddings,
        )
        val pricing = o.obj("pricing")?.let { p ->
            val input = p.str("prompt")?.toDoubleOrNull()
            val output = p.str("completion")?.toDoubleOrNull()
            if (input == null && output == null) null else ModelPricing("USD", "token", input, output)
        }
        return ModelInfo(
            id = id,
            name = o.str("name") ?: id,
            developer = o.str("owned_by") ?: id.substringBefore('/', missingDelimiterValue = "").ifBlank { null },
            inputModalities = inputs,
            contextWindow = o.int("context_length") ?: o.int("context_window") ?: o.int("max_model_len"),
            maxOutput = o.obj("top_provider")?.int("max_completion_tokens") ?: o.int("max_completion_tokens"),
            capabilities = caps,
            pricing = pricing,
        )
    }

    // endregion

    // region Anthropic

    private fun parseAnthropic(root: JsonObject): ModelPage {
        val models = (root.arr("data") ?: JsonArray(emptyList())).mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o.str("id") ?: return@mapNotNull null
            val caps = o.obj("capabilities")
            ModelInfo(
                id = id,
                name = o.str("display_name") ?: id,
                developer = "Anthropic",
                inputModalities = null,
                contextWindow = o.int("max_input_tokens"),
                maxOutput = o.int("max_tokens"),
                capabilities = ModelCapabilities(
                    chat = Cap.YES,
                    vision = caps?.supported("image_input") ?: Cap.UNKNOWN,
                    reasoning = caps?.supported("thinking") ?: Cap.UNKNOWN,
                    structuredOutput = caps?.supported("structured_outputs") ?: Cap.UNKNOWN,
                ),
                pricing = null,
            )
        }
        val next = if (root.bool("has_more") == true) root.str("last_id") else null
        return ModelPage(models, next)
    }

    // endregion

    // region Gemini

    private fun parseGemini(root: JsonObject): ModelPage {
        val models = (root.arr("models") ?: JsonArray(emptyList())).mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o.str("name")?.removePrefix("models/") ?: return@mapNotNull null
            val methods = o.arr("supportedGenerationMethods")?.strings()?.toSet()
            ModelInfo(
                id = id,
                name = o.str("displayName") ?: id,
                developer = "Google",
                inputModalities = null,
                contextWindow = o.int("inputTokenLimit"),
                maxOutput = o.int("outputTokenLimit"),
                capabilities = ModelCapabilities(
                    chat = if (methods == null) Cap.UNKNOWN else yesNo("generateContent" in methods),
                    embeddings = if (methods == null) Cap.UNKNOWN else {
                        yesNo("embedContent" in methods || "batchEmbedContents" in methods)
                    },
                    reasoning = if (o.bool("thinking") == true) Cap.YES else Cap.UNKNOWN,
                ),
                pricing = null,
            )
        }
        return ModelPage(models, root.str("nextPageToken")?.takeIf { it.isNotBlank() })
    }

    // endregion

    // region Cohere

    private fun parseCohere(root: JsonObject): ModelPage {
        val models = (root.arr("models") ?: JsonArray(emptyList())).mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o.str("name") ?: return@mapNotNull null
            val endpoints = o.arr("endpoints")?.strings()?.toSet()
            ModelInfo(
                id = id,
                name = id,
                developer = "Cohere",
                inputModalities = null,
                contextWindow = o.int("context_length"),
                maxOutput = null,
                capabilities = ModelCapabilities(
                    chat = if (endpoints == null) Cap.UNKNOWN else yesNo("chat" in endpoints),
                    embeddings = if (endpoints == null) Cap.UNKNOWN else yesNo("embed" in endpoints),
                    vision = o.bool("supports_vision")?.let(::yesNo) ?: Cap.UNKNOWN,
                ),
                pricing = null,
            )
        }
        return ModelPage(models, root.str("next_page_token")?.takeIf { it.isNotBlank() })
    }

    // endregion

    // region JSON helpers

    private val EMBED_ID = Regex("embed", RegexOption.IGNORE_CASE)

    private fun JsonElement.asObject(): JsonObject = this as? JsonObject ?: JsonObject(emptyMap())

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.doubleOrNull?.toInt() }
    private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
    private fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    private fun JsonArray.strings(): List<String> = mapNotNull { (it as? JsonPrimitive)?.contentOrNull }

    /** `{"image_input": {"supported": true}}` → YES/NO; поля нет → null. */
    private fun JsonObject.supported(key: String): Cap? =
        obj(key)?.bool("supported")?.let(::yesNo)

    /** Явный список поддерживаемых параметров: есть любой из [keys] → YES, список есть, но без них → NO. */
    private fun Set<String>?.capOf(vararg keys: String): Cap = when {
        this == null -> Cap.UNKNOWN
        keys.any { it in this } -> Cap.YES
        else -> Cap.NO
    }

    private fun yesNo(value: Boolean): Cap = if (value) Cap.YES else Cap.NO

    private fun modalityOf(raw: String): Modality? = when (raw.lowercase()) {
        "text" -> Modality.TEXT
        "image" -> Modality.IMAGE
        "audio" -> Modality.AUDIO
        "video" -> Modality.VIDEO
        "file" -> Modality.FILE
        else -> null
    }

    // endregion
}
