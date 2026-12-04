package com.example.myapplication.agent

import com.example.myapplication.media.subtitles.sync.SyncState
import com.example.myapplication.media.subtitles.sync.SyncVerdict
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Main-thread registration belongs to the playback surface, including an open PiP window. */
internal class AgentSubtitleCheck {
    private var active: (suspend () -> JsonObject)? = null

    fun attach(check: suspend () -> JsonObject): () -> Unit {
        active = check
        return { if (active === check) active = null }
    }

    suspend fun check(): JsonObject = withContext(Dispatchers.Main.immediate) {
        val check = active ?: return@withContext toolError("player_not_open")
        val result = check()
        if (active === check) result else toolError("player_not_open")
    }
}

internal fun agentSubtitleResult(state: SyncState): JsonObject = when (state) {
    is SyncState.Done -> when (val verdict = state.verdict) {
        SyncVerdict.InSync -> subtitleResult("in_sync")
        SyncVerdict.Unknown -> subtitleResult("unknown")
        is SyncVerdict.NeedsFix -> buildJsonObject {
            put("status", "shifted")
            put("offset_ms", verdict.correction.offsetMs)
            put("drift", verdict.drift)
        }
    }
    is SyncState.Applied -> subtitleResult("corrected")
    is SyncState.Failed -> toolError("subtitle_check_failed")
    is SyncState.Checking -> subtitleResult("checking")
    SyncState.Idle -> toolError("subtitle_check_unavailable")
}

private fun subtitleResult(status: String) = buildJsonObject { put("status", status) }
