package com.example.myapplication.agent

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class AgentPreferences(private val store: DataStore<Preferences>, private val api: AgentApi) {
    val enabled = store.data.map { it[enabledKey] ?: false }.catch { error ->
        if (error is IOException) emit(false) else throw error
    }.distinctUntilChanged()

    private val mutableStatus = MutableStateFlow<AgentResult<AgentStatus>?>(null)
    val status = mutableStatus.asStateFlow()
    private val refreshMutex = Mutex()

    suspend fun setEnabled(value: Boolean) {
        store.edit { it[enabledKey] = value }
        if (value) refresh() else mutableStatus.value = null
    }

    suspend fun refresh() {
        refreshMutex.withLock {
            if (!enabled.first()) return
            val result = api.status()
            if (enabled.first()) mutableStatus.value = result
        }
    }

    private companion object {
        val enabledKey = booleanPreferencesKey("ai_agent_enabled")
    }
}
