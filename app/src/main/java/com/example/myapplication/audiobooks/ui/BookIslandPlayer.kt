package com.example.myapplication.audiobooks.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.example.myapplication.audiobooks.playback.AudioLevelMeter
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.phnem.vetro.R
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.isActive

// ==========================================
// Мини-плеер аудиокниг в виде «динамического острова» (экспериментальный переключатель в «Разработчике»).
// Два вида одного объекта, как на iPhone: пилюля с обложкой и «волной» и раскрытая карточка с названием,
// волнистой шкалой и кнопками. В отличие от iPhone карточка растёт не из камеры, а под ней — там же, где
// стоят остальные уведомления острова (под строкой состояния). Окно полного плеера растёт из текущего
// прямоугольника острова, поэтому геометрия ([islandRect]) общая с AudiobookPlayerHost.
// ==========================================

/** Пилюля на устройстве без выреза камеры: ширина и высота; стоит под строкой состояния. */
internal val IslandPillWidth = 172.dp
internal val IslandPillHeight = 40.dp

/** Пилюля вокруг камеры: сторона слева и справа от выреза (обложка / «волна») и запас сверху и снизу. */
private val IslandPillSide = 44.dp
private val IslandPillRim = 6.dp
private val IslandPillMinHeight = 32.dp

/** Невидимая зона нажатия под таблеткой (строка состояния касаний не пропускает): запас по бокам и высота. */
internal val IslandHitSlack = 12.dp
internal val IslandHitHeight = 32.dp

/** Раскрытая карточка: высота и боковой отступ от краёв экрана. */
internal val IslandCardHeight = 216.dp
internal val IslandCardMargin = 12.dp

/** Зазор между строкой состояния и островом — как у остальных уведомлений острова. */
internal val IslandTopGap = 6.dp

private val IslandCardRadius = 34.dp

/**
 * Где стоит остров. Свёрнутый — пилюля вокруг выреза камеры (обложка слева от неё, «волна» справа), раскрытая
 * карточка — под камерой, под строкой состояния, по центру экрана. Без выреза пилюля стоит там же, где карточка.
 */
internal class IslandGeometry(
    val pillCenterX: Float,
    val pillWidth: Float,
    val pillHeight: Float,
    val pillTop: Float,
    val cardTop: Float,
)

/** [hole] — вырез камеры из `cameraHole` (px) или null; [cardTop] — верх карточки под строкой состояния. */
internal fun islandGeometry(hole: Rect?, screenWidth: Float, cardTop: Float, d: Density): IslandGeometry {
    if (hole == null) {
        return IslandGeometry(
            pillCenterX = screenWidth / 2f,
            pillWidth = with(d) { IslandPillWidth.toPx() },
            pillHeight = with(d) { IslandPillHeight.toPx() },
            pillTop = cardTop,
            cardTop = cardTop,
        )
    }
    val h = maxOf(hole.height + with(d) { (IslandPillRim * 2).toPx() }, with(d) { IslandPillMinHeight.toPx() })
    return IslandGeometry(
        pillCenterX = hole.center.x,
        pillWidth = hole.width + with(d) { (IslandPillSide * 2).toPx() },
        pillHeight = h,
        pillTop = (hole.center.y - h / 2f).coerceAtLeast(0f),
        cardTop = cardTop,
    )
}

/** Прямоугольник острова при раскрытии [t] (0 — пилюля вокруг камеры, 1 — карточка под ней). */
internal fun islandRect(t: Float, g: IslandGeometry, screenWidth: Float, d: Density): Rect {
    val cardW = screenWidth - with(d) { (IslandCardMargin * 2).toPx() }
    val cardH = with(d) { IslandCardHeight.toPx() }
    val cx = lerp(g.pillCenterX, screenWidth / 2f, t)
    val w = lerp(g.pillWidth, cardW, t)
    val h = lerp(g.pillHeight, cardH, t)
    val top = lerp(g.pillTop, g.cardTop, t)
    return Rect(cx - w / 2f, top, cx + w / 2f, top + h)
}

