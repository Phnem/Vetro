package com.example.myapplication.agent

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal data class AgentCard(val proposal: AgentProposal, val outcome: AgentActionOutcome? = null)
internal data class AgentChatTurn(
    val question: String,
    val answer: String? = null,
    val cards: List<AgentCard> = emptyList(),
    val problem: AgentProblem? = null,
    val attachments: List<AgentAttachment> = emptyList(),
    /** A2UI-поверхность с карточками каталога; приходит только на вопрос с явным режимом. */
    val surface: JsonObject? = null,
    val thinking: Boolean = false,
    /** Подпись вложений восстановленного хода: сами вложения после ответа не хранятся. */
    val note: String = "",
)

internal data class AgentChatState(
    val quota: AgentQuota?,
    val turns: List<AgentChatTurn> = emptyList(),
    val running: Boolean = false,
    val searching: Boolean = false,
)

internal class AgentLoop(
    private val api: AgentApi,
    private val tools: ToolRegistry,
    initialQuota: AgentQuota?,
) {
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(AgentChatState(initialQuota))
    val state = mutableState.asStateFlow()
    private var history: List<JsonObject> = emptyList()
    private var activeDecision: Pair<String, CompletableDeferred<Boolean>>? = null

    fun decide(actionId: String, accept: Boolean) {
        val (activeId, decision) = activeDecision ?: return
        if (activeId == actionId) decision.complete(accept)
    }

    /** Подтянуть квоту из свежего статуса (быстрый чат мог потратить места, пока шторка была закрыта). Только вперёд: меньший расход не откатывает счётчик. */
    fun syncQuota(fresh: AgentQuota?) {
        if (fresh == null) return
        mutableState.update { state ->
            val current = state.quota
            if (current == null || fresh.limit != current.limit || fresh.used > current.used) state.copy(quota = fresh) else state
        }
    }

    /** Вернуть сохранённый разговор на экран и в историю для сервера. Не трогает идущий вопрос. */
    fun restore(conversation: AgentConversation) {
        if (mutex.isLocked) return
        history = conversation.history
        mutableState.update { state ->
            state.copy(turns = conversation.turns.map {
                AgentChatTurn(it.question, it.answer, surface = it.surface, thinking = it.thinking, note = it.note)
            })
        }
    }

    /** Забыть разговор и начать новый. Не трогает идущий вопрос. */
    fun reset() {
        if (mutex.isLocked) return
        history = emptyList()
        mutableState.update { it.copy(turns = emptyList()) }
    }

    /** Завершённые ходы для сохранения; null, пока отвеченных вопросов нет. */
    fun snapshot(id: String, mode: AgentMode, now: Long): AgentConversation? {
        val done = mutableState.value.turns.filter { it.answer != null }
        if (done.isEmpty()) return null
        val stored = done.map {
            StoredTurn(it.question, it.answer.orEmpty(), AgentAttachments.note(it.attachments).ifEmpty { it.note }, it.surface, it.thinking)
        }
        return AgentConversation(id, AgentChatHistory.titleOf(stored.first().question, stored.first().note), mode, now, history, stored)
    }

    suspend fun send(
        text: String,
        language: String,
        mode: AgentMode? = null,
        thinking: Boolean = false,
        attachments: List<AgentAttachment> = emptyList(),
    ) {
        val question = text.trim().take(mode?.maxChars ?: 4_000)
        if (question.isEmpty() && attachments.isEmpty() || !mutex.tryLock()) return
        val thinks = thinking && mode == AgentMode.FULL
        mutableState.update {
            it.copy(turns = it.turns + AgentChatTurn(question, attachments = attachments, thinking = thinks), running = true, searching = false)
        }
        try {
            val user = buildJsonObject {
                put("role", "user")
                put("content", question)
                if (attachments.isNotEmpty()) put("attachments", AgentAttachments.json(attachments))
            }
            // В историю уходит текст без вложений: картинки и файлы прошлых вопросов серверу не нужны, а пустой вопрос он отклонил бы.
            val remembered = buildJsonObject {
                put("role", "user")
                put("content", listOf(question.take(4_000), AgentAttachments.note(attachments)).filter(String::isNotEmpty).joinToString("\n"))
            }
            val initial = priorHistory(history) + user
            var messages = initial
            var questionId: String? = null
            var restarted = false
            var continuations = 0
            var writeProposals = 0
            while (true) {
                val batch = try {
                    receive(AgentRequest(messages, tools.clientTools, language, questionId, mode, thinks))
                } catch (_: IOException) {
                    fail(AgentProblem(AgentFailure.NETWORK))
                    return
                }
                when (val end = batch.end) {
                    is AgentEvent.Failed -> {
                        if (end.problem.kind == AgentFailure.UNKNOWN_QUESTION && questionId != null && !restarted) {
                            restarted = true
                            continuations = 0
                            messages = initial
                            questionId = null
                            continue
                        }
                        fail(end.problem)
                        return
                    }
                    is AgentEvent.Done -> {
                        val answer = batch.answer?.takeIf { it.isNotBlank() }
                        if (answer == null || !validAppend(end.append)) {
                            fail(protocol())
                            return
                        }
                        history = priorHistory(messages.map { if (it === user) remembered else it } + end.append)
                        updateTurn { it.copy(answer = answer, surface = batch.surface) }
                        return
                    }
                    is AgentEvent.NeedTools -> {
                        if (++continuations > 6 || !validContinuation(batch, end)) {
                            fail(protocol())
                            return
                        }
                        questionId = end.questionId
                        val results = end.pending.map { id ->
                            val call = batch.calls.getValue(id)
                            val content = tools.execute(call, end.questionId, language, ::confirm, ::recordOutcome) {
                                if (writeProposals >= 3) false else {
                                    writeProposals++
                                    true
                                }
                            }
                            buildJsonObject {
                                put("role", "tool")
                                put("tool_call_id", id)
                                put("content", content.toString())
                            }
                        }
                        messages = messages + end.append + results
                    }
                    else -> {
                        fail(protocol())
                        return
                    }
                }
            }
        } finally {
            activeDecision = null
            mutableState.update { it.copy(running = false, searching = false) }
            mutex.unlock()
        }
    }

    private suspend fun confirm(proposal: AgentProposal): Boolean {
        val decision = CompletableDeferred<Boolean>()
        activeDecision = proposal.id to decision
        updateTurn { it.copy(cards = it.cards + AgentCard(proposal)) }
        return try {
            decision.await()
        } finally {
            activeDecision = null
        }
    }

    private fun recordOutcome(id: String, outcome: AgentActionOutcome) =
        updateTurn { turn ->
            turn.copy(cards = turn.cards.map { card ->
                if (card.proposal.id == id && card.outcome == null) card.copy(outcome = outcome) else card
            })
        }

    private data class Batch(
        val end: AgentEvent,
        val calls: Map<String, AgentToolCall>,
        val questionId: String?,
        val answer: String?,
        val surface: JsonObject?,
    )

    private suspend fun receive(request: AgentRequest): Batch {
        var terminal: AgentEvent? = null
        var questionId: String? = null
        var answer: String? = null
        var surface: JsonObject? = null
        val calls = linkedMapOf<String, AgentToolCall>()
        api.chat(request).collect { event ->
            if (terminal != null) return@collect
            when (event) {
                is AgentEvent.Meta -> {
                    if (questionId != null || event.skill < 2 || request.questionId != null && request.questionId != event.questionId) {
                        terminal = AgentEvent.Failed(protocol())
                    } else {
                        questionId = event.questionId
                        mutableState.update { it.copy(quota = event.quota) }
                    }
                }
                is AgentEvent.Step -> mutableState.update { it.copy(searching = true) }
                is AgentEvent.Tool -> {
                    if (calls.put(event.call.id, event.call) != null) terminal = AgentEvent.Failed(protocol())
                }
                is AgentEvent.Message -> answer = event.content
                is AgentEvent.Surface -> surface = event.surface
                AgentEvent.Ignored -> Unit
                is AgentEvent.NeedTools, is AgentEvent.Done -> terminal =
                    if (questionId == null) AgentEvent.Failed(protocol()) else event
                is AgentEvent.Failed -> terminal = event
            }
        }
        mutableState.update { it.copy(searching = false) }
        return Batch(terminal ?: AgentEvent.Failed(AgentProblem(AgentFailure.NETWORK)), calls, questionId, answer, surface)
    }

    private fun validContinuation(batch: Batch, end: AgentEvent.NeedTools): Boolean {
        if (batch.questionId != end.questionId || !validAppend(end.append)) return false
        if (end.pending.isEmpty() || end.pending.size != batch.calls.size || end.pending.toSet() != batch.calls.keys) return false
        val declared = end.append.flatMap { message ->
            (message["tool_calls"] as? JsonArray).orEmpty().mapNotNull { entry ->
                val call = entry as? JsonObject ?: return@mapNotNull null
                val name = (call["function"] as? JsonObject)?.string("name") ?: return@mapNotNull null
                call.string("id")?.let { it to name }
            }
        }.toMap()
        return end.pending.all { id -> declared[id] == batch.calls.getValue(id).name }
    }

    private fun validAppend(messages: List<JsonObject>) = messages.isNotEmpty() &&
        messages.all { it.string("role") in setOf("assistant", "tool") }

    private fun priorHistory(messages: List<JsonObject>): List<JsonObject> {
        var prior = messages.takeLast(10).dropWhile { it.string("role") != "user" }
        while (prior.sumOf { it.toString().length } > 44_000) {
            prior = prior.drop(1).dropWhile { it.string("role") != "user" }
        }
        return prior
    }

    private fun protocol() = AgentProblem(AgentFailure.PROTOCOL)

    private fun fail(problem: AgentProblem) {
        if (problem.used != null && problem.limit != null) {
            mutableState.update { it.copy(quota = AgentQuota(problem.used, problem.limit)) }
        }
        updateTurn { it.copy(problem = problem) }
    }

    private fun updateTurn(change: (AgentChatTurn) -> AgentChatTurn) =
        mutableState.update { state ->
            state.copy(turns = state.turns.dropLast(1) + change(state.turns.last()))
        }
}
