package com.example.myapplication.reader.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.ui.shared.FrostedMaterial
import com.example.myapplication.ui.shared.components.IosSwitch
import com.example.myapplication.ui.shared.frostedGlass
import com.example.myapplication.ui.shared.theme.BrandOrange
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.utils.Haptic
import com.example.myapplication.utils.performHaptic
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.shadow.Shadow
import com.phnem.vetro.R

private val CardWidth = 248.dp
private val CardCorner = 22.dp
private val TailWidth = 20.dp
private val TailHeight = 10.dp

/** Карточка с хвостиком одним контуром: стекло, кант и тень общие, без отдельной плоской стрелки. */
private data class TailedCardShape(val tailFromRight: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val corner = with(density) { CardCorner.toPx() }
        val half = with(density) { TailWidth.toPx() } / 2f
        val body = size.height - with(density) { TailHeight.toPx() }
        val tip = (size.width - tailFromRight).coerceIn(corner + half, size.width - corner - half)
        val card = Path().apply { addRoundRect(RoundRect(0f, 0f, size.width, body, CornerRadius(corner))) }
        val tail = Path().apply {
            // Основание заходит на пиксель внутрь карточки, чтобы объединение не оставило шва.
            moveTo(tip - half, body - 1f)
            lineTo(tip + half, body - 1f)
            lineTo(tip, size.height)
            close()
        }
        return Outline.Generic(Path.combine(PathOperation.Union, card, tail))
    }
}

/**
 * Всплывающая карточка над кнопкой ряда: то же матовое стекло, что у меню выбора качества, но всегда тёмное —
 * так на макете и на светлом листе белые подписи остаются читаемыми.
 */
@Composable
fun ReaderPopover(
    visible: Boolean,
    anchor: Rect,
    backdrop: Backdrop,
    darkPage: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val progress = remember { Animatable(0f) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (visible) {
            shown = true
            progress.animateTo(1f, MotionTokens.menuPop())
        } else {
            progress.animateTo(0f, MotionTokens.sheetDismissForced())
            shown = false
        }
    }
    if (!shown) return

    // Плотность как у дока и меню качества; на светлом листе чуть гуще, чтобы белый текст читался.
    val material = remember(darkPage) {
        FrostedMaterial(
            blur = 20.dp,
            saturation = 1.20f,
            contrast = 1.06f,
            tint = if (darkPage) Color(0xFF2C2C2E).copy(alpha = 0.50f) else Color(0xFF1C1C1C).copy(alpha = 0.68f),
            noiseAlpha = 0.020f,
            rim = Color.White.copy(alpha = 0.18f),
            highlight = Highlight(width = 0.75.dp, alpha = 0.55f),
            shadow = Shadow(radius = 30.dp, color = Color.Black.copy(alpha = 0.26f)),
            fallbackFill = Color(0xFF262626),
        )
    }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
    ) {
        val density = LocalDensity.current
        val rootWidth = constraints.maxWidth.toFloat()
        val rootHeight = constraints.maxHeight.toFloat()
        val margin = 12.dp
        val bottom = with(density) { (rootHeight - anchor.top).toDp() } + 6.dp
        // Карточка прижата к правому краю, хвостик смотрит в середину своей кнопки.
        val tailFromRight = rootWidth - anchor.center.x - with(density) { margin.toPx() }
        val shape = remember(tailFromRight) { TailedCardShape(tailFromRight) }
        val origin = TransformOrigin(if (rootWidth > 0f) (anchor.center.x / rootWidth).coerceIn(0f, 1f) else 1f, 1f)
        Column(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = margin, bottom = bottom.coerceAtLeast(0.dp))
                .graphicsLayer {
                    val p = progress.value
                    alpha = p.coerceIn(0f, 1f)
                    scaleX = 0.82f + 0.18f * p
                    scaleY = 0.82f + 0.18f * p
                    transformOrigin = origin
                }
                .width(CardWidth)
                .frostedGlass(backdrop = backdrop, shape = shape, material = material)
                // Тапы внутри карточки не закрывают её.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 16.dp + TailHeight),
            content = content,
        )
    }
}

@Composable
private fun Label(icon: ImageVector, text: String, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, color = Color.White, fontFamily = SnProFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            modifier = Modifier.weight(1f))
        trailing()
    }
}

