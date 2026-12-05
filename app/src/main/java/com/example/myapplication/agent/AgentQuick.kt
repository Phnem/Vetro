package com.example.myapplication.agent

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myapplication.SimpGlassCard
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.kyant.backdrop.Backdrop
import com.phnem.vetro.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private val orange = Color(0xFFE85002)

/**
 * Как открыть полный чат из любого места рабочей области. Параметр — id сохранённого разговора, который надо продолжить, или null.
 * Ставит WorkspaceScreen, где живёт шторка; вне рабочей области значения нет и кнопки перехода тоже.
 */
internal val LocalAgentOpener = staticCompositionLocalOf<((String?) -> Unit)?> { null }

/**
 * ИИ-агент доступен для быстрого режима: включён в настройках, подписка есть, сервер знает режимы (skill ≥ 4).
 * Возвращает квоту, а не флаг: она нужна самой панели. null — пузырька нет.
 */
@Composable
internal fun rememberAgentQuickQuota(): AgentQuota? {
    val preferences: AgentPreferences = koinInject()
    val enabled by preferences.enabled.collectAsStateWithLifecycle(initialValue = false)
    val status by preferences.status.collectAsStateWithLifecycle()
    LaunchedEffect(enabled) { if (enabled && status == null) preferences.refresh() }
    val available = (status as? AgentResult.Success)?.value
        ?.takeIf { enabled && it.enabled && it.entitled && (it.skill ?: 0) >= 4 }
    return available?.quota
}

/**
 * Состояние быстрого режима: свой разговор, поле ввода, вложения. Живёт рядом с полосой поиска на главной.
 * Панель ([Panel]) стоит на месте поиска, а меню вложений ([Overlay]) — отдельным полноразмерным соседом: меню растёт от кнопки
 * вверх и влево и не помещается в ряду высотой в одну строку.
 */
