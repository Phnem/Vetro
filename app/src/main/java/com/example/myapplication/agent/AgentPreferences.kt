package com.example.myapplication.agent

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Состояние ИИ-агента. Переключателя в настройках больше нет: агент включён всегда, а доступен ли он,
 * решает наличие ключа ([AgentStatus.entitled]) и версия протокола.
 */
internal class AgentPreferences(private val api: AgentApi) {
    val enabled: Flow<Boolean> = flowOf(true)

    private val mutableStatus = MutableStateFlow<AgentResult<AgentStatus>?>(null)
    val status = mutableStatus.asStateFlow()
    private val refreshMutex = Mutex()

    suspend fun refresh() {
        refreshMutex.withLock { mutableStatus.value = api.status() }
    }
}
