package com.example.myapplication.ui.home.stats

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import com.example.myapplication.domain.stats.ActivityHeatmap
import com.example.myapplication.domain.stats.HeatmapCell
import com.example.myapplication.domain.stats.MonthBucket
import com.example.myapplication.ui.shared.components.RollingNumberText
import com.example.myapplication.ui.shared.theme.MotionTokens
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

// ==========================================
// Графики статистики в одном стиле: всё белое на коралловом, выбранное — чёрное с пузырьком.
// Везде выбор хранит вызывающий, чтобы он переживал переворот карточки.
// ==========================================

internal data class StatsColumnItem(
    val label: String,
    /** Высота заполнения, 0..1. */
    val fraction: Float,
    val tip: String,
    /** Отметка для сравнения на той же шкале (черта поперёк столбца). */
    val marker: Float? = null,
)

private val ColumnHeight = 170.dp
private val ColumnGap = 10.dp
private val ColumnMaxWidth = 52.dp
private val ColumnShape = RoundedCornerShape(16.dp)
private const val ColumnMinFraction = 0.08f

@Composable
internal fun StatsColumns(items: List<StatsColumnItem>, selected: Int?, onToggle: (Int) -> Unit) {
    val reveal = LocalStatsReveal.current
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val count = items.size.coerceAtLeast(1)
        val width = min((maxWidth - ColumnGap * (count - 1)) / count, ColumnMaxWidth)
        val startX = (maxWidth - (width * count + ColumnGap * (count - 1))) / 2
        Row(
            modifier = Modifier.align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.spacedBy(ColumnGap),
        ) {
            items.forEachIndexed { i, item ->
                val isSelected = i == selected
                val fill by animateColorAsState(
                    targetValue = if (isSelected) StatsColors.Ink else StatsColors.Fill,
                    animationSpec = MotionTokens.easeEnter(),
                    label = "statsColumn",
                )
                Column(
                    modifier = Modifier.width(width).statsTap { onToggle(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(ColumnHeight)
                            .clip(ColumnShape)
                            .background(StatsColors.Track),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(item.fraction.coerceIn(ColumnMinFraction, 1f))
                                .graphicsLayer {
                                    // Столбцы вырастают лесенкой слева направо.
                                    scaleY = (reveal() * 1.5f - i * 0.1f).coerceIn(0f, 1f)
                                    transformOrigin = TransformOrigin(0.5f, 1f)
                                }
                                .clip(ColumnShape)
                                .background(fill),
                        )
                        item.marker?.let { marker ->
                            Box(
                                Modifier
                                    .offset(y = -ColumnHeight * marker.coerceIn(0f, 0.98f))
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    // На чёрном выбранном столбце черта светлая, иначе её не видно.
                                    .background(
                                        if (isSelected && marker <= item.fraction) {
                                            Color.White.copy(alpha = 0.7f)
                                        } else {
                                            StatsColors.Ink.copy(alpha = 0.55f)
                                        },
                                    ),
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    StatsAxisLabel(item.label, isSelected)
                }
            }
        }
        val tip = selected?.let { i ->
            items.getOrNull(i)?.let { item ->
                with(density) {
                    val top = ColumnHeight * (1f - item.fraction.coerceIn(ColumnMinFraction, 1f))
                    StatsTip(
                        text = item.tip,
                        anchor = Offset(
                            (startX + (width + ColumnGap) * i + width / 2).toPx(),
                            (top - 2.dp).toPx(),
                        ),
                    )
                }
            }
        }
        StatsTooltipLayer(tip)
    }
}

// --- Плитки с числом ------------------------------------------------------------------------

internal data class StatsRow(
    val label: String,
    val value: String,
    /** Пояснение в пузырьке после нажатия. */
    val hint: String,
    /** Значок в плитке слева; без него стоит номер строки. */
    val icon: ImageVector? = null,
)

private val RowHeight = 68.dp
private val RowGap = 10.dp
private val RowShape = RoundedCornerShape(22.dp)

@Composable
internal fun StatsRows(rows: List<StatsRow>, selected: Int, hinted: Boolean, onTap: (Int) -> Unit) {
    val reveal = LocalStatsReveal.current
    val density = LocalDensity.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(RowGap)) {
            rows.forEachIndexed { i, row ->
                val active = i == selected
                val background by animateColorAsState(
                    targetValue = if (active) StatsColors.Ink else StatsColors.Tile,
                    animationSpec = MotionTokens.easeEnter(),
                    label = "statsRow",
                )
                val content = if (active) StatsColors.OnCard else StatsColors.InkOnLight
                Row(
                    modifier = Modifier
                        // Плитки всплывают лесенкой: каждая чуть позже предыдущей.
                        .statsRevealFade { (reveal() * 1.6f - i * 0.2f).coerceIn(0f, 1f) }
                        .fillMaxWidth()
                        .height(RowHeight)
                        .clip(RowShape)
                        .background(background)
                        .statsTap { onTap(i) }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (active) StatsColors.Card.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.45f),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        val tint = if (active) StatsColors.Card else StatsColors.InkOnLight
                        if (row.icon != null) {
                            Icon(row.icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                        } else {
                            Text("${i + 1}", style = statsText(15.sp, FontWeight.Bold, tint))
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = if (row.icon != null) row.label.uppercase() else row.label,
                        style = statsText(13.sp, FontWeight.SemiBold, content),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    RollingNumberText(
                        text = row.value,
                        style = statsText(28.sp, FontWeight.Bold, content),
                        color = content,
                        maxLines = 1,
                    )
                }
            }
        }
        val tip = rows.getOrNull(selected)?.takeIf { hinted }?.let {
            with(density) {
                StatsTip(it.hint, Offset(maxWidth.toPx() / 2f, ((RowHeight + RowGap) * selected + 8.dp).toPx()))
            }
        }
        StatsTooltipLayer(tip)
    }
}

// --- Кольцо ---------------------------------------------------------------------------------

internal data class StatsRingItem(val label: String, val share: Float, val tip: String)

private val RingHeight = 250.dp
private val RingThickness = 46.dp
private val RingCorner = 10.dp
private val RingGap = 6.dp
private val RingPop = 6.dp

private class RingGeometry(val center: Offset, val outer: Float, val inner: Float)

@Composable
internal fun StatsRing(
    items: List<StatsRingItem>,
    selected: Int?,
    onToggle: (Int) -> Unit,
    centerValue: String,
    centerCaption: String,
) {
    val reveal = LocalStatsReveal.current
    val density = LocalDensity.current
    val toggle by rememberUpdatedState(onToggle)
    // Начальный угол и размах каждой доли в градусах, от двенадцати часов по часовой.
    val sweeps = items.map { it.share * 360f }
    val starts = sweeps.runningFold(0f, Float::plus)
    val pops = items.indices.map { i ->
        animateFloatAsState(
            targetValue = if (i == selected) 1f else 0f,
            animationSpec = MotionTokens.springSnappy(),
            label = "statsRingPop",
        )
    }
    BoxWithConstraints(Modifier.fillMaxWidth().height(RingHeight)) {
        val geometry = with(density) {
            val outer = (min(maxWidth, maxHeight) / 2 - 30.dp).toPx()
            RingGeometry(
                center = Offset(maxWidth.toPx() / 2f, maxHeight.toPx() / 2f),
                outer = outer,
                inner = outer - RingThickness.toPx(),
            )
        }

        fun pointAt(degrees: Float, radius: Float): Offset {
            val radians = Math.toRadians((degrees - 90f).toDouble())
            return Offset(
                geometry.center.x + radius * cos(radians).toFloat(),
                geometry.center.y + radius * sin(radians).toFloat(),
            )
        }

        // Палец толще края кольца: у границ даётся запас.
        val slack = with(density) { 10.dp.toPx() }

        Canvas(
            Modifier.fillMaxSize().statsTapTargets(
                key = items to geometry.outer,
                hit = { position, _ ->
                    val dx = position.x - geometry.center.x
                    val dy = position.y - geometry.center.y
                    val distance = hypot(dx, dy)
                    if (distance < geometry.inner - slack || distance > geometry.outer + slack) {
                        null
                    } else {
                        val angle = (Math.toDegrees(atan2(dy, dx).toDouble()).toFloat() + 450f) % 360f
                        items.indices.firstOrNull { angle >= starts[it] && angle < starts[it + 1] }
                    }
                },
                onTap = { toggle(it) },
            ),
        ) {
            val corner = RingCorner.toPx()
            val half = RingGap.toPx() / 2f + corner
            val p = reveal().coerceIn(0f, 1f)
            items.indices.forEach { i ->
                val pop = pops[i].value
                val outer = geometry.outer + RingPop.toPx() * pop - corner
                val inner = geometry.inner + corner
                val from = starts[i] * p - 90f
                val sweep = sweeps[i] * p
                if (sweep <= 0.5f) return@forEach
                // Сегмент сжат на радиус скругления, а обводка тем же цветом возвращает размер
                // и даёт круглые углы. Стороны зазора остаются параллельными.
                fun inset(radius: Float) =
                    Math.toDegrees(asin((half / radius).coerceAtMost(1f)).toDouble()).toFloat()
                        .coerceAtMost(sweep / 2f - 0.2f)
                val outerInset = inset(outer)
                val innerInset = inset(inner)
                val path = Path().apply {
                    arcTo(Rect(geometry.center, outer), from + outerInset, sweep - outerInset * 2, true)
                    arcTo(Rect(geometry.center, inner), from + sweep - innerInset, -(sweep - innerInset * 2), false)
                    close()
                }
                // Цвета непрозрачные: заливка и обводка накладываются друг на друга.
                val shade = lerp(StatsColors.Card, Color.White, (0.92f - i * 0.12f).coerceAtLeast(0.4f))
                val color = lerp(shade, StatsColors.Ink, pop.coerceIn(0f, 1f))
                drawPath(path, color)
                drawPath(path, color, style = Stroke(width = corner * 2, join = StrokeJoin.Round, cap = StrokeCap.Round))
            }
        }

        Column(
            modifier = Modifier.align(Alignment.Center).graphicsLayer { alpha = reveal().coerceIn(0f, 1f) },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(centerValue, style = statsText(26.sp, FontWeight.Bold))
            Text(centerCaption, style = statsText(11.sp, color = StatsColors.OnCardMuted))
        }

        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                items.forEachIndexed { i, item ->
                    StatsAxisLabel(item.label, i == selected, Modifier.statsTap { onToggle(i) })
                }
            },
        ) { measurables, constraints ->
            val labels = measurables.map { it.measure(Constraints()) }
            val radius = geometry.outer + 22.dp.toPx()
            layout(constraints.maxWidth, constraints.maxHeight) {
                labels.forEachIndexed { i, label ->
                    val point = pointAt(starts[i] + sweeps[i] / 2f, radius)
                    label.place(
                        (point.x - label.width / 2f).roundToInt(),
                        (point.y - label.height / 2f).roundToInt(),
                    )
                }
            }
        }

        StatsTooltipLayer(
            selected?.let { i ->
                items.getOrNull(i)?.let { item ->
                    // Пузырёк не должен закрывать подпись своей доли и число в центре: у нижних долей
                    // хвостик смотрит в наружный край кольца, у остальных — в верх подписи.
                    val middle = starts[i] + sweeps[i] / 2f
                    val anchor = with(density) {
                        if (middle in 120f..240f) {
                            pointAt(middle, geometry.outer - 4.dp.toPx())
                        } else {
                            pointAt(middle, geometry.outer + 22.dp.toPx()) - Offset(0f, 11.dp.toPx())
                        }
                    }
                    StatsTip(item.tip, anchor)
                }
            },
        )
    }
}

