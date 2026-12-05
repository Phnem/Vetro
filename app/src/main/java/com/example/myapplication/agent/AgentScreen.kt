package com.example.myapplication.agent

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myapplication.ui.shared.theme.BrandOrange
import com.phnem.vetro.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private fun newChatId() = AgentChatHistory.newId()

/**
 * Полный чат с ИИ-агентом: отдельное окно, маршрут навигации (как Details), а не шторка поверх главной. Без стекла: сплошной
 * фон, шапка с кнопкой «назад», история разговоров и новый чат справа. Быстрый вопрос с главной переходит сюда кнопкой
 * «Открыть полный чат» и приносит id сохранённого разговора ([resumeId]).
 */
@Composable
internal fun AgentScreen(
    onBack: () -> Unit,
    resumeId: String?,
    ru: Boolean,
    modifier: Modifier = Modifier,
) {
    val api: AgentApi = koinInject()
    val registry: ToolRegistry = koinInject()
    val store: AgentChatHistory = koinInject()
    val preferences: AgentPreferences = koinInject()
    val status by preferences.status.collectAsStateWithLifecycle()
    val quota = (status as? AgentResult.Success)?.value?.quota
    val scope = rememberCoroutineScope()
    val loop = remember(api, registry) { AgentLoop(api, registry, quota) }
    val strings = remember(ru) { AgentStrings(ru) }
    val palette = rememberAgentPalette()
    val state by loop.state.collectAsStateWithLifecycle()
    var draft by remember { mutableStateOf("") }
    var attachments by remember { mutableStateOf<List<AgentAttachment>>(emptyList()) }
    var thinking by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var chatId by remember { mutableStateOf(newChatId()) }
    var showHistory by remember { mutableStateOf(false) }
    var conversations by remember { mutableStateOf<List<AgentConversationSummary>>(emptyList()) }
    var job by remember { mutableStateOf<Job?>(null) }
    val attach = rememberAgentAttach(
        strings = strings,
        current = attachments,
        onAdd = { attachments = attachments + it; notice = null },
        onProblem = { notice = it },
    )
    LaunchedEffect(Unit) { preferences.refresh() }
    LaunchedEffect(quota) { loop.syncQuota(quota) }
    LaunchedEffect(showHistory) { if (showHistory) conversations = store.list() }
    LaunchedEffect(resumeId) {
        if (resumeId != null) store.load(resumeId)?.let {
            loop.restore(it)
            chatId = it.id
        }
    }
    DisposableEffect(loop) { onDispose { job?.cancel() } }
    BackHandler(enabled = showHistory) { showHistory = false }

    fun submit(query: String, sent: List<AgentAttachment>, deep: Boolean) {
        if (state.running || job?.isActive == true || (query.isBlank() && sent.isEmpty())) return
        notice = null
        job = scope.launch {
            loop.send(query, if (ru) "ru" else "en", AgentMode.FULL, deep, sent)
            loop.snapshot(chatId, AgentMode.FULL, System.currentTimeMillis())?.let { runCatching { store.save(it) } }
        }
    }

    fun newChat() {
        if (state.running) return
        loop.reset()
        chatId = newChatId()
        draft = ""
        attachments = emptyList()
        showHistory = false
    }

    AgentPageFrame(
        palette = palette,
        modifier = modifier,
        header = {
            AgentHeader(
                palette = palette,
                title = if (showHistory) strings.history else strings.title,
                subtitle = strings.quotaOrNull(state),
                working = state.running,
                leading = {
                    AgentRoundButton(R.drawable.ph_arrow_left, strings.back, palette, onClick = { if (showHistory) showHistory = false else onBack() })
                },
                trailing = {
                    AgentRoundButton(
                        R.drawable.ph_clock, strings.history, palette,
                        onClick = { if (!state.running) showHistory = !showHistory },
                        enabled = !state.running,
                        tint = if (showHistory) BrandOrange else palette.text,
                    )
                    AgentRoundButton(R.drawable.ph_plus, strings.newChat, palette, onClick = ::newChat, enabled = !state.running)
                },
            )
        },
    ) {
        if (showHistory) {
            AgentHistoryList(
                palette = palette,
                strings = strings,
                conversations = conversations,
                onOpen = { id ->
                    scope.launch {
                        store.load(id)?.let {
                            loop.restore(it)
                            chatId = it.id
                            showHistory = false
                        }
                    }
                },
                onDelete = { id ->
                    scope.launch {
                        store.delete(id)
                        conversations = store.list()
                        if (id == chatId) {
                            loop.reset()
                            chatId = newChatId()
                        }
                    }
                },
            )
        } else {
            AgentConversationBody(
                palette = palette,
                strings = strings,
                mode = AgentMode.FULL,
                state = state,
                draft = draft,
                attachments = attachments,
                notice = notice,
                attach = attach,
                onDraft = { draft = it; notice = null },
                onRemoveAttachment = { index -> attachments = attachments.filterIndexed { i, _ -> i != index } },
                onSend = {
                    val sent = attachments
                    val query = draft
                    if (!state.running && (query.isNotBlank() || sent.isNotEmpty())) {
                        draft = ""
                        attachments = emptyList()
                        submit(query, sent, thinking)
                    }
                },
                onExample = { submit(it, emptyList(), false) },
                // Кнопка на карточке: текст уходит следующим вопросом, вложения из поля ввода остаются при нём.
                onAction = { action -> action.context["text"]?.takeIf { action.name == SurfaceAction.ASK }?.let { submit(it, emptyList(), false) } },
                onDecision = loop::decide,
                thinking = thinking,
                onThinking = { thinking = it },
            )
        }
    }
    attach.Overlay(palette)
}

@Composable
private fun ColumnScope.AgentHistoryList(
    palette: AgentPalette,
    strings: AgentStrings,
    conversations: List<AgentConversationSummary>,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxWidth().weight(1f),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (conversations.isEmpty()) item {
            Text(
                strings.historyEmpty, Modifier.padding(vertical = 28.dp, horizontal = 4.dp),
                color = palette.secondary, style = MaterialTheme.typography.bodyLarge,
            )
        }
        items(conversations, key = { it.id }) { conversation ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(palette.surface)
                    .agentPressable { onOpen(conversation.id) }.padding(start = 16.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    conversation.title.ifBlank { strings.title }, Modifier.weight(1f).padding(vertical = 16.dp),
                    color = palette.text, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                AgentRoundButton(
                    R.drawable.ph_x, strings.deleteChat, palette, onClick = { onDelete(conversation.id) },
                    modifier = Modifier.size(36.dp), size = 36.dp, iconSize = 15.dp, tint = palette.secondary, container = palette.raised,
                )
            }
        }
    }
}
