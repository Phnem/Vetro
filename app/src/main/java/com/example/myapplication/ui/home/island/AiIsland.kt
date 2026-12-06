package com.example.myapplication.ui.home.island

import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Icon
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.shared.mininotif.cameraHole
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.example.myapplication.utils.Haptic
import com.example.myapplication.utils.performHaptic
import com.phnem.vetro.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** Экспериментальный «остров ИИ» вместо pull-to-refresh и пузырька у поиска. Выставляет MainActivity по dev-флагу. */
internal val LocalAiIsland = staticCompositionLocalOf { false }

// Числа взяты из референса Android_Punch-Hole_Metaball_Morph.html (там CSS-пиксели, здесь dp).
private val ISLAND_FALLBACK_R = 13.dp
private val MAX_PULL = 58.dp
private val DROP_GROW = 17.dp
private val RUBBER_LIMIT = 120.dp
private val PULL_TRIGGER = 95.dp
private const val FLICK_DP_PER_S = 550f
private const val MIN_FLICK_PULL_DP = 30f
private const val P_MAX_TARGET = 1.12f
private const val P_OPEN = 0.92f
private const val NECK_SPREAD = 0.52f
private const val CONTENT_SHIFT_PULL_DP = 54f
private const val CONTENT_SHIFT_OPEN_DP = 26f
private val ISLAND_MID_CORNER = 40.dp

// Серый «объект» mininotif: тёмно-серый в тёмной теме, бледно-серый в светлой. У самой камеры капля чернеет.
private val ObjectDark = Color(0xFF2C2C2C)
private val ObjectLight = Color(0xFFEDEDED)

private const val PIF = PI.toFloat()

/** Пружина из референса: полунеявный Эйлер, шаг ограничен 32 мс, чтобы тяжёлый кадр не выстреливал её. */
private class Spring(val stiffness: Float, val damping: Float) {
    var value = 0f
    var target = 0f
    var velocity = 0f

    fun step(dt: Float): Float {
        val force = -stiffness * (value - target)
        val damp = -damping * velocity
        velocity += (force + damp) * dt
        value += velocity * dt
        return value
    }

    fun settled() = abs(value - target) < 0.002f && abs(velocity) < 0.02f

    fun reset(v: Float = 0f) {
        value = v
        target = v
        velocity = 0f
    }
}

/**
 * Состояние жеста и раскрытия — те же две пружины, что в референсе: [p] — вытянутость капли из камеры (жёсткость
 * 320, затухание 26), [ex] — раскрытие в окно (270, 25). Тянешь список вниз от верха: капля на перешейке
 * вытягивается следом за пальцем; отпустил дальше порога — капля разворачивается в окно быстрого чата, назад —
 * сворачивается в камеру. Поля читаются только в фазе отрисовки/размещения, поэтому жест не пересобирает главную.
 */
