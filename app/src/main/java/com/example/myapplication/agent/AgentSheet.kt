package com.example.myapplication.agent

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myapplication.ui.shared.FrostedMaterials
import com.example.myapplication.ui.shared.components.MotionBottomSheet
import com.example.myapplication.ui.shared.components.rememberIosSheetSwipe
import com.example.myapplication.ui.shared.frostedGlass
import com.example.myapplication.ui.shared.mascot.MascotEmptyState
import com.example.myapplication.ui.shared.mascot.MascotScene
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.example.myapplication.ui.shared.theme.sheetPanelShape
import com.kyant.backdrop.Backdrop
import com.phnem.vetro.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private val orange = Color(0xFFE85002)
private val green = Color(0xFF34C759)

private fun newChatId() = AgentChatHistory.newId()

@Composable
internal fun AgentSheet(
    visible: Boolean,
    quota: AgentQuota?,
    ru: Boolean,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** Разговор из истории, который надо открыть сразу (быстрый вопрос переходит сюда кнопкой «Открыть полный чат»). */
    resumeId: String? = null,
) {
    val motion = remember { MutableTransitionState(false) }
    motion.targetState = visible
    if (!motion.currentState && !motion.targetState) return

    val api: AgentApi = koinInject()
    val registry: ToolRegistry = koinInject()
    val store: AgentChatHistory = koinInject()
    val scope = rememberCoroutineScope()
    val loop = remember(api, registry) { AgentLoop(api, registry, quota) }
    val strings = remember(ru) { AgentStrings(ru) }
    val state by loop.state.collectAsStateWithLifecycle()
    var draft by remember { mutableStateOf("") }
    var attachments by remember { mutableStateOf<List<AgentAttachment>>(emptyList()) }
    var thinking by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var chatId by remember { mutableStateOf(newChatId()) }
    var showHistory by remember { mutableStateOf(false) }
    var conversations by remember { mutableStateOf<List<AgentConversationSummary>>(emptyList()) }
    var job by remember { mutableStateOf<Job?>(null) }
    val dismiss = {
        job?.cancel()
        onDismiss()
    }
    val attach = rememberAgentAttach(
        strings = strings,
        current = attachments,
        onAdd = { attachments = attachments + it; notice = null },
        onProblem = { notice = it },
    )
    LaunchedEffect(visible) { if (!visible) job?.cancel() }
    LaunchedEffect(showHistory) { if (showHistory) conversations = store.list() }
    LaunchedEffect(visible, quota) { if (visible) loop.syncQuota(quota) }
    LaunchedEffect(visible, resumeId) {
        if (visible && resumeId != null) store.load(resumeId)?.let {
            loop.restore(it)
            chatId = it.id
        }
    }
    DisposableEffect(loop) { onDispose { job?.cancel() } }
    BackHandler(enabled = visible) { if (showHistory) showHistory = false else dismiss() }
    val swipe = rememberIosSheetSwipe(onDismiss = dismiss)
    val dark = isAppInDarkTheme()
    val submit: (String, List<AgentAttachment>, Boolean) -> Unit = { query, sent, deep ->
        if (visible && !state.running && job?.isActive != true && (query.isNotBlank() || sent.isNotEmpty())) {
            notice = null
            job = scope.launch {
                loop.send(query, if (ru) "ru" else "en", AgentMode.FULL, deep, sent)
                loop.snapshot(chatId, AgentMode.FULL, System.currentTimeMillis())?.let { runCatching { store.save(it) } }
            }
        }
    }
    MotionBottomSheet(
        visibleState = motion,
        onDismiss = dismiss,
        isDark = dark,
        modifier = modifier,
        panelModifier = Modifier.fillMaxWidth().fillMaxHeight(0.88f).imePadding(),
        containerColor = Color.Transparent,
        swipe = swipe,
    ) {
        Box(Modifier.frostedGlass(backdrop, sheetPanelShape(), FrostedMaterials.dock())) {
            AgentChatContent(
                strings = strings,
                state = state,
                draft = draft,
                attachments = attachments,
                thinking = thinking,
                notice = notice,
                showHistory = showHistory,
                conversations = conversations,
                dark = dark,
                onDraft = { draft = it; notice = null },
                onThinking = { thinking = it },
                onRemoveAttachment = { index -> attachments = attachments.filterIndexed { i, _ -> i != index } },
                onAttach = attach::open,
                onSend = { query ->
                    if (!state.running && (query.isNotBlank() || attachments.isNotEmpty())) {
                        val sent = attachments
                        draft = ""
                        attachments = emptyList()
                        submit(query, sent, thinking)
                    }
                },
                // Кнопка на карточке: текст уходит следующим вопросом, вложения из поля ввода остаются при нём.
                onAction = { action -> action.context["text"]?.takeIf { action.name == SurfaceAction.ASK }?.let { submit(it, emptyList(), false) } },
                onDecision = loop::decide,
                onDismiss = dismiss,
                onHistory = { if (!state.running) showHistory = !showHistory },
                onNewChat = {
                    if (!state.running) {
                        loop.reset()
                        chatId = newChatId()
                        draft = ""
                        attachments = emptyList()
                        showHistory = false
                    }
                },
                onOpenConversation = { id ->
                    scope.launch {
                        store.load(id)?.let {
                            loop.restore(it)
                            chatId = it.id
                            showHistory = false
                        }
                    }
                },
                onDeleteConversation = { id ->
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
            attach.Overlay(backdrop)
        }
    }
}

@Composable
private fun AgentChatContent(
    strings: AgentStrings,
    state: AgentChatState,
    draft: String,
    attachments: List<AgentAttachment>,
    thinking: Boolean,
    notice: String?,
    showHistory: Boolean,
    conversations: List<AgentConversationSummary>,
    dark: Boolean,
    onDraft: (String) -> Unit,
    onThinking: (Boolean) -> Unit,
    onRemoveAttachment: (Int) -> Unit,
    onAttach: (Rect) -> Unit,
    onSend: (String) -> Unit,
    onAction: (SurfaceAction) -> Unit,
    onDecision: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
    onHistory: () -> Unit,
    onNewChat: () -> Unit,
    onOpenConversation: (String) -> Unit,
    onDeleteConversation: (String) -> Unit,
) {
    val text = if (dark) Color(0xFFF3F3F3) else Color(0xFF191919)
    val secondary = if (dark) Color(0xFFB9B9B9) else Color(0xFF555555)
    val bubble = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f)
    val list = rememberLazyListState()
    LaunchedEffect(state.turns.lastOrNull(), state.searching, state.running) {
        if (state.turns.isNotEmpty()) list.scrollToItem(state.turns.size)
    }
    Column(Modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 18.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ph_sparkle_fill), null, Modifier.size(22.dp), orange)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(if (showHistory) strings.history else strings.title, style = MaterialTheme.typography.titleLarge, color = text, fontWeight = FontWeight.SemiBold)
                state.quota?.let { Text(strings.quota(it), style = MaterialTheme.typography.labelMedium, color = secondary) }
            }
            IconButton(onClick = onHistory, enabled = !state.running) {
                Icon(painterResource(R.drawable.ph_clock), strings.history, Modifier.size(20.dp), if (showHistory) orange else text)
            }
            IconButton(onClick = onNewChat, enabled = !state.running) {
                Icon(painterResource(R.drawable.ph_plus), strings.newChat, Modifier.size(20.dp), text)
            }
            IconButton(onClick = onDismiss) {
                Icon(painterResource(R.drawable.ph_x), strings.close, Modifier.size(19.dp), text)
            }
        }
        if (showHistory) {
            LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (conversations.isEmpty()) item {
                    Text(strings.historyEmpty, Modifier.padding(vertical = 24.dp), color = secondary)
                }
                items(conversations, key = { it.id }) { conversation ->
                    Row(
                        Modifier.fillMaxWidth().background(bubble, RoundedCornerShape(16.dp))
                            .clickable { onOpenConversation(conversation.id) }.padding(start = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(conversation.title.ifBlank { strings.title }, Modifier.weight(1f).padding(vertical = 14.dp), color = text, maxLines = 2)
                        IconButton(onClick = { onDeleteConversation(conversation.id) }) {
                            Icon(painterResource(R.drawable.ph_x), strings.deleteChat, Modifier.size(16.dp), secondary)
                        }
                    }
                }
            }
            return@Column
        }
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f),
            state = list,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (state.turns.isEmpty()) item {
                MascotEmptyState(
                    scene = MascotScene.Question,
                    title = strings.empty,
                    modifier = Modifier.fillMaxWidth(),
                    illustrationSize = 132.dp,
                    titleColor = text,
                    subtitleColor = secondary,
                )
                for (example in strings.examples) {
                    TextButton(
                        onClick = { onSend(example) },
                        colors = ButtonDefaults.textButtonColors(contentColor = text),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(example) }
                }
            }
            items(state.turns) { turn ->
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val attached = AgentAttachments.note(turn.attachments).ifEmpty { turn.note }
                    if (turn.question.isNotBlank() || attached.isNotEmpty()) Column(
                        Modifier.align(Alignment.End).background(bubble, RoundedCornerShape(18.dp)).padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (turn.question.isNotBlank()) Text(turn.question, color = text)
                        if (attached.isNotEmpty()) Text(attached, color = secondary, style = MaterialTheme.typography.labelMedium)
                    }
                    for (card in turn.cards) AgentConfirmation(card, strings, text, secondary, bubble, onDecision)
                    turn.answer?.let { Text(it, color = text) }
                    turn.surface?.let(AgentSurface::parse)?.let {
                        AgentSurfaceView(it, dark, enabled = !state.running && turn === state.turns.lastOrNull(), onAction = onAction)
                    }
                    turn.problem?.let { Text(strings.problem(it), color = secondary) }
                }
            }
            item {
                if (state.running && state.turns.lastOrNull()?.cards?.none { it.outcome == null } == true) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), color = orange, strokeWidth = 2.dp)
                        Text(if (state.searching) strings.searching else strings.thinking, color = secondary)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        notice?.let { Text(it, Modifier.padding(top = 4.dp), color = orange, style = MaterialTheme.typography.labelMedium) }
        AgentComposer(
            draft = draft,
            maxChars = AgentMode.FULL.maxChars,
            attachments = attachments,
            running = state.running,
            strings = strings,
            dark = dark,
            onDraft = onDraft,
            onRemoveAttachment = onRemoveAttachment,
            onAttach = onAttach,
            onSend = { onSend(draft) },
            modifier = Modifier.padding(top = 8.dp, bottom = 14.dp),
            thinking = thinking,
            onThinking = onThinking,
        )
    }
}