// --- Месяцы ---------------------------------------------------------------------------------

private val LineHeight = 140.dp
private val LineTop = 16.dp

@Composable
internal fun StatsMonthLine(
    buckets: List<MonthBucket>,
    locale: Locale,
    selected: Int?,
    onToggle: (Int) -> Unit,
    tip: (MonthBucket) -> String,
) {
    val reveal = LocalStatsReveal.current
    val density = LocalDensity.current
    val toggle by rememberUpdatedState(onToggle)
    val count = buckets.size
    if (count == 0) return
    val maxUnits = buckets.maxOf { it.units }.coerceAtLeast(1)

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val column = with(density) { maxWidth.toPx() } / count
        val top = with(density) { LineTop.toPx() }
        val height = with(density) { LineHeight.toPx() }
        fun point(i: Int) = Offset(
            column * (i + 0.5f),
            top + (height - top) * (1f - buckets[i].units.toFloat() / maxUnits),
        )

        Column(
            Modifier.statsTapTargets(
                key = buckets,
                hit = { position, size -> (position.x / size.width * count).toInt().coerceIn(0, count - 1) },
                onTap = { toggle(it) },
            ),
        ) {
            Canvas(Modifier.fillMaxWidth().height(LineHeight)) {
                repeat(5) { k ->
                    val y = size.height - (size.height - top) * k / 4f
                    drawLine(Color.White.copy(alpha = 0.14f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                }
                val p = reveal().coerceIn(0f, 1f)
                fun risen(i: Int) = point(i).let { Offset(it.x, size.height - (size.height - it.y) * p) }
                val line = Path().apply {
                    moveTo(risen(0).x, risen(0).y)
                    for (i in 1 until count) {
                        val prev = risen(i - 1)
                        val next = risen(i)
                        val middle = (prev.x + next.x) / 2f
                        // Горизонтальные касательные в узлах: кривая не вылетает за значения.
                        cubicTo(middle, prev.y, middle, next.y, next.x, next.y)
                    }
                }
                val area = Path().apply {
                    addPath(line)
                    lineTo(risen(count - 1).x, size.height)
                    lineTo(risen(0).x, size.height)
                    close()
                }
                drawPath(
                    area,
                    Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.3f), Color.White.copy(alpha = 0f)),
                        startY = top,
                        endY = size.height,
                    ),
                )
                drawPath(
                    line,
                    Color.White.copy(alpha = 0.82f),
                    style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                if (selected != null && selected in buckets.indices) {
                    drawCircle(Color.White.copy(alpha = 0.3f), 11.dp.toPx(), risen(selected))
                    drawCircle(StatsColors.Ink, 7.dp.toPx(), risen(selected))
                }
            }
            Spacer(Modifier.height(8.dp))
            Layout(
                modifier = Modifier.fillMaxWidth(),
                content = {
                    buckets.forEachIndexed { i, bucket ->
                        StatsAxisLabel(
                            bucket.month.month.getDisplayName(TextStyle.SHORT_STANDALONE, locale).take(3),
                            i == selected,
                        )
                    }
                },
            ) { measurables, constraints ->
                val labels = measurables.map { it.measure(Constraints()) }
                // Подписей не больше шести, считая от последнего месяца; рядом с выбранной
                // соседние убираются, чтобы не наезжать.
                val step = ceil(count / 6f).toInt().coerceAtLeast(1)
                layout(constraints.maxWidth, labels.maxOf { it.height }) {
                    labels.forEachIndexed { i, label ->
                        val regular = (count - 1 - i) % step == 0
                        val crowded = selected != null && i != selected && abs(i - selected) < step
                        if (i == selected || (regular && !crowded)) {
                            label.place(
                                (column * (i + 0.5f) - label.width / 2f).roundToInt()
                                    .coerceIn(0, (constraints.maxWidth - label.width).coerceAtLeast(0)),
                                0,
                            )
                        }
                    }
                }
            }
        }
        StatsTooltipLayer(
            selected?.takeIf { it in buckets.indices }?.let {
                StatsTip(tip(buckets[it]), point(it) - Offset(0f, with(density) { 12.dp.toPx() }))
            },
        )
    }
}