/** Радиус углов острова: пилюля — полукруг, карточка — крупное скругление. */
internal fun islandRadius(t: Float, g: IslandGeometry, d: Density): Float =
    lerp(g.pillHeight / 2f, with(d) { IslandCardRadius.toPx() }, t.coerceIn(0f, 1f))

/**
 * Касания, начавшиеся где угодно в окне. `MainActivity` отдаёт сюда каждое первое касание, не перехватывая его:
 * раскрытая карточка острова сворачивается, когда палец лёг мимо неё (листают коллекцию, жмут другой экран).
 */
internal object IslandTouchWatcher {
    @Volatile
    var listener: ((x: Float, y: Float) -> Unit)? = null
}

private const val Bars = 7
private const val BarStepUs = 35_000L
private const val BarAttackSec = 0.012f
private const val BarReleaseSec = 0.09f

/** Скорость бега волны на шкале, радиан в секунду. */
private const val WaveSpeed = 4.2f

@Composable
internal fun BookIslandPlayer(
    book: PlayingBook,
    state: AudiobookPlayerState,
    strings: PlayerStrings,
    rect: () -> Rect,
    t: () -> Float,
    radius: () -> Float,
    /** Цвет тонкой окантовки на тёмном фоне; null на светлом, где чёрный остров виден и без неё. */
    keyline: Color?,
    cardWidth: Dp,
    onOpenChange: (Boolean) -> Unit,
    onFull: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val playing = book.isPlaying
    // «Волна» пилюли: те же семь столбиков по уровню звука, что у капсулы. Подъём быстрый, спад мягкий,
    // на паузе столбики оседают и цикл кадров останавливается.
    val levels = remember { FloatArray(Bars) }
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(playing) {
        var lastNs = 0L
        while (isActive) {
            val ns = withFrameNanos { it }
            val dt = if (lastNs == 0L) 0f else ((ns - lastNs) / 1e9f).coerceIn(0f, 0.05f)
            lastNs = ns
            val rise = 1f - exp(-dt / BarAttackSec)
            val fall = 1f - exp(-dt / BarReleaseSec)
            val now = if (playing) AudioLevelMeter.nowUs() else Long.MIN_VALUE
            var settled = true
            for (i in levels.indices) {
                val target = if (now == Long.MIN_VALUE || now < 0L) 0f
                else AudioLevelMeter.levelAt(now + (i - Bars / 2) * BarStepUs)
                levels[i] += (target - levels[i]) * (if (target > levels[i]) rise else fall)
                if (levels[i] > 0.02f) settled = false
            }
            frame++
            if (!playing && settled) break
        }
    }

    val pillOn by remember { derivedStateOf { t() < 0.5f } }
    val cardOn by remember { derivedStateOf { t() > 0.08f } }
    val label = listOf(book.title, book.author).filter { it.isNotBlank() }.joinToString(" — ")

    Box(
        modifier
            .offset { rect().topLeft.let { IntOffset(it.x.roundToInt(), it.y.roundToInt()) } }
            .layout { measurable, _ ->
                val r = rect()
                val w = r.width.roundToInt().coerceAtLeast(1)
                val h = r.height.roundToInt().coerceAtLeast(1)
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(w, h) { placeable.place(0, 0) }
            }
            .drawBehind {
                drawRect(Color.Black)
                if (keyline != null) {
                    // Половина обводки срезается клипом хоста: видимая кромка — 1 dp.
                    val r = radius()
                    drawRoundRect(
                        color = keyline,
                        cornerRadius = CornerRadius(r),
                        style = Stroke(2.dp.toPx()),
                    )
                }
            },
    ) {
        if (pillOn) {
            Row(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = (1f - t() * 2.4f).coerceIn(0f, 1f) }
                    .pointerInput(book.mediaId) {
                        detectTapGestures(onTap = { onOpenChange(true) }, onLongPress = { onClose() })
                    }
                    .semantics { contentDescription = label }
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Обложка слева от камеры, «волна» справа: камера остаётся посередине пилюли.
                BookArt(book.artworkUri, Modifier.size(26.dp).clip(CircleShape))
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier
                        .padding(end = 12.dp)
                        .size(width = 26.dp, height = 18.dp)
                        .drawBehind {
                            if (frame < 0) return@drawBehind // чтение кадра: перерисовка на каждый кадр цикла
                            val barW = 3.dp.toPx()
                            val gap = (size.width - barW) / (Bars - 1)
                            for (i in 0 until Bars) {
                                val h = size.height * (0.14f + 0.86f * levels[i])
                                drawRoundRect(
                                    color = Color.White,
                                    topLeft = Offset(i * gap, (size.height - h) / 2f),
                                    size = Size(barW, h),
                                    cornerRadius = CornerRadius(barW / 2f),
                                )
                            }
                        },
                )
            }
        }
        if (cardOn) {
            // Содержимое карточки живёт в полном размере и открывается по мере роста острова, а не сжимается вместе с ним.
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = ((t() - 0.35f) / 0.65f).coerceIn(0f, 1f) },
            ) {
                IslandCard(
                    book = book,
                    state = state,
                    strings = strings,
                    cardWidth = cardWidth,
                    onCollapse = { onOpenChange(false) },
                    onFull = onFull,
                    modifier = Modifier.wrapContentSize(Alignment.TopCenter, unbounded = true),
                )
            }
        }
    }
}

