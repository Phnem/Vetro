package com.example.myapplication.reader.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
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

private val CardShape = RoundedCornerShape(22.dp)
private val CardWidth = 248.dp

/**
 * Всплывающая карточка над кнопкой ряда: то же матовое стекло, что у меню выбора качества, но всегда тёмное —
 * так на макете и на светлом листе белые подписи остаются читаемыми.
 */
@Composable
fun ReaderPopover(
    visible: Boolean,
    anchor: Rect,
    backdrop: Backdrop,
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

    val material = FrostedMaterial(
        blur = 24.dp,
        saturation = 1.18f,
        contrast = 1.05f,
        tint = Color(0xFF1E1E1E).copy(alpha = 0.70f),
        noiseAlpha = 0.020f,
        rim = Color.White.copy(alpha = 0.16f),
        highlight = Highlight(width = 0.75.dp, alpha = 0.55f),
        shadow = Shadow(radius = 28.dp, color = Color.Black.copy(alpha = 0.26f)),
        fallbackFill = Color(0xFF262626),
    )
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
        val tailEnd = with(density) { (rootWidth - anchor.center.x).toDp() } - margin - 10.dp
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
                },
            horizontalAlignment = Alignment.End,
        ) {
            Column(
                Modifier
                    .width(CardWidth)
                    .clip(CardShape)
                    .frostedGlass(backdrop = backdrop, shape = CardShape, material = material)
                    .border(0.5.dp, Color.White.copy(alpha = 0.18f), CardShape)
                    // Тапы внутри карточки не закрывают её.
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                content = content,
            )
            Canvas(Modifier.padding(end = tailEnd.coerceAtLeast(12.dp)).size(width = 20.dp, height = 10.dp)) {
                val tail = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width, 0f)
                    lineTo(size.width / 2f, size.height)
                    close()
                }
                drawPath(tail, Color(0xFF2A2A2A).copy(alpha = 0.86f))
            }
        }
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
    Slider(
        value = brightness,
        onValueChange = { value ->
            brightness = value
            onChange { it.copy(brightness = value) }
        },
        valueRange = 0.02f..1f,
        colors = SliderDefaults.colors(
            thumbColor = Color.White,
            activeTrackColor = Color.White,
            inactiveTrackColor = Color.White.copy(alpha = 0.22f),
        ),
    )
    Spacer(Modifier.height(6.dp))
    Label(ReaderIcons.Palette, if (ru) "Тема" else "Theme")
    Spacer(Modifier.height(10.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        ReaderTheme.entries.forEach { entry ->
            val swatch = when (entry) {
                ReaderTheme.LIGHT -> Color.White
                ReaderTheme.SEPIA -> readerColors(entry).page
                ReaderTheme.DARK -> Color(0xFF0E0E0E)
            }
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(swatch)
                    .border(
                        if (entry == theme) 2.dp else 1.dp,
                        if (entry == theme) BrandOrange else Color.White.copy(alpha = 0.3f),
                        CircleShape,
                    )
                    .clickable {
                        performHaptic(view, Haptic.Light)
                        onChange { it.copy(theme = entry) }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (entry == theme) {
                    Icon(
                        ImageVector.vectorResource(R.drawable.ph_check),
                        contentDescription = null,
                        tint = if (entry == ReaderTheme.DARK) Color.White else Color.Black,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(16.dp))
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
