package com.example.myapplication.agent

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myapplication.SimpGlassCard
import com.example.myapplication.ui.shared.theme.BrandOrange
import com.kyant.backdrop.Backdrop
import com.phnem.vetro.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private val orange = Color(0xFFE85002)

/**
 * Как открыть полный чат из любого места рабочей области. Параметр — id сохранённого разговора, который надо продолжить, или null.
 * Ставит WorkspaceScreen: он открывает маршрут полного чата. Вне рабочей области значения нет и кнопки перехода тоже.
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
 * Экран ([Screen]) занимает всё окно, как полный чат, но без истории и рассуждения. Каждое открытие начинается с чистого
 * листа ([reset]): прежний разговор уже сохранён в историю по ходу ответов и открывается из полного чата.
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
    internal lateinit var library: AgentLibrary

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
    fun act(action: SurfaceAction, onOpenEntry: (String) -> Unit = {}) {
        when (action.name) {
            SurfaceAction.ASK -> action.context["text"]?.let { submit(it.take(AgentMode.QUICK.maxChars), emptyList()) }
            // Id приходит с сервера: открываем только видимую запись коллекции, не из секретной папки.
            SurfaceAction.OPEN_ENTRY -> action.context["id"]?.let { id ->
                scope.launch { if (library.item(id)?.anime != null) onOpenEntry(id) }
            }
        }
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

    /**
     * Чистый лист для нового открытия: поле и вложения пустеют сразу, разговор забывается, как только отменённый вопрос
     * отпустит замок цикла. Новый id — следующий разговор ляжет в историю отдельной строкой.
     */
    fun reset() {
        val running = job
        running?.cancel()
        draft = ""
        attachments = emptyList()
        notice = null
        chatId = AgentChatHistory.newId()
        scope.launch {
            running?.join()
            loop.reset()
        }
    }

    @Composable
    fun Screen(
        onClose: () -> Unit,
        modifier: Modifier = Modifier,
        onOpenFull: ((String?) -> Unit)? = null,
        onOpenEntry: (String) -> Unit = {},
        focusDelayMs: Long = 0L,
    ) {
        val palette = rememberAgentPalette()
        val state by loop.state.collectAsStateWithLifecycle()
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            if (focusDelayMs > 0) delay(focusDelayMs)
            runCatching { focus.requestFocus() }
        }
        val close = { cancel(); onClose() }
        BackHandler(onBack = close)
        AgentPageFrame(
            palette = palette,
            modifier = modifier,
            header = {
                AgentHeader(
                    palette = palette,
                    title = strings.quickTitle,
                    subtitle = strings.quotaOrNull(state),
                    working = state.running,
                    leading = { AgentRoundButton(R.drawable.ph_x, strings.quickClose, palette, floating = true, onClick = close) },
                    trailing = {
                        if (onOpenFull != null && state.turns.isNotEmpty() && !state.running) {
                            Text(
                                strings.fullChat,
                                Modifier.agentFloating(CircleShape, palette).clip(CircleShape).background(palette.surface)
                                    .agentPressable { cancel(); saveForFull(onOpenFull) }.padding(horizontal = 14.dp, vertical = 10.dp),
                                color = palette.text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                            )
                        }
                    },
                )
            },
            bottom = {
                AgentBottomBar(
                    palette = palette,
                    strings = strings,
                    mode = AgentMode.QUICK,
                    state = state,
                    draft = draft,
                    attachments = attachments,
                    notice = notice,
                    attach = attach,
                    onDraft = { draft = it; notice = null },
                    onRemoveAttachment = { index -> attachments = attachments.filterIndexed { i, _ -> i != index } },
                    onSend = ::send,
                    focusRequester = focus,
                )
            },
        ) { padding ->
            AgentConversation(
                palette = palette,
                strings = strings,
                state = state,
                onExample = { text -> submit(text.take(AgentMode.QUICK.maxChars), emptyList()) },
                onAction = { act(it, onOpenEntry) },
                onDecision = loop::decide,
                contentPadding = padding,
                hint = strings.quickHint,
            )
        }
        attach.Overlay(palette)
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
    quick.library = koinInject()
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