@Stable
internal class AiIslandState(
    private val scope: CoroutineScope,
    private val density: Float,
    private val haptic: () -> Unit,
    private val onOpened: () -> Unit,
) {
    private val pSpring = Spring(320f, 26f)
    private val exSpring = Spring(270f, 25f)

    /** 0 — капля в камере, ~1 — вытянута до упора (в тяге бывает до 1.12). */
    var p by mutableFloatStateOf(0f)
        private set

    /** 0 — окно свёрнуто в каплю, 1 — на весь экран. */
    var ex by mutableFloatStateOf(0f)
        private set

    /** Окно создано (идёт раскрытие, открыто или сворачивается): пока true, чат в композиции. */
    var open by mutableStateOf(false)
        private set

    /** Палец ушёл за порог: на пересечении — лёгкий хаптик. */
    private var armed = false

    private var dy = 0f
    private var dragging = false
    private var closing = false
    private var driver: Job? = null

    /** Сдвиг списка вслед за каплей. */
    fun contentOffsetPx(): Int = ((p * CONTENT_SHIFT_PULL_DP + ex * CONTENT_SHIFT_OPEN_DP) * density).roundToInt()

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (open || dy <= 0f || available.y >= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
            val next = max(0f, dy + available.y)
            val used = next - dy
            dy = next
            follow()
            return Offset(0f, used)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (open || available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
            dy += available.y
            follow()
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (open || dy <= 0f) return Velocity.Zero
            release(available.y / density)
            return available
        }
    }

    /** Цель пружины — резиновая функция от пути пальца (референс: rubberBand(dy, 120) * 1.32, не больше 1.12). */
    private fun follow() {
        dragging = true
        val dp = dy / density
        val band = 1f - exp(-dp / RUBBER_LIMIT.value)
        pSpring.target = min(P_MAX_TARGET, band * 1.32f)
        val now = dp >= PULL_TRIGGER.value
        if (now != armed) {
            armed = now
            haptic()
        }
        ensureDriver()
    }

    private fun release(velocityDpPerS: Float) {
        val dp = dy / density
        val flick = velocityDpPerS > FLICK_DP_PER_S && dp > MIN_FLICK_PULL_DP
        val go = dp >= PULL_TRIGGER.value || flick || pSpring.value >= 0.8f
        dragging = false
        armed = false
        dy = 0f
        if (go) {
            scope.launch { openNow() }
        } else {
            pSpring.target = 0f
            ensureDriver()
        }
    }

    private suspend fun openNow() {
        onOpened()
        closing = false
        open = true
        exSpring.reset(0f)
        ex = 0f
        // Капля замирает у порога, окно растёт из неё.
        pSpring.target = P_OPEN
        ensureDriver()
        // Первая композиция чата тяжёлая: даём ей пройти до старта пружины, иначе начало раскрытия съедается.
        withFrameNanos { }
        withFrameNanos { }
        exSpring.target = 1f
        ensureDriver()
    }

    /** Свернуть окно в каплю, а каплю втянуть обратно в камеру. */
    fun close() {
        if (!open || closing) return
        closing = true
        exSpring.target = 0f
        pSpring.target = 0f
        ensureDriver()
    }

    /** Закрыть без анимации: уходим в другой экран, возвращаться к капле незачем. */
    fun closeInstant() {
        driver?.cancel()
        pSpring.reset()
        exSpring.reset()
        p = 0f
        ex = 0f
        open = false
        closing = false
        dragging = false
        armed = false
        dy = 0f
    }

    private fun ensureDriver() {
        if (driver?.isActive == true) return
        driver = scope.launch {
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0.001f, 0.032f)
                last = now
                p = max(0f, pSpring.step(dt))
                ex = exSpring.step(dt).coerceIn(0f, 1.05f)
                // Окно схлопнулось в каплю — убираем чат из композиции (в референсе то же при ex <= 0.002).
                if (closing && ex <= 0.002f) {
                    exSpring.reset()
                    ex = 0f
                    open = false
                    closing = false
                }
                if (!dragging && pSpring.settled() && exSpring.settled()) break
            }
            if (!open) {
                pSpring.reset()
                p = 0f
            }
        }
    }
}

@Composable
internal fun rememberAiIsland(onOpened: () -> Unit): AiIslandState {
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val opened = rememberUpdatedState(onOpened)
    return remember(density) {
        AiIslandState(
            scope = scope,
            density = density.density,
            haptic = { performHaptic(view, Haptic.Light) },
            onOpened = { opened.value() },
        )
    }
}

/**
 * Хост списка главной: с островом — только перехват жеста; без него — штатный pull-to-refresh
 * (его индикатор рисует сама главная).
 */
@Composable
internal fun HomePullHost(
    island: AiIslandState?,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    state: PullToRefreshState,
    indicator: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    if (island != null) {
        Box(modifier.nestedScroll(island.connection), content = content)
    } else {
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            state = state,
            indicator = indicator,
            modifier = modifier,
            content = content,
        )
    }
}

/** Окно с плавно меняющимся скруглением: от капли до экрана. */
private class IslandWindowShape(private val rect: Rect, private val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(RoundRect(rect, CornerRadius(radius.coerceAtMost(rect.minDimension / 2f))))
}

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

private fun lerp(a: Color, b: Color, t: Float) = Color(
    red = lerp(a.red, b.red, t), green = lerp(a.green, b.green, t),
    blue = lerp(a.blue, b.blue, t), alpha = lerp(a.alpha, b.alpha, t),
)

/** Доля непрозрачности капли: пока окно растёт, капля гаснет за первую треть раскрытия. */
private fun blobOpacity(island: AiIslandState) = (1f - island.ex * 3f).coerceIn(0f, 1f)

/**
 * Слой острова поверх главной: капля с перешейком от камеры во время жеста и окно быстрого чата ([content]) после
 * отпускания. Пока окно закрыто, слой ничего не перехватывает.
 */