@Composable
private fun IslandCard(
    book: PlayingBook,
    state: AudiobookPlayerState,
    strings: PlayerStrings,
    cardWidth: Dp,
    onCollapse: () -> Unit,
    onFull: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pos = chapterPosition(book, state.timeline, state.trackPositionMs.longValue)
    var seeking by remember(book.mediaId, pos.index) { mutableFloatStateOf(-1f) }
    val duration = pos.durationMs?.takeIf { it > 0 }
    val fraction = if (seeking >= 0f) seeking else duration?.let { pos.positionMs.toFloat() / it } ?: 0f
    val shownMs = if (seeking >= 0f && duration != null) (duration * seeking).toLong() else pos.positionMs

    // Бегущая волна на пройденной части шкалы: идёт, пока книга играет, на паузе замирает.
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(book.isPlaying) {
        if (!book.isPlaying) return@LaunchedEffect
        var lastNs = 0L
        while (isActive) {
            val ns = withFrameNanos { it }
            if (lastNs != 0L) phase = (phase + (ns - lastNs) / 1e9f * WaveSpeed) % (2f * PI.toFloat())
            lastNs = ns
        }
    }

    var dragged = 0f
    Column(
        modifier
            .requiredSize(cardWidth, IslandCardHeight)
            .pointerInput(book.mediaId) {
                // Смахивание вверх прячет карточку обратно в пилюлю.
                detectVerticalDragGestures(
                    onDragStart = { dragged = 0f },
                    onDragEnd = { if (dragged < -36.dp.toPx()) onCollapse() },
                    onVerticalDrag = { _, dy -> dragged += dy },
                )
            }
            .padding(horizontal = 20.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BookArt(
                book.artworkUri,
                Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onFull() },
            )
            Spacer(Modifier.width(14.dp))
            Column(
                Modifier
                    .weight(1f)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onFull() },
            ) {
                Text(
                    book.title,
                    color = Color.White,
                    fontFamily = SnProFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    book.author.ifBlank { book.narrator },
                    color = Color.White.copy(alpha = 0.62f),
                    fontFamily = SnProFamily,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        WavySeek(
            fraction = fraction,
            phase = { phase },
            playing = book.isPlaying,
            onSeek = { seeking = it },
            onSeekFinished = {
                val chapter = pos.chapter
                if (chapter != null && duration != null && seeking >= 0f) {
                    state.seekToGlobal(chapter.startMs + (duration * seeking).toLong())
                }
                seeking = -1f
            },
        )
        Row(Modifier.fillMaxWidth()) {
            Text(formatClock(shownMs), color = Color.White.copy(alpha = 0.6f), fontFamily = SnProFamily, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            Text(
                duration?.let { "-" + formatClock((it - shownMs).coerceAtLeast(0L)) } ?: "",
                color = Color.White.copy(alpha = 0.6f),
                fontFamily = SnProFamily,
                fontSize = 13.sp,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(40.dp))
            Spacer(Modifier.weight(1f))
            IslandSkip(R.drawable.ph_arrow_counter_clockwise, "15", strings.back15) { state.seekBack() }
            Spacer(Modifier.width(18.dp))
            Box(
                Modifier
                    .size(60.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { state.playPause() }
                    .semantics { contentDescription = if (book.isPlaying) strings.pause else strings.play },
                contentAlignment = Alignment.Center,
            ) {
                PhIcon(if (book.isPlaying) R.drawable.ph_pause_fill else R.drawable.ph_play_fill, 26.dp, Color.Black)
            }
            Spacer(Modifier.width(18.dp))
            IslandSkip(R.drawable.ph_arrow_clockwise, "30", strings.forward30) { state.seekForward() }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onCollapse() }
                    .semantics { contentDescription = strings.collapse },
                contentAlignment = Alignment.Center,
            ) {
                PhIcon(R.drawable.ph_waveform, 22.dp, Color.White.copy(alpha = 0.7f))
            }
        }
    }
}

/** Круглая кнопка перемотки с числом секунд, на сером, как кнопки карточки на iPhone. */
@Composable
private fun IslandSkip(icon: Int, seconds: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.14f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        PhIcon(icon, 26.dp)
        Text(seconds, color = Color.White, fontFamily = SnProFamily, fontWeight = FontWeight.Bold, fontSize = 8.sp)
    }
}

