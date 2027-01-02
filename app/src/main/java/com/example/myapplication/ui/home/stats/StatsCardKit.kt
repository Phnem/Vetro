package com.example.myapplication.ui.home.stats

import com.example.myapplication.ui.design.step
import com.example.myapplication.ui.design.corner
import com.example.myapplication.ui.design.DesignTones
import com.example.myapplication.ui.design.DesignSwitch
import com.example.myapplication.ui.design.orNext
import com.example.myapplication.ui.design.touchOnly
import com.example.myapplication.ui.design.Icon
import com.example.myapplication.ui.design.RoundedCornerShape
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.padding
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.SnProFamily
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

// ==========================================
// Общие детали карточек статистики: коралловая карточка, белые столбцы и плитки, чёрное
// выделение и белый пузырёк с пояснением над выбранным элементом.
// Нажатие по элементу выделяет его, нажатие по самой карточке переворачивает её.
// ==========================================

internal object StatsColors {
    val Card get() = Color(0xFFFF4E3C).next { active }
    /** Выбранный элемент и пилюля под его подписью. */
    val Ink get() = Color(0xFF141211).next { action }
    /** Подпись на выбранном элементе. */
    val OnInk get() = Color.White.next { onAction }
    /** Текст на светлых плитках. */
    val InkOnLight get() = Color(0xFF1A1513).next { ink }
    val OnCard get() = Color.White.next { ink }
    val OnCardMuted get() = Color.White.copy(alpha = 0.8f).next { inkSoft }
    val Track get() = Color.White.copy(alpha = 0.18f).next { ink.copy(alpha = .12f) }
    val Fill get() = Color.White.copy(alpha = 0.76f).next { ink.copy(alpha = .62f) }
    val Chip get() = Color.White.copy(alpha = 0.34f).next { ink.copy(alpha = .14f) }
    val Tile get() = Color.White.copy(alpha = 0.66f).next { ink.copy(alpha = .10f) }
    /** Всплывающая подпись и меню выбора поверх карточки. */
    val Bubble get() = Color.White.next { page }

    private inline fun Color.next(tone: DesignTones.() -> Color) = orNext(DesignSwitch.dark, tone)
}

internal fun statsText(size: TextUnit, weight: FontWeight = FontWeight.Normal, color: Color = StatsColors.OnCard) =
    TextStyle(fontFamily = SnProFamily, fontSize = size, fontWeight = weight, color = color)

/** Нажатие без ряби: выделение само по себе и есть отклик. Событие не доходит до переворота карточки. */
internal fun Modifier.statsTap(onClick: () -> Unit): Modifier = composed {
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = touchOnly, onClick = onClick)
}

/**
 * Нажатие по нарисованной на Canvas фигуре. [hit] возвращает, во что попали; мимо фигуры событие
 * не потребляется и достаётся карточке (переворот). [key] обязан меняться вместе с данными и
 * геометрией: по нему пересоздаются [hit] и [onTap].
 */
internal fun <T : Any> Modifier.statsTapTargets(
    key: Any?,
    hit: (position: Offset, size: IntSize) -> T?,
    onTap: (T) -> Unit,
): Modifier = pointerInput(key) {
    awaitEachGesture {
        val down = awaitFirstDown()
        val target = hit(down.position, size) ?: return@awaitEachGesture
        down.consume()
        val up = waitForUpOrCancellation() ?: return@awaitEachGesture
        up.consume()
        onTap(target)
    }
}

/** Пузырёк: текст и точка в координатах родительского Box, на которую указывает хвостик. */
internal data class StatsTip(val text: String, val anchor: Offset)

@Composable
internal fun BoxScope.StatsTooltipLayer(tip: StatsTip?) {
    // Последний пузырёк нужен, чтобы было чему гаснуть, когда выбор сняли.
    val last = remember { arrayOfNulls<StatsTip>(1) }
    if (tip != null) last[0] = tip
    val current = last[0] ?: return

    // Animatable с нуля: animateFloatAsState при первом показе встал бы сразу в конечное значение.
    val appear = remember { Animatable(0f) }
    val visible = tip != null
    LaunchedEffect(visible) {
        appear.animateTo(
            targetValue = if (visible) 1f else 0f,
            animationSpec = if (visible) MotionTokens.springSnappy() else MotionTokens.springExit(),
        )
    }
    // Между соседними элементами пузырёк переезжает пружиной, а не перепрыгивает.
    val anchor by animateOffsetAsState(current.anchor, MotionTokens.springSnappy(), label = "statsTipAnchor")
    var tailX by remember { mutableFloatStateOf(0f) }

    Layout(
        modifier = Modifier.matchParentSize(),
        content = {
            Text(
                text = current.text,
                style = statsText(13.sp, FontWeight.Bold, StatsColors.InkOnLight),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .widthIn(max = 240.dp)
                    .graphicsLayer {
                        val progress = appear.value
                        alpha = progress.coerceIn(0f, 1f)
                        val scale = 0.92f + 0.08f * progress
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(if (size.width > 0f) tailX / size.width else 0.5f, 1f)
                    }
                    .drawBehind {
                        val tail = 6.dp.toPx()
                        val body = size.height - tail
                        drawRoundRect(
                            color = StatsColors.Bubble,
                            size = Size(size.width, body),
                            cornerRadius = CornerRadius(12.dp.corner().toPx()),
                        )
                        drawPath(
                            Path().apply {
                                moveTo(tailX - tail, body - 1f)
                                lineTo(tailX, size.height)
                                lineTo(tailX + tail, body - 1f)
                                close()
                            },
                            StatsColors.Bubble,
                        )
                    }
                    .padding(start = 12.dp, end = 12.dp, top = 7.dp, bottom = 13.dp),
            )
        },
    ) { measurables, constraints ->
        val bubble = measurables.first().measure(Constraints(maxWidth = constraints.maxWidth))
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = (anchor.x - bubble.width / 2f).roundToInt()
                .coerceIn(0, (constraints.maxWidth - bubble.width).coerceAtLeast(0))
            val edge = 18.dp.toPx().coerceAtMost(bubble.width / 2f)
            tailX = (anchor.x - x).coerceIn(edge, bubble.width - edge)
            bubble.place(x, (anchor.y - bubble.height).roundToInt())
        }
    }
}

