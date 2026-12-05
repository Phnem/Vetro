package com.example.myapplication.agent

import com.example.myapplication.audiobooks.catalog.BookCatalogConfig
import com.example.myapplication.media.source.await
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

internal enum class AgentFailure {
    SIGN_IN, SUBSCRIPTION, FORBIDDEN, TOO_LARGE, QUOTA, RATE_LIMIT, BUSY,
    DISABLED, UNKNOWN_QUESTION, STEP_LIMIT, NETWORK, PROTOCOL, SERVER,
}

internal data class AgentProblem(
    val kind: AgentFailure,
    val used: Int? = null,
    val limit: Int? = null,
    val retryAfter: Int? = null,
)

internal sealed interface AgentResult<out T> {
    data class Success<T>(val value: T) : AgentResult<T>
    data class Failure(val problem: AgentProblem) : AgentResult<Nothing>
}

internal data class AgentQuota(val used: Int, val limit: Int)

internal data class AgentStatus(
    val enabled: Boolean,
    val entitled: Boolean,
    val quota: AgentQuota?,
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
    data class Meta(val questionId: String, val quota: AgentQuota, val skill: Int) : AgentEvent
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

private fun JsonObject.flag(key: String): Boolean? =
    (this[key] as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull

internal object AgentProtocol {
    private fun parse(body: String) = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull()

    fun status(body: String): AgentStatus? {
        val obj = parse(body) ?: return null
        return AgentStatus(
            enabled = obj.flag("enabled") ?: return null,
            entitled = obj.flag("entitled") == true,
            quota = quota(obj),
            skill = obj.number("skill"),
        )
    }

    fun tools(body: String): AgentManifest? {
        val obj = parse(body) ?: return null
        return AgentManifest(obj.number("skill") ?: return null, objects(obj, "tools") ?: return null)
    }

    fun failure(code: Int, body: String, retryHeader: String?): AgentProblem {
        val obj = parse(body)
        val reason = obj?.string("error")
        val retry = (obj?.number("retry_after") ?: retryHeader?.toIntOrNull())?.coerceAtLeast(1)
        return when (code) {
            401 -> AgentProblem(AgentFailure.SIGN_IN)
            402 -> AgentProblem(AgentFailure.SUBSCRIPTION)
            403 -> AgentProblem(AgentFailure.FORBIDDEN)
            409 -> AgentProblem(if (reason == "unknown_question") AgentFailure.UNKNOWN_QUESTION else AgentFailure.PROTOCOL)
            413 -> AgentProblem(AgentFailure.TOO_LARGE)
            429 -> when (reason) {
                "quota_exceeded" -> AgentProblem(AgentFailure.QUOTA, obj.number("used"), obj.number("limit"))
                "busy" -> AgentProblem(AgentFailure.BUSY, retryAfter = retry)
                else -> AgentProblem(AgentFailure.RATE_LIMIT, retryAfter = retry)
            }
            503 -> AgentProblem(if (reason == "agent_disabled") AgentFailure.DISABLED else AgentFailure.SERVER)
            400 -> AgentProblem(AgentFailure.PROTOCOL)
            else -> AgentProblem(AgentFailure.SERVER)
        }
    }

    fun event(line: String): AgentEvent? {
        val obj = parse(line) ?: return null
        return when (obj.string("t")) {
            "meta" -> AgentEvent.Meta(
                obj.string("question_id")?.ifBlank { null } ?: return null,
                quota(obj) ?: return null,
                obj.number("skill") ?: return null,
            )
            "step" -> AgentEvent.Step(obj.string("tool") ?: return null)
            "tool_call" -> AgentEvent.Tool(
                AgentToolCall(
                    obj.string("id")?.takeIf { it.isNotBlank() && it.length <= 64 } ?: return null,
                    obj.string("name") ?: return null,
                    obj["args"] as? JsonObject ?: return null,
                    obj.flag("write") ?: return null,
                    obj.flag("confirm") ?: return null,
                ),
            )
            "need_tools" -> AgentEvent.NeedTools(
                objects(obj, "append") ?: return null,
                strings(obj, "pending") ?: return null,
                obj.string("question_id")?.ifBlank { null } ?: return null,
            )
            "message" -> AgentEvent.Message(obj.string("content") ?: return null)
            "done" -> AgentEvent.Done(objects(obj, "append") ?: return null)
            "surface" -> AgentEvent.Surface(obj["surface"] as? JsonObject ?: return null)
            "error" -> AgentEvent.Failed(AgentProblem(if (obj.string("error") == "step_limit") AgentFailure.STEP_LIMIT else AgentFailure.SERVER))
            null -> null
            else -> AgentEvent.Ignored
        }
    }

    private fun quota(obj: JsonObject): AgentQuota? {
        return AgentQuota(obj.number("used") ?: return null, obj.number("limit") ?: return null)
    }

    private fun objects(obj: JsonObject, key: String): List<JsonObject>? {
        return (obj[key] as? JsonArray)?.map { it as? JsonObject ?: return null }
    }

    private fun strings(obj: JsonObject, key: String): List<String>? {
        return (obj[key] as? JsonArray)?.map {
            (it as? JsonPrimitive)?.takeIf { value -> value.isString && value.content.isNotBlank() }?.content ?: return null
        }
    }
}

/** Uses the same installation-token interceptor as HttpCloudSubtitleApi. */
internal class HttpAgentApi(http: OkHttpClient, private val apiV1: String = BookCatalogConfig.API_V1) : AgentApi {
    private val streaming = http.newBuilder().callTimeout(4, TimeUnit.MINUTES).readTimeout(90, TimeUnit.SECONDS).build()
    private val standard = http

    override suspend fun status(): AgentResult<AgentStatus> = get("status", AgentProtocol::status)
    override suspend fun tools(): AgentResult<AgentManifest> = get("tools", AgentProtocol::tools)

    private suspend fun <T> get(path: String, parse: (String) -> T?): AgentResult<T> = withContext(Dispatchers.IO) {
        try {
            standard.newCall(Request.Builder().url("$apiV1/agent/$path").build()).await().use { response ->
                val body = response.body.string()
                if (!response.isSuccessful) return@withContext AgentResult.Failure(
                    AgentProtocol.failure(response.code, body, response.header("Retry-After")),
                )
                parse(body)?.let { AgentResult.Success(it) } ?: AgentResult.Failure(AgentProblem(AgentFailure.PROTOCOL))
            }
        } catch (_: IOException) {
            AgentResult.Failure(AgentProblem(AgentFailure.NETWORK))
        }
    }

    override fun chat(request: AgentRequest): Flow<AgentEvent> = flow {
        val httpRequest = Request.Builder().url("$apiV1/agent/chat")
            .post(request.payload().toString().toRequestBody("application/json".toMediaType()))
            .build()
        val call = streaming.newCall(httpRequest)
        coroutineScope {
            var complete = false
            // await() only owns cancellation until headers arrive. Closing the sheet must also interrupt a blocked body read.
            val cancelCall = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    call.cancel()
                }
            }
            try {
                call.await().use { response ->
                    if (!response.isSuccessful) {
                        emit(AgentEvent.Failed(AgentProtocol.failure(response.code, response.body.string(), response.header("Retry-After"))))
                        return@use
                    }
                    if (response.header("Content-Type")?.contains("ndjson", ignoreCase = true) != true) {
                        emit(AgentEvent.Failed(AgentProblem(AgentFailure.PROTOCOL)))
                        return@use
                    }
                    val source = response.body.source()
                    while (!source.exhausted()) {
                        val line = source.readUtf8LineStrict(400_000)
                        if (line.isBlank()) continue
                        val event = AgentProtocol.event(line) ?: AgentEvent.Failed(AgentProblem(AgentFailure.PROTOCOL))
                        if (complete || event is AgentEvent.Ignored) continue
                        emit(event)
                        if (event is AgentEvent.Done || event is AgentEvent.NeedTools || event is AgentEvent.Failed) complete = true
                    }
                    if (!complete) emit(AgentEvent.Failed(AgentProblem(AgentFailure.NETWORK)))
                }
            } catch (_: IOException) {
                if (!complete) emit(AgentEvent.Failed(AgentProblem(AgentFailure.NETWORK)))
            } finally {
                cancelCall.cancel()
            }
        }
    }.flowOn(Dispatchers.IO)
}