/**
 * Шкала главы: пройденная часть — бегущая волна, остаток — ровная линия, бегунок — белая точка. Касание и
 * перетаскивание перематывают так же, как шкала полного плеера.
 */
@Composable
private fun WavySeek(
    fraction: Float,
    phase: () -> Float,
    playing: Boolean,
    onSeek: (Float) -> Unit,
    onSeekFinished: () -> Unit,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(26.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { onSeek((it.x / size.width).coerceIn(0f, 1f)) },
                    onDragEnd = onSeekFinished,
                    onDragCancel = onSeekFinished,
                    onDrag = { change, _ -> change.consume(); onSeek((change.position.x / size.width).coerceIn(0f, 1f)) },
                )
            }
            .pointerInput(Unit) {
                detectTapGestures { onSeek((it.x / size.width).coerceIn(0f, 1f)); onSeekFinished() }
            }
            .drawBehind {
                val stroke = 3.dp.toPx()
                val knob = 6.dp.toPx()
                val y = size.height / 2f
                val x = (size.width * fraction.coerceIn(0f, 1f)).coerceIn(knob, size.width - knob)
                // Остаток шкалы.
                drawLine(Color.White.copy(alpha = 0.26f), Offset(x, y), Offset(size.width, y), stroke, StrokeCap.Round)
                // Пройденная часть: синусоида; на паузе амплитуда меньше и волна замирает.
                val amp = if (playing) 4.dp.toPx() else 2.5.dp.toPx()
                val length = 30.dp.toPx()
                val p = phase()
                val path = Path()
                var px = 0f
                path.moveTo(0f, y)
                while (px < x) {
                    px = (px + 2.dp.toPx()).coerceAtMost(x)
                    // Волна гаснет к краям пройденной части, чтобы начало и бегунок стояли ровно на оси.
                    val edge = (px / 12.dp.toPx()).coerceIn(0f, 1f) * ((x - px) / 12.dp.toPx()).coerceIn(0f, 1f)
                    path.lineTo(px, y + amp * edge * sin(px / length * 2f * PI.toFloat() + p))
                }
                drawPath(path, Color.White, style = Stroke(width = stroke, cap = StrokeCap.Round))
                drawCircle(Color.White, radius = knob, center = Offset(x, y))
            },
    )
}
