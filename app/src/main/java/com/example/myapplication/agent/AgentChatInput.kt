package com.example.myapplication.agent

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * Режим вопроса. Числа повторяют skills/agent/tools.json на сервере (modes.*.userChars): сервер всё равно проверяет,
 * телефон только не даёт набрать лишнего.
 */
internal enum class AgentMode(val wire: String, val maxChars: Int) {
    /** Быстрый пузырёк у поиска: короткий вопрос, короткий ответ, рассуждение сервер не включает. */
    QUICK("quick", 600),

    /** Полный чат: длинный вопрос, переключатель рассуждения. */
    FULL("full", 50_000),
}

/** Вложение к вопросу: тайтл, текстовый файл или картинка. Серверу уходит данными, не инструкцией. */
internal sealed interface AgentAttachment {
    data class Title(
        val title: String,
        val id: String? = null,
        val type: String? = null,
        val year: Int? = null,
        val status: String? = null,
        val rating: Double? = null,
    ) : AgentAttachment

    data class File(val name: String?, val text: String) : AgentAttachment

    data class Image(val mime: String, val dataBase64: String) : AgentAttachment
}

/** Лимиты вложений: тоже зеркало манифеста (attachments.*). */
internal object AgentAttachments {
    const val MAX = 4
    const val MAX_IMAGES = 2
    const val IMAGE_BASE64_CHARS = 600_000
    const val FILE_CHARS = 20_000
    const val TITLE_CHARS = 200
    val IMAGE_MIME = setOf("image/jpeg", "image/png", "image/webp")

    /** Можно ли добавить ещё одно вложение к уже выбранным. */
    fun canAdd(current: List<AgentAttachment>, next: AgentAttachment): Boolean {
        if (current.size >= MAX) return false
        return when (next) {
            is AgentAttachment.Image ->
                current.count { it is AgentAttachment.Image } < MAX_IMAGES &&
                    next.mime in IMAGE_MIME && next.dataBase64.length in 1..IMAGE_BASE64_CHARS
            is AgentAttachment.File -> next.text.isNotBlank()
            is AgentAttachment.Title -> next.title.isNotBlank()
        }
    }

    fun json(list: List<AgentAttachment>): JsonArray = JsonArray(list.map(::json))

    private fun json(attachment: AgentAttachment): JsonObject = when (attachment) {
        is AgentAttachment.Title -> buildJsonObject {
            put("kind", "title")
            put("title", attachment.title.take(TITLE_CHARS))
            attachment.id?.let { put("id", it) }
            attachment.type?.let { put("type", it) }
            attachment.year?.let { put("year", it) }
            attachment.status?.let { put("status", it) }
            attachment.rating?.takeIf { it in 0.0..10.0 }?.let { put("rating", it) }
        }
        is AgentAttachment.File -> buildJsonObject {
            put("kind", "file")
            attachment.name?.let { put("name", it) }
            put("text", attachment.text.take(FILE_CHARS))
        }
        is AgentAttachment.Image -> buildJsonObject {
            put("kind", "image")
            put("mime", attachment.mime)
            put("data_b64", attachment.dataBase64)
        }
    }

    /** Короткая подпись вложений для истории: картинки и файлы в историю не кладём, сервер их у прошлых вопросов всё равно игнорирует. */
    fun note(list: List<AgentAttachment>): String = list.joinToString("\n") { attachment ->
        when (attachment) {
            is AgentAttachment.Title -> "[${attachment.title.take(TITLE_CHARS)}]"
            is AgentAttachment.File -> "[${attachment.name ?: "file"}]"
            is AgentAttachment.Image -> "[image]"
        }
    }
}
