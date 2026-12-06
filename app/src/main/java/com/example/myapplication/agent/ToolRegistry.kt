package com.example.myapplication.agent

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.myapplication.data.models.RatingScale
import com.example.myapplication.data.models.WatchStatus
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

internal sealed interface AgentChange {
    data class Add(val status: WatchStatus) : AgentChange
    data class Status(val status: WatchStatus) : AgentChange
    data class Rating(val rating: Float) : AgentChange
    data class Merge(val removedTitles: List<String>) : AgentChange
    /** Полное удаление записей из коллекции: прогресс и оценки пропадают вместе с ними. */
    data class Delete(val titles: List<String>) : AgentChange
}

internal data class AgentProposal(val id: String, val title: String, val change: AgentChange)
internal enum class AgentActionOutcome { CONFIRMED, REJECTED, FAILED }

internal interface AgentJournal {
    suspend fun read(id: String): JsonObject?
    suspend fun record(id: String, result: JsonObject)
}

internal class PreferencesAgentJournal(private val store: DataStore<Preferences>) : AgentJournal {
    private fun key(id: String) = stringPreferencesKey("agent_action/$id")

    override suspend fun read(id: String): JsonObject? =
        store.data.first()[key(id)]?.let { Json.parseToJsonElement(it) as JsonObject }

    override suspend fun record(id: String, result: JsonObject) {
        store.edit { it[key(id)] = result.toString() }
    }
}

internal sealed interface PreparedTool {
    data class Result(val value: JsonObject) : PreparedTool
    data class Write(
        val proposal: AgentProposal,
        val apply: suspend () -> JsonObject,
    ) : PreparedTool
}

internal data class PhoneTool(val write: Boolean, val prepare: suspend (AgentToolCall, String) -> PreparedTool)

internal class ToolRegistry(private val handlers: Map<String, PhoneTool>, private val journal: AgentJournal) {
    val clientTools: List<String> = handlers.keys.toList()
    private val writes = Mutex()

    suspend fun execute(
        call: AgentToolCall,
        questionId: String,
        language: String,
        confirm: suspend (AgentProposal) -> Boolean,
        onOutcome: (String, AgentActionOutcome) -> Unit = { _, _ -> },
        mayPropose: () -> Boolean = { true },
    ): JsonObject {
        val handler = handlers[call.name] ?: return toolError("unknown_tool")
        if (call.write != handler.write || call.confirm != handler.write) return toolError("confirmation_required")
        if (call.write && call.args.string("action_id") != call.id) return toolError("invalid_action_id")
        // Workers AI may omit an id, in which case the Worker numbers calls from the start of each question.
        val journalId = "${questionId.length}:$questionId:${call.id}"
        var shown = false
        return try {
            if (call.write) journal.read(journalId)?.let { return it }
            when (val prepared = handler.prepare(call, language)) {
                is PreparedTool.Result -> prepared.value
                is PreparedTool.Write -> {
                    if (!handler.write) return toolError("confirmation_required")
                    if (!mayPropose()) return toolError("write_limit")
                    shown = true
                    val accepted = confirm(prepared.proposal)
                    val result = writes.withLock {
                        withContext(NonCancellable) {
                            journal.read(journalId)?.let { return@withContext it }
                            if (!accepted) {
                                val rejected = buildJsonObject { put("status", "rejected") }
                                journal.record(journalId, rejected)
                                return@withContext rejected
                            }
                            // Persist before mutating. If the process dies before recording the outcome, a replay
                            // reports the interrupted result and cannot run the write again.
                            journal.record(journalId, toolError("action_interrupted"))
                            val value = try {
                                prepared.apply()
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                toolError("tool_failed")
                            }
                            val stored = if (value.string("error") == null) JsonObject(
                                value + ("status" to JsonPrimitive("confirmed")),
                            ) else value
                            journal.record(journalId, stored)
                            stored
                        }
                    }
                    onOutcome(call.id, outcome(result))
                    result
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            completeFailure(call.id, shown, onOutcome)
        } catch (_: RuntimeException) {
            completeFailure(call.id, shown, onOutcome)
        }
    }

    private fun outcome(result: JsonObject) = when (result.string("status")) {
        "confirmed" -> AgentActionOutcome.CONFIRMED
        "rejected" -> AgentActionOutcome.REJECTED
        else -> AgentActionOutcome.FAILED
    }

    private fun completeFailure(id: String, shown: Boolean, onOutcome: (String, AgentActionOutcome) -> Unit): JsonObject {
        if (shown) onOutcome(id, AgentActionOutcome.FAILED)
        return toolError("tool_failed")
    }
}

internal fun toolError(code: String) = buildJsonObject { put("error", code) }

internal fun JsonObject.toolRating(): Float? {
    val requested = (this["rating"] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull ?: return null
    if (!requested.isFinite() || requested !in 0.0..RatingScale.MAX_DISPLAY.toDouble()) return null
    val rounded = RatingScale.storedToDisplay(RatingScale.displayToStored(requested.toFloat()))
    return rounded.takeIf { kotlin.math.abs(it.toDouble() - requested) < 0.000001 }
}

internal fun JsonObject.toolIds(key: String): List<String>? {
    val values = this[key] as? JsonArray ?: return null
    return values.map {
        (it as? JsonPrimitive)?.takeIf { value -> value.isString }?.content?.takeIf { id -> id.isNotBlank() && id.length <= 128 }
            ?: return null
    }
}