@Composable
internal fun AiIslandLayer(
    island: AiIslandState,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.getTop(density)
    val dark = isAppInDarkTheme()
    val surface = if (dark) ObjectDark else ObjectLight
    val rim = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)
    val origin = remember { FloatArray(2) }
    val geometry = remember(view, statusTop, density) { IslandGeometry.of(view, statusTop, density) }
    // Без выреза чернить нечего: «камера» тогда того же серого, что и капля.
    val anchor = if (geometry.hasCamera) Color.Black else surface

    Box(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { c -> c.positionInWindow().let { origin[0] = it.x; origin[1] = it.y } },
    ) {
        // Капля: рисуется только пока тянут или пока окно растёт/сворачивается.
        Canvas(Modifier.fillMaxSize()) {
            if (island.p <= 0.001f) return@Canvas
            val alpha = blobOpacity(island)
            if (alpha <= 0f) return@Canvas
            val cx = geometry.cx - origin[0]
            val cy = geometry.cy - origin[1]
            val blob = blobOf(island, geometry, cy, this)
            drawIslandBlob(cx, cy, geometry.r, blob.cy, blob.r, surface, anchor, rim, alpha)
        }

        if (island.open) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val t = island.ex.coerceIn(0f, 1f)
                        val cx = geometry.cx - origin[0]
                        val cy = geometry.cy - origin[1]
                        val blob = blobOf(island, geometry, cy, this)
                        val rect = Rect(
                            lerp(cx - blob.r, 0f, t), lerp(blob.cy - blob.r, 0f, t),
                            lerp(cx + blob.r, size.width, t), lerp(blob.cy + blob.r, size.height, t),
                        )
                        val mid = ISLAND_MID_CORNER.toPx()
                        val radius = if (t < 0.7f) lerp(blob.r, mid, t / 0.7f) else lerp(mid, 0f, (t - 0.7f) / 0.3f)
                        shape = IslandWindowShape(rect, radius)
                        clip = true
                    },
            ) {
                content()
                // Серая заливка капли гаснет, пока окно растёт, и возвращается при сворачивании.
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = (1f - ((island.ex - 0.25f) / 0.5f)).coerceIn(0f, 1f) }
                        .background(surface),
                )
            }
        }

        // Искра в капле: появляется с вытяжением, гаснет вместе с каплей.
        val icon = 20.dp
        Icon(
            painterResource(R.drawable.ph_sparkle_fill),
            contentDescription = null,
            tint = if (dark) Color.White else Color(0xFF1C1C1E),
            modifier = Modifier
                .size(icon)
                .offset {
                    val cx = geometry.cx - origin[0]
                    val cy = geometry.cy - origin[1]
                    val blob = blobOf(island, geometry, cy, this)
                    IntOffset((cx - icon.toPx() / 2f).roundToInt(), (blob.cy - icon.toPx() / 2f).roundToInt())
                }
                .graphicsLayer {
                    val a = ((island.p - 0.22f) / 0.5f).coerceIn(0f, 1f)
                    alpha = a * blobOpacity(island)
                    val s = 0.65f + 0.35f * a
                    scaleX = s
                    scaleY = s
                },
        )
    }
}

/** Положение камеры в окне, px: откуда вытягивается капля. */
private class IslandGeometry(val cx: Float, val cy: Float, val r: Float, val hasCamera: Boolean) {
    companion object {
        fun of(view: View, statusTop: Int, density: Density): IslandGeometry {
            val hole = cameraHole(view)
            if (hole != null) return IslandGeometry(hole.center.x, hole.center.y, hole.width / 2f, true)
            val r = with(density) { ISLAND_FALLBACK_R.toPx() }
            val cy = max(statusTop / 2f, with(density) { 16.dp.toPx() })
            return IslandGeometry(view.rootView.width / 2f, cy, r, false)
        }
    }
}

private class Blob(val cy: Float, val r: Float)

/** Центр и радиус капли для текущей вытянутости: сползает вниз на MAX_PULL и набухает на DROP_GROW. */
private fun blobOf(island: AiIslandState, g: IslandGeometry, cy: Float, density: Density): Blob {
    val p = island.p
    return Blob(
        cy = cy + p * with(density) { MAX_PULL.toPx() },
        r = g.r + p * with(density) { DROP_GROW.toPx() },
    )
}

/**
 * Перешеек между двумя окружностями — алгоритм метабола из Paper.js (как в референсе): касательные точки с
 * поправкой на «спред», кривые Безье на концах. null — окружности слиплись или числа вышли из строя.
 */