@Stable
internal class AgentQuickState(
    val loop: AgentLoop,
    val strings: AgentStrings,
    val ru: Boolean,
    private val scope: CoroutineScope,
    private val store: AgentChatHistory,
) {
    private var chatId = AgentChatHistory.newId()

    private suspend fun onFinished() {
        loop.snapshot(chatId, AgentMode.QUICK, System.currentTimeMillis())?.let { runCatching { store.save(it) } }
    }

    /** Сохранить разговор и сказать, под каким id его открыть в полном чате (null — сохранять нечего). */
    fun saveForFull(done: (String?) -> Unit) {
        scope.launch {
            val snapshot = loop.snapshot(chatId, AgentMode.QUICK, System.currentTimeMillis())
            val saved = snapshot != null && runCatching { store.save(snapshot) }.isSuccess
            done(if (saved) chatId else null)
        }
    }

    var draft by mutableStateOf("")
    var attachments by mutableStateOf<List<AgentAttachment>>(emptyList())
    var notice by mutableStateOf<String?>(null)
    private var job: Job? = null
    internal lateinit var attach: AgentAttachController

    fun send() {
        if (draft.isBlank() && attachments.isEmpty()) return
        val text = draft
        val sent = attachments
        if (submit(text, sent)) {
            draft = ""
            attachments = emptyList()
        }
    }

    /** Кнопка на карточке: её текст идёт следующим вопросом, вложения из поля остаются при нём. */
    fun act(action: SurfaceAction) {
        action.context["text"]?.takeIf { action.name == SurfaceAction.ASK }?.let { submit(it.take(AgentMode.QUICK.maxChars), emptyList()) }
    }

    private fun submit(text: String, sent: List<AgentAttachment>): Boolean {
        if (loop.state.value.running || job?.isActive == true) return false
        notice = null
        job = scope.launch {
            loop.send(text, if (ru) "ru" else "en", AgentMode.QUICK, attachments = sent)
            onFinished()
        }
        return true
    }

    fun cancel() {
        job?.cancel()
    }

    @Composable
    fun Overlay(backdrop: Backdrop) = attach.Overlay(backdrop)

    @Composable
    fun Panel(backdrop: Backdrop, onClose: () -> Unit, modifier: Modifier = Modifier, onOpenFull: ((String?) -> Unit)? = null) {
        val dark = isAppInDarkTheme()
        val text = if (dark) Color(0xFFF3F3F3) else Color(0xFF191919)
        val secondary = if (dark) Color(0xFFB9B9B9) else Color(0xFF555555)
        val bubble = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f)
        val state by loop.state.collectAsStateWithLifecycle()
        val focus = remember { FocusRequester() }
        val scroll = rememberScrollState()
        LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        LaunchedEffect(state.turns.lastOrNull(), state.running) { scroll.animateScrollTo(scroll.maxValue) }
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.turns.isNotEmpty()) {
                SimpGlassCard(backdrop, Modifier.fillMaxWidth(), RoundedCornerShape(24.dp)) {
                    Column(
                        Modifier.fillMaxWidth().heightIn(max = 340.dp).verticalScroll(scroll).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        for (turn in state.turns.takeLast(2)) {
                            val attached = AgentAttachments.note(turn.attachments).ifEmpty { turn.note }
                            if (turn.question.isNotBlank() || attached.isNotEmpty()) Column(
                                Modifier.align(Alignment.End).background(bubble, RoundedCornerShape(16.dp)).padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                if (turn.question.isNotBlank()) Text(turn.question, color = text)
                                if (attached.isNotEmpty()) Text(attached, color = secondary, style = MaterialTheme.typography.labelMedium)
                            }
                            for (card in turn.cards) AgentConfirmation(card, strings, text, secondary, bubble, loop::decide)
                            turn.answer?.let { Text(it, color = text) }
                            turn.surface?.let(AgentSurface::parse)?.let {
                                AgentSurfaceView(it, dark, enabled = !state.running && turn === state.turns.lastOrNull(), onAction = ::act)
                            }
                            turn.problem?.let { Text(strings.problem(it), color = secondary) }
                        }
                        if (state.running && state.turns.lastOrNull()?.cards?.none { it.outcome == null } == true) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                CircularProgressIndicator(Modifier.size(16.dp), color = orange, strokeWidth = 2.dp)
                                Text(if (state.searching) strings.searching else strings.thinking, color = secondary)
                            }
                        }
                    }
                }
            }
            SimpGlassCard(backdrop, Modifier.fillMaxWidth(), RoundedCornerShape(28.dp)) {
                Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 6.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(painterResource(R.drawable.ph_sparkle_fill), null, Modifier.size(16.dp), orange)
                        Text(
                            strings.quickTitle,
                            Modifier.weight(1f).padding(start = 8.dp),
                            color = text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                        )
                        if (onOpenFull != null && state.turns.isNotEmpty() && !state.running) {
                            TextButton(onClick = { cancel(); saveForFull(onOpenFull) }) {
                                Text(strings.openFull, color = orange, style = MaterialTheme.typography.labelMedium)
                            }
                        } else {
                            state.quota?.let { Text(strings.quota(it), color = secondary, style = MaterialTheme.typography.labelSmall) }
                        }
                        IconButton(onClick = { cancel(); onClose() }, Modifier.size(36.dp)) {
                            Icon(painterResource(R.drawable.ph_x), strings.quickClose, Modifier.size(16.dp), text)
                        }
                    }
                    notice?.let { Text(it, color = orange, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(bottom = 4.dp)) }
                    AgentComposer(
                        draft = draft,
                        maxChars = AgentMode.QUICK.maxChars,
                        attachments = attachments,
                        running = state.running,
                        strings = strings,
                        dark = dark,
                        onDraft = { draft = it; notice = null },
                        onRemoveAttachment = { index -> attachments = attachments.filterIndexed { i, _ -> i != index } },
                        onAttach = attach::open,
                        onSend = ::send,
                        maxLines = 3,
                        focusRequester = focus,
                    )
                }
            }
        }
    }
}

@Composable
internal fun rememberAgentQuick(ru: Boolean, quota: AgentQuota?): AgentQuickState {
    val api: AgentApi = koinInject()
    val registry: ToolRegistry = koinInject()
    val store: AgentChatHistory = koinInject()
    val scope = rememberCoroutineScope()
    val strings = remember(ru) { AgentStrings(ru) }
    val quick = remember(api, registry, ru) { AgentQuickState(AgentLoop(api, registry, quota), strings, ru, scope, store) }
    quick.attach = rememberAgentAttach(
        strings = strings,
        current = quick.attachments,
        onAdd = { quick.attachments = quick.attachments + it; quick.notice = null },
        onProblem = { quick.notice = it },
    )
    return quick
}

/** Круглая кнопка быстрого режима справа от полосы поиска, того же размера и стекла, что и кнопка поиска в доке. */
@Composable
internal fun AgentQuickBubble(
    backdrop: Backdrop,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SimpGlassCard(
        backdrop,
        modifier.size(56.dp).clip(CircleShape).clickable(onClick = onClick),
        CircleShape,
    ) {
        Icon(painterResource(R.drawable.ph_sparkle_fill), contentDescription, Modifier.size(24.dp), orange)
    }
}