/** Шестерёнка: яркость, тема листа, переносы, строка состояния. */
@Composable
fun ColumnScope.ReaderDisplayOptions(
    settings: ReaderSettings,
    theme: ReaderTheme,
    ru: Boolean,
    onChange: ((ReaderSettings) -> ReaderSettings) -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val system = remember {
        runCatching { Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f }
            .getOrDefault(0.5f).coerceIn(0.02f, 1f)
    }
    var brightness by remember { mutableFloatStateOf(settings.brightness ?: system) }

    Label(ReaderIcons.Sun, if (ru) "Яркость" else "Brightness")
    ThinSlider(brightness, 0.02f..1f, if (ru) "Яркость" else "Brightness") { value ->
        brightness = value
        onChange { it.copy(brightness = value) }
    }
    Spacer(Modifier.height(4.dp))
    Label(ReaderIcons.Palette, if (ru) "Тема" else "Theme") {
        Row {
            ReaderTheme.entries.forEach { entry ->
                ThemeSwatch(entry, selected = entry == theme, ru = ru) {
                    performHaptic(view, Haptic.Light)
                    onChange { it.copy(theme = entry) }
                }
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Label(ReaderIcons.Justify, if (ru) "Переносы слов" else "Hyphenation") {
        IosSwitch(checked = settings.typography.hyphens, onCheckedChange = { on ->
            onChange { it.copy(typography = it.typography.copy(hyphens = on)) }
        })
    }
    Spacer(Modifier.height(14.dp))
    Label(ImageVector.vectorResource(R.drawable.ph_device_mobile), if (ru) "Статус-бар" else "Status bar") {
        IosSwitch(checked = settings.statusBar, onCheckedChange = { on -> onChange { it.copy(statusBar = on) } })
    }
}

/** Кружок темы: видимый диаметр 24dp, зона нажатия шире. */
@Composable
private fun ThemeSwatch(theme: ReaderTheme, selected: Boolean, ru: Boolean, onClick: () -> Unit) {
    val name = when (theme) {
        ReaderTheme.LIGHT -> if (ru) "Светлая" else "Light"
        ReaderTheme.SEPIA -> if (ru) "Кремовая" else "Sepia"
        ReaderTheme.DARK -> if (ru) "Тёмная" else "Dark"
    }
    Box(
        Modifier
            .size(32.dp)
            .clip(CircleShape)
            .semantics {
                contentDescription = name
                this.selected = selected
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (theme == ReaderTheme.DARK) Color(0xFF0E0E0E) else readerColors(theme).page)
                .border(
                    if (selected) 2.dp else 1.dp,
                    if (selected) BrandOrange else Color.White.copy(alpha = 0.3f),
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    ImageVector.vectorResource(R.drawable.ph_check),
                    contentDescription = null,
                    tint = if (theme == ReaderTheme.DARK) Color.White else Color.Black,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

/** Тонкий ползунок с круглым бегунком, как на макете. */
@Composable
private fun ThinSlider(value: Float, range: ClosedFloatingPointRange<Float>, label: String, onValue: (Float) -> Unit) {
    val change by rememberUpdatedState(onValue)
    val fraction = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(32.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value, range)
                setProgress { target ->
                    change(target.coerceIn(range.start, range.endInclusive))
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val radius = 9.dp.toPx()
                    fun emit(x: Float) {
                        val part = ((x - radius) / (size.width - 2 * radius).coerceAtLeast(1f)).coerceIn(0f, 1f)
                        change(range.start + part * (range.endInclusive - range.start))
                    }
                    emit(down.position.x)
                    while (true) {
                        val event = awaitPointerEvent()
                        val pointer = event.changes.firstOrNull { it.id == down.id } ?: break
                        pointer.consume()
                        if (!pointer.pressed) break
                        emit(pointer.position.x)
                    }
                }
            },
    ) {
        val radius = 9.dp.toPx()
        val y = size.height / 2f
        val x = radius + fraction * (size.width - 2 * radius)
        val stroke = 3.dp.toPx()
        drawLine(Color.White.copy(alpha = 0.22f), Offset(radius, y), Offset(size.width - radius, y), stroke, StrokeCap.Round)
        drawLine(Color.White.copy(alpha = 0.85f), Offset(radius, y), Offset(x, y), stroke, StrokeCap.Round)
        drawCircle(Color(0xFFDADADA), radius, Offset(x, y))
    }
}

/** «Tt»: кегль, интервал, гарнитура, выравнивание. */
@Composable
fun ColumnScope.ReaderTextOptions(
    typography: Typography,
    ru: Boolean,
    onChange: (Typography) -> Unit,
) {
    Stepper(
        label = if (ru) "Размер" else "Size",
        value = typography.fontSize.toString(),
        onLess = { onChange(typography.copy(fontSize = (typography.fontSize - 1).coerceAtLeast(BookReaderViewModel.MIN_FONT))) },
        onMore = { onChange(typography.copy(fontSize = (typography.fontSize + 1).coerceAtMost(BookReaderViewModel.MAX_FONT))) },
    )
    Spacer(Modifier.height(10.dp))
    Stepper(
        label = if (ru) "Интервал" else "Spacing",
        value = "%.1f".format(typography.lineHeight),
        onLess = { onChange(typography.copy(lineHeight = (typography.lineHeight - 0.1f).coerceAtLeast(BookReaderViewModel.MIN_LINE))) },
        onMore = { onChange(typography.copy(lineHeight = (typography.lineHeight + 0.1f).coerceAtMost(BookReaderViewModel.MAX_LINE))) },
    )
    Spacer(Modifier.height(14.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(false to "Sans", true to "Serif").forEach { (serif, name) ->
            val selected = typography.serif == serif
            Box(
                Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(CircleShape)
                    .background(if (selected) Color.White else Color.White.copy(alpha = 0.12f))
                    .clickable { onChange(typography.copy(serif = serif)) },
                contentAlignment = Alignment.Center,
            ) {
                Text(name, color = if (selected) Color.Black else Color.White, fontFamily = SnProFamily,
                    fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
    }
    Spacer(Modifier.height(14.dp))
    Label(ReaderIcons.Justify, if (ru) "По ширине" else "Justify") {
        IosSwitch(checked = typography.justify, onCheckedChange = { onChange(typography.copy(justify = it)) })
    }
}

@Composable
private fun Stepper(label: String, value: String, onLess: () -> Unit, onMore: () -> Unit) {
    val view = LocalView.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontFamily = SnProFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            modifier = Modifier.weight(1f))
        listOf("−" to onLess, "+" to onMore).forEachIndexed { index, (sign, action) ->
            if (index == 1) {
                Text(value, color = Color.White, fontFamily = SnProFamily, fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 10.dp))
            }
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.14f))
                    .clickable {
                        performHaptic(view, Haptic.Light)
                        action()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(sign, color = Color.White, fontSize = 19.sp)
            }
        }
    }
}
