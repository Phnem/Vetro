package com.example.myapplication.agent

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

internal enum class AgentFailure {
    /** Нет подключения ИИ: агенту нужен ключ ([com.example.myapplication.data.ai.byok.ByokConnector]). */
    NO_KEY,

    /** Провайдер отклонил ключ (401/403). */
    FORBIDDEN,
    RATE_LIMIT, UNKNOWN_QUESTION, STEP_LIMIT, NETWORK, PROTOCOL, SERVER,
}

internal data class AgentProblem(
    val kind: AgentFailure,
    val retryAfter: Int? = null,
)

internal sealed interface AgentResult<out T> {
    data class Success<T>(val value: T) : AgentResult<T>
    data class Failure(val problem: AgentProblem) : AgentResult<Nothing>
}

internal data class AgentStatus(
    val enabled: Boolean,
    val entitled: Boolean,
    val skill: Int?,
)

internal data class AgentManifest(val skill: Int, val tools: List<JsonObject>)

internal data class AgentRequest(
    val messages: List<JsonObject>,
    val clientTools: List<String>,
    val language: String,
    val questionId: String?,
    /** Без режима сервер работает как раньше (полный, без поверхности); с режимом присылает событие surface. */
    val mode: AgentMode? = null,
    val thinking: Boolean = false,
) {
    fun payload() = buildJsonObject {
        put("messages", JsonArray(messages))
        put("client_tools", JsonArray(clientTools.map(::JsonPrimitive)))
        put("lang", language)
        questionId?.let { put("question_id", it) }
        mode?.let { put("mode", it.wire) }
        if (thinking && mode == AgentMode.FULL) put("thinking", true)
    }
}

internal data class AgentToolCall(
    val id: String,
    val name: String,
    val args: JsonObject,
    val write: Boolean,
    val confirm: Boolean,
)

internal sealed interface AgentEvent {
    data class Meta(val questionId: String, val skill: Int) : AgentEvent
    data class Step(val tool: String) : AgentEvent
    data class Tool(val call: AgentToolCall) : AgentEvent
    data class NeedTools(val append: List<JsonObject>, val pending: List<String>, val questionId: String) : AgentEvent
    data class Message(val content: String) : AgentEvent
    data class Done(val append: List<JsonObject>) : AgentEvent

    /** Карточки каталога в виде A2UI-поверхности (createSurface + updateComponents). */
    data class Surface(val surface: JsonObject) : AgentEvent

    /** Событие, которого эта версия не знает: пропускается, а не считается ошибкой протокола. */
    data object Ignored : AgentEvent
    data class Failed(val problem: AgentProblem) : AgentEvent
}

internal interface AgentApi {
    suspend fun status(): AgentResult<AgentStatus>
    suspend fun tools(): AgentResult<AgentManifest>
    fun chat(request: AgentRequest): Flow<AgentEvent>
}

internal fun JsonObject.string(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun JsonObject.number(key: String): Int? =
    (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