// --- Тепловая карта -------------------------------------------------------------------------

internal fun heatColor(level: Int): Color = Color.White.copy(
    alpha = when (level) {
        0 -> 0.16f
        1 -> 0.36f
        2 -> 0.52f
        3 -> 0.7f
        else -> 0.92f
    },
)

@Composable
internal fun StatsHeatmap(
    heatmap: ActivityHeatmap,
    selected: HeatmapCell?,
    onToggle: (HeatmapCell) -> Unit,
    tip: (HeatmapCell) -> String,
) {
    val weeks = heatmap.weeks
    val reveal = LocalStatsReveal.current
    val density = LocalDensity.current
    val toggle by rememberUpdatedState(onToggle)

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val step = with(density) { maxWidth.toPx() } / weeks.size
        Canvas(
            Modifier
                .fillMaxWidth()
                .aspectRatio(weeks.size / 7f)
                .statsTapTargets(
                    key = heatmap,
                    hit = { position, size ->
                        val cell = size.width.toFloat() / weeks.size
                        weeks.getOrNull((position.x / cell).toInt())
                            ?.getOrNull((position.y / cell).toInt())
                            ?.takeUnless { it.future }
                    },
                    onTap = { toggle(it) },
                ),
        ) {
            val cell = step * 0.82f
            val inset = (step - cell) / 2f
            val radius = CornerRadius(cell * 0.28f)
            val p = reveal().coerceIn(0f, 1f)
            weeks.forEachIndexed { x, week ->
                // Клетки вырастают из точки волной слева направо.
                val k = (p * (weeks.size + 8) - x).coerceIn(0f, 1f)
                if (k <= 0f) return@forEachIndexed
                week.forEachIndexed { y, day ->
                    if (day.future) return@forEachIndexed
                    val side = cell * k
                    val shrink = (cell - side) / 2f
                    drawRoundRect(
                        color = if (day.date == selected?.date) StatsColors.Ink else heatColor(day.level),
                        topLeft = Offset(x * step + inset + shrink, y * step + inset + shrink),
                        size = Size(side, side),
                        cornerRadius = radius,
                    )
                }
            }
        }
        StatsTooltipLayer(
            selected?.let { day ->
                weeks.indices.firstNotNullOfOrNull { x ->
                    val y = weeks[x].indexOfFirst { it.date == day.date }
                    if (y < 0) null else StatsTip(tip(day), Offset((x + 0.5f) * step, y * step))
                }
            },
        )
    }
}
