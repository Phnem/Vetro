package com.example.myapplication.agent

import com.example.myapplication.ui.design.step
import com.example.myapplication.ui.design.BrandOrange
import com.example.myapplication.ui.design.Icon
import com.example.myapplication.ui.design.PaddingValues
import com.example.myapplication.ui.design.RoundedCornerShape
import com.example.myapplication.ui.design.StatusSuccess
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.orNext
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.design.spacedBy
import com.example.myapplication.ui.design.nextColors
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues as LayoutPaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.ui.shared.theme.IosDesign
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.phnem.vetro.R

/**
 * Палитра экрана ИИ-агента. Экран сплошной, без стекла (как Details): цвета берутся из [IosDesign], а не из прозрачных
 * белых слоёв, поэтому читаются на любом фоне и не тянут за собой размытие.
 */
internal class AgentPalette(val dark: Boolean) {
    val text: Color = if (dark) Color(0xFFF3F3F3) else Color(0xFF191919)
    val secondary: Color = if (dark) Color(0xFFB9B9B9) else Color(0xFF555555)
    val background: Color = IosDesign.groupedBackground(dark)
    val surface: Color = IosDesign.rowBackground(dark)
    val raised: Color = IosDesign.elevatedCard(dark)
    val separator: Color = IosDesign.separator(dark)

    /** Инверсный акцент, как у кнопки «Скачать» в Details: чёрный в светлой теме, белый в тёмной. */
    val strong: Color = (if (dark) Color.White else Color.Black).orNext(dark) { ink }
    val onStrong: Color = if (dark) Color.Black else Color.White
}

@Composable
internal fun rememberAgentPalette(): AgentPalette {
    val dark = isAppInDarkTheme()
    return remember(dark, nextColors) { AgentPalette(dark) }
}

/** Сжатие под пальцем: тот же отклик, что у остальных нажимаемых плиток приложения. */
@Composable
internal fun Modifier.agentPressable(enabled: Boolean = true, role: Role = Role.Button, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && enabled) 0.94f else 1f, MotionTokens.press(), label = "agentPress")
    return this
        .scale(scale)
        .clickable(interactionSource = source, indication = null, enabled = enabled, role = role, onClick = onClick)
}

/** Круглая кнопка шапки и композера: сплошная, не стеклянная. */
@Composable
internal fun AgentRoundButton(
    icon: Int,
    description: String,
    palette: AgentPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = palette.text,
    size: Dp = 42.dp,
    iconSize: Dp = 20.dp,
    container: Color = palette.surface,
    floating: Boolean = false,
) {
    Box(
        modifier.size(size).then(if (floating) Modifier.agentFloating(CircleShape, palette) else Modifier).clip(CircleShape)
            .background(container).agentPressable(enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), description, Modifier.size(iconSize), if (enabled) tint else tint.copy(alpha = 0.4f))
    }
}

/** Искра агента: пока он думает, медленно поворачивается и «дышит». */
@Composable
internal fun AgentSparkle(active: Boolean, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    if (active) {
        val transition = rememberInfiniteTransition(label = "agentSparkle")
        val turn by transition.animateFloat(
            0f, 360f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "agentSparkleTurn",
        )
        val pulse by transition.animateFloat(
            0.88f, 1.12f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "agentSparklePulse",
        )
        Icon(painterResource(R.drawable.ph_sparkle_fill), null, modifier.size(size).rotate(turn).scale(pulse), BrandOrange)
    } else {
        Icon(painterResource(R.drawable.ph_sparkle_fill), null, modifier.size(size), BrandOrange)
    }
}

/** Три точки ожидания: волна прозрачности со сдвигом. */
@Composable
internal fun AgentTypingDots(color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "agentDots")
    Row(modifier, horizontalArrangement = spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { index ->
            val level by transition.animateFloat(
                0.25f, 1f,
                infiniteRepeatable(
                    keyframes {
                        durationMillis = 1200
                        0.25f at (index * 160)
                        1f at (index * 160 + 280)
                        0.25f at (index * 160 + 560)
                    },
                ),
                label = "agentDot$index",
            )
            Box(Modifier.size(7.dp).alpha(level).background(color, CircleShape))
        }
    }
}

