package com.example.myapplication.agent

import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** Завершённый ход разговора, как он хранится на телефоне: без карточек подтверждения, картинок и содержимого файлов. */
internal data class StoredTurn(
    val question: String,
    val answer: String,
    val note: String = "",
    val surface: JsonObject? = null,
    val thinking: Boolean = false,
)

/** Разговор целиком: видимые ходы и история сообщений для сервера, чтобы продолжить с того же места. */
internal data class AgentConversation(
    val id: String,
    val title: String,
    val mode: AgentMode,
    val updatedAt: Long,
    val history: List<JsonObject>,
    val turns: List<StoredTurn>,
)

internal data class AgentConversationSummary(val id: String, val title: String, val mode: AgentMode, val updatedAt: Long)

/**
 * История чатов: по файлу на разговор в каталоге [dir]. Запись через временный файл, чтобы обрыв не оставил половину JSON.
 * Хранится не больше [MAX_CONVERSATIONS] разговоров, лишние старые уходят при сохранении.
 */
internal class AgentChatHistory(private val dir: File) {

    suspend fun list(): List<AgentConversationSummary> = withContext(Dispatchers.IO) {
        files().mapNotNull { file -> read(file)?.let { AgentConversationSummary(it.id, it.title, it.mode, it.updatedAt) } }
            .sortedByDescending { it.updatedAt }
    }

    suspend fun load(id: String): AgentConversation? = withContext(Dispatchers.IO) {
        if (!VALID_ID.matches(id)) null else read(File(dir, "$id.json"))
    }

    suspend fun save(conversation: AgentConversation) = withContext(Dispatchers.IO) {
        if (!VALID_ID.matches(conversation.id) || conversation.turns.isEmpty()) return@withContext
        dir.mkdirs()
        val target = File(dir, "${conversation.id}.json")
        val temp = File(dir, "${conversation.id}.tmp")
        temp.writeText(encode(conversation).toString())
        if (!temp.renameTo(target)) {
            target.delete()
            if (!temp.renameTo(target)) throw IOException("Cannot replace ${target.name}")
        }
        files().sortedByDescending { it.lastModified() }.drop(MAX_CONVERSATIONS).forEach { it.delete() }
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        if (VALID_ID.matches(id)) File(dir, "$id.json").delete()
        Unit
    }

    suspend fun clear() = withContext(Dispatchers.IO) {
        files().forEach { it.delete() }
    }

    private fun files(): List<File> = dir.listFiles { file -> file.extension == "json" }?.toList().orEmpty()

    private fun read(file: File): AgentConversation? = runCatching { decode(Json.parseToJsonElement(file.readText()) as JsonObject) }.getOrNull()

    companion object {
        const val MAX_CONVERSATIONS = 50

        fun newId(): String = "chat_" + java.util.UUID.randomUUID().toString().replace("-", "").take(16)
        private val VALID_ID = Regex("^[A-Za-z0-9_-]{6,64}$")

        fun titleOf(question: String, note: String): String =
            question.trim().lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(60)
                ?: note.trim().take(60)

        internal fun encode(conversation: AgentConversation): JsonObject = buildJsonObject {
            put("id", conversation.id)
            put("title", conversation.title)
            put("mode", conversation.mode.wire)
            put("updated_at", conversation.updatedAt)
            put("history", JsonArray(conversation.history))
            put("turns", JsonArray(conversation.turns.map { turn ->
                buildJsonObject {
                    put("q", turn.question)
                    put("a", turn.answer)
                    if (turn.note.isNotEmpty()) put("note", turn.note)
                    turn.surface?.let { put("surface", it) }
                    if (turn.thinking) put("thinking", true)
                }
            }))
        }

        internal fun decode(obj: JsonObject): AgentConversation? {
            val id = obj.string("id")?.takeIf { VALID_ID.matches(it) } ?: return null
            val mode = AgentMode.entries.firstOrNull { it.wire == obj.string("mode") } ?: return null
            val history = (obj["history"] as? JsonArray)?.map { it as? JsonObject ?: return null } ?: return null
            val turns = (obj["turns"] as? JsonArray)?.map { entry ->
                val turn = entry as? JsonObject ?: return null
                StoredTurn(
                    question = turn.string("q") ?: return null,
                    answer = turn.string("a") ?: return null,
                    note = turn.string("note").orEmpty(),
                    surface = turn["surface"] as? JsonObject,
                    thinking = (turn["thinking"] as? JsonPrimitive)?.booleanOrNull == true,
                )
            } ?: return null
            val updatedAt = (obj["updated_at"] as? JsonPrimitive)?.longOrNull ?: return null
            return AgentConversation(id, obj.string("title").orEmpty(), mode, updatedAt, history, turns)
        }
    }
}
