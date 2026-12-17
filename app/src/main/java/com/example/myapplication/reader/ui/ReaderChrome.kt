package com.example.myapplication.reader.ui

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.ui.shared.theme.BrandOrange
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.utils.Haptic
import com.example.myapplication.utils.performHaptic
import com.phnem.vetro.R
import java.util.Date
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Что из управления читалкой сейчас на экране: ничего, нижний ряд или ряд с ползунком и главами. */
enum class ReaderChromeState {
    HIDDEN, BAR, PANEL;

    /** Тап по середине листа: достать ряд или убрать; развёрнутую панель — свернуть. Разворачивает стрелка ряда. */
    fun onTap(): ReaderChromeState = when (this) {
        HIDDEN, PANEL -> BAR
        BAR -> HIDDEN
    }

    fun dragDown(): ReaderChromeState = if (this == PANEL) BAR else HIDDEN
}

/** Как листается книга: лентой или страницами. */
enum class ReaderFlow { SCROLL, PAGE }

/** Круглая кнопка ряда. У манги и книг отличаются только они. */
class ReaderBarAction(
    val icon: ImageVector,
    val label: String,
    val active: Boolean = false,
    /** Куда приставить всплывающую панель: прямоугольник кнопки в координатах корня. */
    val onPositioned: ((Rect) -> Unit)? = null,
    val onClick: () -> Unit,
)

/** Место в тексте для ползунка. [count] = 0 — страницы ещё не посчитаны. */
data class ReaderPageInfo(val index: Int, val count: Int, val fraction: Float)

/**
 * Нижнее управление читалкой, общее для манги и книг: часы, «лента/страницы», две кнопки и шеврон; в развёрнутом виде —
 * ещё номер страницы, ползунок и переход по главам.
 */