/** Заголовок карточки: название, выбор периода (если есть) и кружок «i» — на обороте пояснение. */
@Composable
internal fun StatsCardHeader(title: String, trailing: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = title, style = statsText(17.sp, FontWeight.Bold), modifier = Modifier.weight(1f))
        trailing()
        Spacer(Modifier.width(6.dp.step()))
        Box(
            modifier = Modifier.size(26.dp).clip(CircleShape).background(StatsColors.Chip),
            contentAlignment = Alignment.Center,
        ) {
            Text("i", style = statsText(15.sp, FontWeight.Bold))
        }
    }
}

@Composable
internal fun <T> StatsPeriodPill(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    // Окно меню живёт, пока доигрывает закрытие.
    val appear = remember { Animatable(0f) }
    val visible by remember { derivedStateOf { appear.value > 0.01f } }
    LaunchedEffect(open) {
        appear.animateTo(
            targetValue = if (open) 1f else 0f,
            animationSpec = if (open) MotionTokens.springSnappy() else MotionTokens.springExit(),
        )
    }
    Box {
        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(StatsColors.Chip)
                .statsTap { open = true }
                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label(selected), style = statsText(11.sp, FontWeight.SemiBold), maxLines = 1)
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = StatsColors.OnCard,
                modifier = Modifier.size(16.dp),
            )
        }
        if (open || visible) {
            StatsPeriodMenu(
                options = options,
                selected = selected,
                label = label,
                appear = { appear.value },
                onDismiss = { open = false },
                onSelect = {
                    open = false
                    onSelect(it)
                },
            )
        }
    }
}

/**
 * Меню периода в языке карточек: белая панель, как пузырёк с пояснением, выбранное — чёрная пилюля.
 * Растёт из своей пилюли и схлопывается в неё же.
 */
@Composable
private fun <T> StatsPeriodMenu(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    appear: () -> Float,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
) {
    // Прозрачные поля вокруг панели: без них окно обрезало бы тень.
    val margin = 14.dp
    val offset = with(LocalDensity.current) { IntOffset(margin.roundToPx(), (34.dp - margin).roundToPx()) }
    val shape = RoundedCornerShape(22.dp)
    Popup(
        alignment = Alignment.TopEnd,
        offset = offset,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true),
    ) {
        Column(
            modifier = Modifier
                .graphicsLayer {
                    val progress = appear()
                    alpha = progress.coerceIn(0f, 1f)
                    val scale = 0.92f + 0.08f * progress
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(1f, 0f)
                }
                .padding(margin)
                .shadow(10.dp, shape)
                .background(StatsColors.Bubble, shape)
                .padding(5.dp)
                .width(IntrinsicSize.Max),
        ) {
            options.forEach { option ->
                val on = option == selected
                Text(
                    text = label(option),
                    style = statsText(13.sp, FontWeight.SemiBold, if (on) StatsColors.OnInk else StatsColors.InkOnLight),
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(if (on) StatsColors.Ink else Color.Transparent)
                        .statsTap { onSelect(option) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
    }
}

/** Подпись оси: у выбранного элемента — чёрная пилюля. */
@Composable
internal fun StatsAxisLabel(text: String, selected: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (selected) StatsColors.Ink else Color.Transparent)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = statsText(12.sp, FontWeight.SemiBold, if (selected) StatsColors.OnCard else StatsColors.OnCardMuted),
            maxLines = 1,
        )
    }
}

private val AbbreviationOverrides = mapOf(
    "сёнэн" to "СН",
    "сенен" to "СН",
    "фантастика" to "ФН",
    "shounen" to "SN",
    "shonen" to "SN",
    "sci-fi" to "SF",
)

/**
 * Двухбуквенные подписи жанров под столбцами: «Драма» — ДР, «Приключения» — ПР, «Сёнэн» — СН.
 * В одном наборе подписи не повторяются; расшифровка — на обороте карточки.
 */
internal fun abbreviateGenres(names: List<String>): List<String> {
    val used = HashSet<String>()
    return names.map { name ->
        val words = name.split(' ', '-').filter { it.isNotBlank() }
        val letters = name.filter { it.isLetterOrDigit() }.uppercase()
        if (letters.isEmpty()) return@map "—"
        val candidates = sequence {
            AbbreviationOverrides[name.lowercase()]?.let { yield(it) }
            if (words.size > 1) yield("${words[0].first()}${words[1].first()}".uppercase())
            for (i in 1 until letters.length) yield("${letters[0]}${letters[i]}")
            yield(letters.take(2))
        }
        candidates.firstOrNull { used.add(it) } ?: letters.take(3)
    }
}