/**
 * Каркас экрана агента: тёплая засветка сверху, как у настроек. Шапка и нижняя панель плавают над лентой, а не стоят на
 * подложках: лента занимает весь экран и уходит под них, отступы ([PaddingValues] в content) равны их высоте. Нижняя
 * панель поднимается над клавиатурой (`imePadding`), системные панели учтены, так что каркас годится и как маршрут, и
 * как полноэкранный оверлей.
 */
@Composable
internal fun AgentPageFrame(
    palette: AgentPalette,
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    bottom: @Composable () -> Unit = {},
    content: @Composable (LayoutPaddingValues) -> Unit,
) {
    val density = LocalDensity.current
    var headerHeight by remember { mutableIntStateOf(0) }
    var bottomHeight by remember { mutableIntStateOf(0) }
    Box(modifier.fillMaxSize().background(palette.background).background(IosDesign.screenGradient(palette.dark))) {
        Box(Modifier.fillMaxSize().imePadding().navigationBarsPadding()) {
            content(with(density) { PaddingValues(top = headerHeight.toDp() + 4.dp, bottom = bottomHeight.toDp() + 4.dp) })
            Box(Modifier.align(Alignment.TopCenter).onSizeChanged { headerHeight = it.height }.statusBarsPadding()) { header() }
            Box(Modifier.align(Alignment.BottomCenter).onSizeChanged { bottomHeight = it.height }) { bottom() }
        }
    }
}

/** Плавающая плашка шапки и композера: сплошная, с мягкой тенью, чтобы читалась над лентой. */
internal fun Modifier.agentFloating(shape: androidx.compose.ui.graphics.Shape, palette: AgentPalette): Modifier =
    shadow(if (palette.dark) 10.dp else 8.dp, shape, clip = false, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.25f))

@Composable
internal fun AgentHeader(
    palette: AgentPalette,
    title: String,
    subtitle: String?,
    working: Boolean,
    leading: @Composable () -> Unit,
    trailing: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = spacedBy(8.dp),
    ) {
        leading()
        Row(
            Modifier.weight(1f).heightIn(min = 42.dp).agentFloating(CircleShape, palette).clip(CircleShape).background(palette.surface)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = spacedBy(8.dp),
        ) {
            AgentSparkle(working, size = 20.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    title, color = palette.text, style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) Text(subtitle, color = palette.secondary, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
        trailing()
    }
}

/** Чип вложения: в поле ввода с крестиком, в отправленном сообщении без него. */
@Composable
internal fun AgentChip(
    icon: Int,
    label: String,
    palette: AgentPalette,
    modifier: Modifier = Modifier,
    onRemove: (() -> Unit)? = null,
    removeDescription: String = "",
) {
    Row(
        modifier.clip(CircleShape).background(palette.raised).padding(start = 10.dp, end = if (onRemove != null) 2.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(16.dp), BrandOrange)
        Text(
            label.take(30), Modifier.padding(start = 6.dp, end = if (onRemove != null) 2.dp else 0.dp, top = 7.dp, bottom = 7.dp),
            color = palette.text, style = MaterialTheme.typography.labelLarge, maxLines = 1,
        )
        if (onRemove != null) {
            Box(Modifier.size(30.dp).agentPressable(onClick = onRemove), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ph_x), removeDescription, Modifier.size(13.dp), palette.secondary)
            }
        }
    }
}

internal fun AgentAttachment.iconRes(): Int = when (this) {
    is AgentAttachment.Title -> R.drawable.ph_film_slate_fill
    is AgentAttachment.Image -> R.drawable.ph_image
    is AgentAttachment.File -> R.drawable.ph_folder_plus
}

/** Вложения отправленного хода: живые — по типу, восстановленные из истории — по тексту «[название]». */
private data class SentChip(val icon: Int, val label: String)

private fun sentChips(turn: AgentChatTurn, strings: AgentStrings): List<SentChip> {
    if (turn.attachments.isNotEmpty()) return turn.attachments.map { SentChip(it.iconRes(), it.label(strings)) }
    return turn.note.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
        val name = line.removePrefix("[").removeSuffix("]")
        val image = name == "image"
        SentChip(if (image) R.drawable.ph_image else R.drawable.ph_film_slate_fill, if (image) strings.attachImage else name)
    }
}