@Composable
fun ReaderChrome(
    state: ReaderChromeState,
    onStateChange: (ReaderChromeState) -> Unit,
    colors: ReaderColors,
    ru: Boolean,
    flow: ReaderFlow,
    /** Стрелка направления на выбранном «Страницы» (манга справа налево); null — без неё. */
    pageArrow: String?,
    onFlow: (ReaderFlow) -> Unit,
    actions: List<ReaderBarAction>,
    pages: ReaderPageInfo,
    onSeek: (Int) -> Unit,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    /** Оглавление по тапу на номер страницы; null — у манги главы вынесены в кнопку ряда. */
    onContents: (() -> Unit)? = null,
) {
    val current by rememberUpdatedState(state)
    val change by rememberUpdatedState(onStateChange)
    AnimatedVisibility(
        visible = state != ReaderChromeState.HIDDEN,
        enter = slideInVertically(MotionTokens.springSurface()) { it } + fadeIn(),
        exit = slideOutVertically(MotionTokens.springExit()) { it } + fadeOut(),
        modifier = modifier,
    ) {
        val expanded = state == ReaderChromeState.PANEL
        val animatedCorner by animateDpAsState(if (expanded) 28.dp else 0.dp, MotionTokens.springSurface(), label = "readerPanelCorner")
        // Пружина перелетает ноль, а отрицательный радиус роняет приложение при отрисовке.
        val corner = animatedCorner.coerceAtLeast(0.dp)
        val fill by animateColorAsState(
            if (expanded) colors.panel else colors.panel.copy(alpha = 0f),
            MotionTokens.springSurface(),
            label = "readerPanelFill",
        )
        val shape = RoundedCornerShape(topStart = corner, topEnd = corner)
        Column(
            Modifier
                .fillMaxWidth()
                .then(if (expanded) Modifier.shadow(18.dp, shape, clip = false) else Modifier)
                .clip(shape)
                // В свёрнутом виде под рядом только мягкое затухание листа, без плашки.
                .background(
                    Brush.verticalGradient(
                        0f to colors.page.copy(alpha = 0f),
                        0.42f to colors.page.copy(alpha = 0.94f),
                        1f to colors.page,
                    ),
                )
                .background(fill)
                .pointerInput(Unit) {
                    var total = 0f
                    detectVerticalDragGestures(
                        onDragStart = { total = 0f },
                        onDragEnd = {
                            val threshold = 36.dp.toPx()
                            if (total < -threshold) change(ReaderChromeState.PANEL)
                            else if (total > threshold) change(current.dragDown())
                        },
                    ) { pointer, amount ->
                        pointer.consume()
                        total += amount
                    }
                }
                // Тап по пустому месту панели не должен проваливаться в текст.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .navigationBarsPadding()
                .padding(horizontal = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (expanded) {
                Spacer(Modifier.height(8.dp))
                Box(Modifier.width(42.dp).height(5.dp).clip(CircleShape).background(colors.ink.copy(alpha = 0.18f)))
                Spacer(Modifier.height(16.dp))
            } else {
                Spacer(Modifier.height(18.dp))
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ClockPill(colors)
                FlowSwitch(flow, pageArrow, if (expanded) colors.panel else colors.page, colors, ru, onFlow)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    actions.forEach { RoundAction(it, colors) }
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(MotionTokens.springSurface()) + fadeIn(),
                exit = shrinkVertically(MotionTokens.springExit()) + fadeOut(),
            ) {
                Column {
                    Spacer(Modifier.height(26.dp))
                    PageLine(pages, colors, ru, onContents)
                    Spacer(Modifier.height(10.dp))
                    ReaderSlider(pages, colors, onSeek)
                    Spacer(Modifier.height(24.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                        NavPill(if (ru) "Назад" else "Previous", colors, hasPrevious, back = true, Modifier.weight(1f), onPrevious)
                        NavPill(if (ru) "Дальше" else "Next", colors, hasNext, back = false, Modifier.weight(1f), onNext)
                    }
                    Spacer(Modifier.height(14.dp))
                }
            }

            if (!expanded) {
                val view = LocalView.current
                Box(
                    Modifier
                        .size(width = 72.dp, height = 44.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            performHaptic(view, Haptic.Light)
                            onStateChange(ReaderChromeState.PANEL)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        ImageVector.vectorResource(R.drawable.ph_caret_down),
                        contentDescription = if (ru) "Развернуть управление" else "Expand controls",
                        tint = colors.ink,
                        // Тот же значок, перевёрнутый: свёрнутый ряд раскрывается вверх.
                        modifier = Modifier.size(22.dp).rotate(180f),
                    )
                }
            }
        }
    }
}

@Composable
private fun ClockPill(colors: ReaderColors) {
    val context = LocalContext.current
    val time by produceState(initialValue = DateFormat.getTimeFormat(context).format(Date())) {
        while (true) {
            value = DateFormat.getTimeFormat(context).format(Date())
            delay(10_000)
        }
    }
    Row(
        Modifier.height(42.dp).clip(CircleShape).background(colors.control).padding(start = 11.dp, end = 17.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(ImageVector.vectorResource(R.drawable.ph_clock), contentDescription = null, tint = colors.onControl,
            modifier = Modifier.size(21.dp))
        Spacer(Modifier.width(8.dp))
        Text(time, color = colors.onControl, fontFamily = SnProFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            maxLines = 1)
    }
}

@Composable
private fun FlowSwitch(
    flow: ReaderFlow,
    pageArrow: String?,
    track: Color,
    colors: ReaderColors,
    ru: Boolean,
    onFlow: (ReaderFlow) -> Unit,
) {
    val view = LocalView.current
    val segment = 66.dp
    val offset by animateDpAsState(if (flow == ReaderFlow.SCROLL) 0.dp else segment, MotionTokens.springSnappy(), label = "flowThumb")
    Box(
        Modifier
            .height(42.dp)
            .clip(CircleShape)
            // Своя подложка: под рядом только затухание, и без неё сквозь переключатель читается страница манги.
            .background(track)
            .border(1.dp, colors.ink.copy(alpha = 0.75f), CircleShape)
            .padding(3.dp),
    ) {
        Box(Modifier.offset(x = offset).size(width = segment, height = 36.dp).clip(CircleShape).background(colors.control))
        Row {
            ReaderFlow.entries.forEach { entry ->
                val selected = entry == flow
                val label = when {
                    entry == ReaderFlow.SCROLL -> if (ru) "Лента" else "Scroll"
                    selected && pageArrow != null -> "$pageArrow " + if (ru) "Стр." else "Page"
                    else -> if (ru) "Стр." else "Page"
                }
                Box(
                    Modifier
                        .size(width = segment, height = 36.dp)
                        .clip(CircleShape)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                            performHaptic(view, Haptic.Light)
                            onFlow(entry)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, color = if (selected) colors.onControl else colors.ink, fontFamily = SnProFamily,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, fontSize = 14.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun RoundAction(action: ReaderBarAction, colors: ReaderColors) {
    val view = LocalView.current
    Box(
        Modifier
            .size(42.dp)
            .onGloballyPositioned { action.onPositioned?.invoke(it.boundsInRoot()) }
            .clip(CircleShape)
            .background(if (action.active) BrandOrange else colors.control)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                performHaptic(view, Haptic.Light)
                action.onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(action.icon, contentDescription = action.label, tint = if (action.active) Color.White else colors.onControl,
            modifier = Modifier.size(21.dp))
    }
}

@Composable
private fun PageLine(pages: ReaderPageInfo, colors: ReaderColors, ru: Boolean, onContents: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .clip(CircleShape)
                .then(if (onContents != null) Modifier.clickable(onClick = onContents) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val page = when {
                pages.count <= 0 -> if (ru) "Считаю страницы…" else "Counting pages…"
                ru -> "Стр. ${pages.index + 1} из ${pages.count}"
                else -> "Page ${pages.index + 1} of ${pages.count}"
            }
            Text(page, color = colors.muted, fontFamily = SnProFamily, fontSize = 13.sp)
            if (onContents != null) {
                Spacer(Modifier.width(6.dp))
                Icon(ImageVector.vectorResource(R.drawable.ph_list_dashes), contentDescription = if (ru) "Оглавление" else "Contents",
                    tint = colors.muted, modifier = Modifier.size(15.dp))
            }
        }
        Spacer(Modifier.weight(1f))
        Text("${(pages.fraction * 100).roundToInt()}%", color = colors.muted, fontFamily = SnProFamily, fontSize = 13.sp)
    }
}

/** Ползунок страниц: капсула с насечками, залитая до бегунка. */
@Composable
private fun ReaderSlider(pages: ReaderPageInfo, colors: ReaderColors, onSeek: (Int) -> Unit) {
    val view = LocalView.current
    val last = (pages.count - 1).coerceAtLeast(0)
    var dragged by remember { mutableFloatStateOf(-1f) }
    var sent by remember { mutableIntStateOf(-1) }
    val seek by rememberUpdatedState(onSeek)
    val maxIndex by rememberUpdatedState(last)
    val shown = if (dragged >= 0f) dragged else if (last > 0) pages.index.toFloat() / last else 0f
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val radius = size.height / 2f
                    fun to(x: Float) = ((x - radius) / (size.width - 2 * radius).coerceAtLeast(1f)).coerceIn(0f, 1f)
                    fun emit(fraction: Float) {
                        dragged = fraction
                        val index = (fraction * maxIndex).roundToInt()
                        if (index != sent) {
                            sent = index
                            performHaptic(view, Haptic.Tick)
                            seek(index)
                        }
                    }
                    sent = -1
                    emit(to(down.position.x))
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                        emit(to(change.position.x))
                    }
                    dragged = -1f
                }
            },
    ) {
        val radius = size.height / 2f
        val thumbX = radius + shown * (size.width - 2 * radius)
        val capsule = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(radius))) }
        clipPath(capsule) {
            drawRect(colors.ink.copy(alpha = 0.07f))
            drawRect(colors.control, size = Size(thumbX, size.height))
            for (i in 1..11) {
                val x = size.width * i / 12f
                drawLine(
                    color = if (x < thumbX) colors.onControl.copy(alpha = 0.45f) else colors.ink.copy(alpha = 0.22f),
                    start = Offset(x, size.height * 0.27f),
                    end = Offset(x, size.height * 0.73f),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }
        }
        drawCircle(Color.Black.copy(alpha = 0.16f), radius = radius + 2.dp.toPx(), center = Offset(thumbX, radius + 1.dp.toPx()))
        drawCircle(colors.panel, radius = radius + 1.dp.toPx(), center = Offset(thumbX, radius))
        drawCircle(colors.control, radius = radius - 1.5.dp.toPx(), center = Offset(thumbX, radius))
    }
}

@Composable
private fun NavPill(label: String, colors: ReaderColors, enabled: Boolean, back: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val view = LocalView.current
    val tint = colors.ink.copy(alpha = if (enabled) 1f else 0.3f)
    Row(
        modifier
            .height(42.dp)
            .clip(CircleShape)
            .border(1.dp, colors.ink.copy(alpha = if (enabled) 0.75f else 0.2f), CircleShape)
            .clickable(enabled = enabled) {
                performHaptic(view, Haptic.Light)
                onClick()
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (back) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(label, color = tint, fontFamily = SnProFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        if (!back) {
            Spacer(Modifier.width(6.dp))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        }
    }
}
