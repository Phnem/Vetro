package com.example.myapplication.agent

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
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
import com.example.myapplication.ui.shared.theme.MotionTokens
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
    onOpenEntry: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val api: AgentApi = koinInject()
    val registry: ToolRegistry = koinInject()
    val store: AgentChatHistory = koinInject()
    val preferences: AgentPreferences = koinInject()
    val library: AgentLibrary = koinInject()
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

    fun act(action: SurfaceAction) {
        when (action.name) {
            SurfaceAction.ASK -> action.context["text"]?.let { submit(it, emptyList(), false) }
            // Id приходит с сервера: открываем только видимую запись коллекции, не из секретной папки.
            SurfaceAction.OPEN_ENTRY -> action.context["id"]?.let { id ->
                scope.launch { if (library.item(id)?.anime != null) onOpenEntry(id) }
            }
        }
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
                    AgentRoundButton(
                        R.drawable.ph_arrow_left, strings.back, palette, floating = true,
                        onClick = { if (showHistory) showHistory = false else onBack() },
                    )
                },
                trailing = {
                    AgentRoundButton(
                        R.drawable.ph_clock, strings.history, palette, floating = true,
                        onClick = { if (!state.running) showHistory = !showHistory },
                        enabled = !state.running,
                        tint = if (showHistory) BrandOrange else palette.text,
                    )
                    AgentRoundButton(R.drawable.ph_plus, strings.newChat, palette, floating = true, onClick = ::newChat, enabled = !state.running)
                },
            )
        },
        bottom = {
            AnimatedVisibility(
                visible = !showHistory,
                enter = slideInVertically(MotionTokens.sheetPresent()) { it } + fadeIn(tween(160)),
                exit = slideOutVertically(MotionTokens.sheetDismissForced()) { it } + fadeOut(tween(120)),
            ) {
                AgentBottomBar(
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
                    thinking = thinking,
                    onThinking = { thinking = it },
                )
            }
        },
    ) { padding ->
        // Как переход в стеке: история въезжает справа, разговор слегка уходит влево; обратно — зеркально.
        AnimatedContent(
            targetState = showHistory,
            modifier = Modifier.fillMaxSize(),
            transitionSpec = {
                val into = targetState
                (slideInHorizontally(MotionTokens.sheetPresent()) { if (into) it else -it / 4 } + fadeIn(tween(180))) togetherWith
                    (slideOutHorizontally(MotionTokens.sheetPresent()) { if (into) -it / 4 else it } + fadeOut(tween(140))) using
                    SizeTransform(clip = false)
            },
            label = "agentHistory",
        ) { history ->
            if (history) {
                AgentHistoryList(
                    palette = palette,
                    strings = strings,
                    conversations = conversations,
                    contentPadding = padding,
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
                AgentConversation(
                    palette = palette,
                    strings = strings,
                    state = state,
                    onExample = { submit(it, emptyList(), false) },
                    // Кнопка на карточке: текст уходит следующим вопросом, вложения из поля ввода остаются при нём.
                    onAction = ::act,
                    onDecision = loop::decide,
                    contentPadding = padding,
                )
            }
        }
    }
    attach.Overlay(palette)
}

@Composable
private fun AgentHistoryList(
    palette: AgentPalette,
    strings: AgentStrings,
    conversations: List<AgentConversationSummary>,
    contentPadding: PaddingValues,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp,
            top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 8.dp,
        ),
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