@Composable
private fun UserBubble(turn: AgentChatTurn, strings: AgentStrings, palette: AgentPalette, modifier: Modifier) {
    val chips = sentChips(turn, strings)
    if (turn.question.isBlank() && chips.isEmpty()) return
    Column(modifier.widthIn(max = 320.dp), horizontalAlignment = Alignment.End, verticalArrangement = spacedBy(6.dp)) {
        for (chip in chips) AgentChip(chip.icon, chip.label, palette)
        if (turn.question.isNotBlank()) {
            Box(
                Modifier.clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp))
                    .background(palette.strong).padding(horizontal = 14.dp, vertical = 10.dp),
            ) { Text(turn.question, color = palette.onStrong, style = MaterialTheme.typography.bodyLarge) }
        }
    }
}

@Composable
internal fun AgentConfirmation(card: AgentCard, strings: AgentStrings, palette: AgentPalette, onDecision: (String, Boolean) -> Unit) {
    val proposal = card.proposal
    val outcome = card.outcome
    if (outcome != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacedBy(8.dp)) {
            val confirmed = outcome == AgentActionOutcome.CONFIRMED
            Icon(
                painterResource(if (confirmed) R.drawable.ph_check else R.drawable.ph_x), null,
                Modifier.size(16.dp), if (confirmed) StatusSuccess else palette.secondary,
            )
            Text("${proposal.title} · ${strings.outcome(outcome)}", color = palette.text, style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(palette.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = spacedBy(8.dp)) {
            Text(proposal.title, color = palette.text, fontWeight = FontWeight.SemiBold)
            Text(strings.change(proposal.change), color = palette.secondary, style = MaterialTheme.typography.bodyMedium)
            val listed = when (val change = proposal.change) {
                is AgentChange.Merge -> change.removedTitles
                is AgentChange.Delete -> change.titles
                else -> emptyList()
            }
            listed.forEach { Text("• $it", color = palette.text, style = MaterialTheme.typography.bodyMedium) }
            Row(horizontalArrangement = spacedBy(8.dp)) {
                Button(
                    onClick = { onDecision(proposal.id, true) },
                    colors = ButtonDefaults.buttonColors(containerColor = BrandOrange, contentColor = Color.Black),
                ) { Text(strings.confirm(proposal.change)) }
                OutlinedButton(onClick = { onDecision(proposal.id, false) }) { Text(strings.reject, color = palette.text) }
            }
        }
    }
}

/** Ход разговора: вопрос, карточки подтверждения, ответ, поверхность с карточками каталога. Новый ход въезжает пружиной. */
@Composable
private fun TurnView(
    turn: AgentChatTurn,
    last: Boolean,
    state: AgentChatState,
    strings: AgentStrings,
    palette: AgentPalette,
    onAction: (SurfaceAction) -> Unit,
    onDecision: (String, Boolean) -> Unit,
) {
    // Анимируется только ход, который только что задан; восстановленный из истории появляется сразу.
    val visible = remember { MutableTransitionState(turn.answer != null).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = visible,
        enter = fadeIn(tween(220)) + slideInVertically(MotionTokens.sheetPresent()) { it / 6 },
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = spacedBy(12.dp)) {
            UserBubble(turn, strings, palette, Modifier.align(Alignment.End))
            for (card in turn.cards) AgentConfirmation(card, strings, palette, onDecision)
            turn.answer?.let { answer ->
                Text(remember(answer) { renderAgentMarkdown(answer) }, color = palette.text, style = MaterialTheme.typography.bodyLarge)
            }
            turn.surface?.let(AgentSurface::parse)?.let {
                AgentSurfaceView(it, palette.dark, enabled = !state.running && last, onAction = onAction)
            }
            turn.problem?.let { Text(strings.problem(it), color = palette.secondary) }
        }
    }
}