@Composable
internal fun AgentConfirmation(
    card: AgentCard,
    strings: AgentStrings,
    text: Color,
    secondary: Color,
    bubble: Color,
    onDecision: (String, Boolean) -> Unit,
) {
    val proposal = card.proposal
    val outcome = card.outcome
    if (outcome != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val confirmed = outcome == AgentActionOutcome.CONFIRMED
            Icon(painterResource(if (confirmed) R.drawable.ph_check else R.drawable.ph_x), null, Modifier.size(16.dp), if (confirmed) green else secondary)
            Text("${proposal.title} · ${strings.outcome(outcome)}", color = text, style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    Box(Modifier.fillMaxWidth().background(bubble, RoundedCornerShape(18.dp))) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(proposal.title, color = text, fontWeight = FontWeight.SemiBold)
            Text(strings.change(proposal.change), color = secondary, style = MaterialTheme.typography.bodyMedium)
            val merge = proposal.change as? AgentChange.Merge
            merge?.removedTitles?.forEach { Text("• $it", color = text, style = MaterialTheme.typography.bodyMedium) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onDecision(proposal.id, true) },
                    colors = ButtonDefaults.buttonColors(containerColor = orange, contentColor = Color.Black),
                ) { Text(strings.confirm(proposal.change)) }
                OutlinedButton(onClick = { onDecision(proposal.id, false) }) { Text(strings.reject, color = text) }
            }
        }
    }
}