private fun metaballBridge(cx: Float, y1: Float, r1: Float, y2: Float, r2: Float, spread: Float): Path? {
    val d = y2 - y1
    if (d <= abs(r2 - r1) + 0.5f) return null
    val angle1 = PIF / 2f
    var u1 = 0f
    var u2 = 0f
    if (d < r1 + r2) {
        u1 = acos(((r1 * r1 + d * d - r2 * r2) / (2f * r1 * d)).coerceIn(-1f, 1f))
        u2 = acos(((r2 * r2 + d * d - r1 * r1) / (2f * r2 * d)).coerceIn(-1f, 1f))
    }
    val angle2 = acos(((r1 - r2) / d).coerceIn(-1f, 1f))
    val a1a = angle1 + u1 + (angle2 - u1) * spread
    val a1b = angle1 - u1 - (angle2 - u1) * spread
    val a2a = angle1 + PIF - u2 - (PIF - u2 - angle2) * spread
    val a2b = angle1 - PIF + u2 + (PIF - u2 - angle2) * spread

    val p1ax = cx + r1 * cos(a1a); val p1ay = y1 + r1 * sin(a1a)
    val p1bx = cx + r1 * cos(a1b); val p1by = y1 + r1 * sin(a1b)
    val p2ax = cx + r2 * cos(a2a); val p2ay = y2 + r2 * sin(a2a)
    val p2bx = cx + r2 * cos(a2b); val p2by = y2 + r2 * sin(a2b)

    val total = r1 + r2
    val distP = hypot(p1ax - p2ax, p1ay - p2ay)
    val d2 = min(spread * 2.4f, distP / total) * min(1f, d * 2f / total)
    val h1 = r1 * d2
    val h2 = r2 * d2
    val half = PIF / 2f

    val c1ax = p1ax + h1 * cos(a1a - half); val c1ay = p1ay + h1 * sin(a1a - half)
    val c2ax = p2ax + h2 * cos(a2a + half); val c2ay = p2ay + h2 * sin(a2a + half)
    val c2bx = p2bx + h2 * cos(a2b - half); val c2by = p2by + h2 * sin(a2b - half)
    val c1bx = p1bx + h1 * cos(a1b + half); val c1by = p1by + h1 * sin(a1b + half)

    val all = floatArrayOf(p1ax, p1ay, c1ax, c1ay, c2ax, c2ay, p2ax, p2ay, p2bx, p2by, c2bx, c2by, c1bx, c1by, p1bx, p1by)
    if (all.any { !it.isFinite() }) return null
    return Path().apply {
        moveTo(p1ax, p1ay)
        cubicTo(c1ax, c1ay, c2ax, c2ay, p2ax, p2ay)
        lineTo(p2bx, p2by)
        cubicTo(c2bx, c2by, c1bx, c1by, p1bx, p1by)
        close()
    }
}

/**
 * Две окружности и перешеек. Якорь у камеры чёрный (сливается с ней), капля серая как плашка mininotif,
 * перешеек плавно переходит от чёрного к серому. Кромка рисуется под заливкой, поэтому видна только снаружи.
 */
private fun DrawScope.drawIslandBlob(
    cx: Float, cy: Float, r1: Float, by: Float, r2: Float,
    surface: Color, anchor: Color, rim: Color, alpha: Float,
) {
    val bridge = metaballBridge(cx, cy, r1, by, r2, NECK_SPREAD)
    val rimStroke = Stroke(2.dp.toPx())
    val rimColor = rim.copy(alpha = rim.alpha * alpha)
    val from = cy
    val to = max(from + 1f, by - r2 * 0.6f)
    // Как у плашки mininotif: серый держится почти весь путь и чернеет лишь у самой камеры (куб), кромка там гаснет.
    val steps = 8
    val fill = Array(steps + 1) { i ->
        val t = i / steps.toFloat()
        val black = (1f - t) * (1f - t) * (1f - t)
        t to lerp(surface, anchor, black)
    }
    val rimBrush = Brush.verticalGradient(
        *Array(steps + 1) { i ->
            val t = i / steps.toFloat()
            val black = (1f - t) * (1f - t) * (1f - t)
            t to rimColor.copy(alpha = rimColor.alpha * (1f - black))
        },
        startY = from,
        endY = to,
    )
    if (bridge != null) drawPath(bridge, rimBrush, style = rimStroke)
    drawCircle(rimColor, r2, Offset(cx, by), style = rimStroke)

    if (bridge != null) {
        drawPath(bridge, Brush.verticalGradient(*fill, startY = from, endY = to), alpha = alpha)
    }
    drawCircle(anchor, r1, Offset(cx, cy), alpha = alpha)
    drawCircle(surface, r2, Offset(cx, by), alpha = alpha)
}