/** Лента разговора. Пока разговор пуст, показывает маскота и примеры вопросов. */
@Composable
internal fun AgentConversation(
    palette: AgentPalette,
    strings: AgentStrings,
    state: AgentChatState,
    onExample: (String) -> Unit,
    onAction: (SurfaceAction) -> Unit,
    onDecision: (String, Boolean) -> Unit,
    contentPadding: LayoutPaddingValues,
    hint: String? = null,
) {
    val list = rememberLazyListState()
    LaunchedEffect(state.turns.lastOrNull(), state.searching, state.running) {
        if (state.turns.isNotEmpty()) list.animateScrollToItem(state.turns.size)
    }
    if (state.turns.isEmpty()) {
        AgentEmptyState(palette, strings, onExample, contentPadding, hint)
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        state = list,
        contentPadding = PaddingValues(
            start = 18.dp, end = 18.dp,
            top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 8.dp,
        ),
        verticalArrangement = spacedBy(16.dp),
    ) {
        items(state.turns.size) { index ->
            TurnView(state.turns[index], index == state.turns.lastIndex, state, strings, palette, onAction, onDecision)
        }
        item {
            if (state.running && state.turns.lastOrNull()?.cards?.none { it.outcome == null } == true) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacedBy(10.dp)) {
                    AgentTypingDots(BrandOrange)
                    Text(
                        if (state.searching) strings.searching else strings.thinking,
                        color = palette.secondary, style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Spacer(Modifier.height(4.dp.step()))
        }
    }
}

/** Подпись об ошибке и поле ввода: нижняя плавающая панель быстрого и полного чата. */
@Composable
internal fun AgentBottomBar(
    palette: AgentPalette,
    strings: AgentStrings,
    mode: AgentMode,
    state: AgentChatState,
    draft: String,
    attachments: List<AgentAttachment>,
    notice: String?,
    attach: AgentAttachController,
    onDraft: (String) -> Unit,
    onRemoveAttachment: (Int) -> Unit,
    onSend: () -> Unit,
    thinking: Boolean? = null,
    onThinking: (Boolean) -> Unit = {},
    focusRequester: FocusRequester? = null,
) {
    Column {
        notice?.let {
            Text(it, Modifier.padding(horizontal = 22.dp, vertical = 4.dp), color = BrandOrange, style = MaterialTheme.typography.labelMedium)
        }
        AgentComposer(
            palette = palette,
            draft = draft,
            maxChars = mode.maxChars,
            attachments = attachments,
            running = state.running,
            strings = strings,
            attach = attach,
            onDraft = onDraft,
            onRemoveAttachment = onRemoveAttachment,
            onSend = onSend,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp).agentFloating(RoundedCornerShape(26.dp), palette),
            thinking = thinking,
            onThinking = onThinking,
            focusRequester = focusRequester,
        )
    }
}

/**
 * Пустой чат: крупное приветствие слева и сетка 2×2 карточек тем у нижнего края, над полем ввода. Карточки сплошные, значок —
 * инверсный кружок (как кнопка «Скачать» в Details), подпись внизу. Тап отправляет вопрос темы.
 */
@Composable
private fun AgentEmptyState(
    palette: AgentPalette,
    strings: AgentStrings,
    onExample: (String) -> Unit,
    contentPadding: LayoutPaddingValues,
    hint: String?,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // Под клавиатурой места мало: карточки показываем целыми рядами, а не сжатыми в полоску.
    val room = maxHeight - contentPadding.calculateTopPadding() - contentPadding.calculateBottomPadding()
    val rows = ((room.value - 120f) / 122f).toInt().coerceIn(0, 2)
    Column(
        Modifier.fillMaxSize().padding(
            start = 20.dp, end = 20.dp,
            top = contentPadding.calculateTopPadding() + 8.dp, bottom = contentPadding.calculateBottomPadding() + 8.dp,
        ),
    ) {
        Spacer(Modifier.weight(1f))
        Text(
            strings.greetingTop, color = palette.text,
            fontSize = 36.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp,
        )
        Text(
            strings.greetingBottom, color = palette.secondary,
            fontSize = 36.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp,
        )
        if (!hint.isNullOrBlank()) {
            Text(hint, Modifier.padding(top = 10.dp), color = palette.secondary, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.weight(1.1f))
        Column(verticalArrangement = spacedBy(10.dp)) {
            strings.topics.chunked(2).take(rows).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = spacedBy(10.dp)) {
                    row.forEach { topic -> AgentTopicCard(topic, palette, Modifier.weight(1f)) { onExample(topic.prompt) } }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
    }
}

@Composable
private fun AgentTopicCard(topic: AgentTopic, palette: AgentPalette, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.height(112.dp).clip(RoundedCornerShape(22.dp)).background(palette.surface)
            .agentPressable(onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(Modifier.size(34.dp).background(palette.strong, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(topic.icon), null, Modifier.size(16.dp), palette.onStrong)
        }
        Text(topic.label, color = palette.text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
