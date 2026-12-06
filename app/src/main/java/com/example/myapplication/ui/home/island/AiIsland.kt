package com.example.myapplication.ui.home.island

import android.view.View
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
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
import com.example.myapplication.utils.Haptic
import com.example.myapplication.utils.performHaptic
import com.phnem.vetro.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/** Экспериментальный «остров ИИ» вместо pull-to-refresh и пузырька у поиска. Выставляет MainActivity по dev-флагу. */
internal val LocalAiIsland = staticCompositionLocalOf { false }

private const val RESIST = 0.55f
private val ISLAND_FALLBACK_R = 11.dp
private val ISLAND_GROW = 13.dp
private val ISLAND_MID_CORNER = 40.dp

/**
 * Состояние жеста и раскрытия. Тянешь список вниз от верха: из камеры вытягивается чёрная капля на шейке; отпустил
 * дальше порога — капля разворачивается в окно на весь экран (быстрый чат), назад — сворачивается в камеру.
 * Все поля читаются только в фазе отрисовки/размещения, поэтому жест не пересобирает главную.
 */
@Stable
internal class AiIslandState(
    private val scope: CoroutineScope,
    val thresholdPx: Float,
    val travelPx: Float,
    private val haptic: () -> Unit,
    private val onOpened: () -> Unit,
) {
    private var raw by mutableFloatStateOf(0f)

    /** 0 — окно свёрнуто в каплю, 1 — на весь экран. */
    var expand by mutableFloatStateOf(0f)
        private set

    /** Окно создано (идёт раскрытие, открыто или сворачивается): пока true, чат в композиции. */
    var open by mutableStateOf(false)
        private set

    private var busy = false
    private var armed = false
    private var job: Job? = null

    /** Доля порога, 0..~1.35 (после порога тянется туго). */
    val pull: Float get() = (raw / thresholdPx).coerceAtLeast(0f)

    /** Сдвиг списка вслед за пальцем. */
    fun contentOffsetPx(): Int = (raw * 0.35f).coerceAtMost(travelPx * 0.6f).roundToInt()

    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (busy || open || raw <= 0f || available.y >= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
            val next = max(0f, raw + available.y * RESIST)
            val used = (next - raw) / RESIST
            raw = next
            updateArmed()
            return Offset(0f, used)
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (busy || open || available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
            // За порогом растяжка тугая: окно «пружинит», а не уезжает за экран.
            val k = if (raw > thresholdPx) RESIST * 0.4f else RESIST
            raw = (raw + available.y * k).coerceAtMost(thresholdPx * 1.35f)
            updateArmed()
            return Offset(0f, available.y)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (busy || open || raw <= 0f) return Velocity.Zero
            release()
            return available
        }
    }

    private fun updateArmed() {
        val now = raw >= thresholdPx
        if (now != armed) {
            armed = now
            haptic()
        }
    }

    private fun release() {
        armed = false
        busy = true
        job?.cancel()
        job = scope.launch {
            if (raw >= thresholdPx) openNow() else settle()
        }
    }

    private suspend fun settle() {
        animate(raw, 0f, animationSpec = spring(dampingRatio = 0.72f, stiffness = 320f)) { v, _ -> raw = v }
        busy = false
    }

    private suspend fun openNow() {
        onOpened()
        open = true
        expand = 0f
        // Капля замирает там, где её отпустили, и растёт в окно.
        raw = max(raw, thresholdPx)
        // Первая композиция чата тяжёлая: даём ей пройти до старта пружины, иначе начало раскрытия съедается.
        withFrameNanos { }
        withFrameNanos { }
        animate(0f, 1f, animationSpec = spring(dampingRatio = 0.9f, stiffness = 170f)) { v, _ -> expand = v }
        expand = 1f
        busy = false
    }

    /** Свернуть окно в каплю, а каплю втянуть обратно в камеру. */
    fun close() {
        if (!open || busy) return
        busy = true
        job?.cancel()
        job = scope.launch {
            animate(expand, 0f, animationSpec = spring(dampingRatio = 0.95f, stiffness = 210f)) { v, _ -> expand = v }
            expand = 0f
            open = false
            animate(raw, 0f, animationSpec = spring(dampingRatio = 0.7f, stiffness = 240f)) { v, _ -> raw = v }
            busy = false
        }
    }

    /** Закрыть без анимации: уходим в другой экран, возвращаться к капле незачем. */
    fun closeInstant() {
        job?.cancel()
        expand = 0f
        raw = 0f
        open = false
        busy = false
        armed = false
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
            thresholdPx = with(density) { 118.dp.toPx() },
            travelPx = with(density) { 84.dp.toPx() },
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

/**
 * Слой острова поверх главной: капля с шейкой от камеры во время жеста и окно быстрого чата ([content]) после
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
    val origin = remember { FloatArray(2) }
    val geometry = remember(view, statusTop, density) { IslandGeometry.of(view, statusTop, density) }

    Box(
        modifier
            .fillMaxSize()
            .onGloballyPositioned { c -> c.positionInWindow().let { origin[0] = it.x; origin[1] = it.y } },
    ) {
        // Капля: рисуется только пока тянут или пока окно растёт/сворачивается.
        Canvas(Modifier.fillMaxSize()) {
            val p = island.pull
            if (p <= 0.001f) return@Canvas
            val hide = (1f - island.expand * 5f).coerceIn(0f, 1f)
            if (hide <= 0f) return@Canvas
            val cx = geometry.cx - origin[0]
            val cy = geometry.cy - origin[1]
            val blob = blobOf(island, geometry, cy, this)
            drawIslandBlob(cx, cy, geometry.r, blob.cy, blob.r, p, hide)
        }

        if (island.open) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val t = island.expand.coerceIn(0f, 1f)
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
                // Чёрная заливка капли гаснет, пока окно растёт, и возвращается при сворачивании.
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = (1f - ((island.expand - 0.25f) / 0.5f)).coerceIn(0f, 1f) }
                        .background(Color.Black),
                )
            }
        }

        // Искра в капле: появляется у порога, исчезает по мере раскрытия.
        val icon = 20.dp
        Icon(
            painterResource(R.drawable.ph_sparkle_fill),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier
                .size(icon)
                .offset {
                    val cx = geometry.cx - origin[0]
                    val cy = geometry.cy - origin[1]
                    val blob = blobOf(island, geometry, cy, this)
                    IntOffset((cx - icon.toPx() / 2f).roundToInt(), (blob.cy - icon.toPx() / 2f).roundToInt())
                }
                .graphicsLayer {
                    val a = ((island.pull - 0.55f) / 0.4f).coerceIn(0f, 1f)
                    alpha = a * (1f - island.expand * 6f).coerceIn(0f, 1f)
                    val s = 0.6f + 0.4f * a
                    scaleX = s
                    scaleY = s
                },
        )
    }
}

/** Положение камеры в окне, px: откуда вытягивается капля. */
private class IslandGeometry(val cx: Float, val cy: Float, val r: Float) {
    companion object {
        fun of(view: View, statusTop: Int, density: Density): IslandGeometry {
            val hole = cameraHole(view)
            if (hole != null) return IslandGeometry(hole.center.x, hole.center.y, hole.width / 2f)
            val r = with(density) { ISLAND_FALLBACK_R.toPx() }
            val cy = max(statusTop / 2f, with(density) { 16.dp.toPx() })
            return IslandGeometry(view.rootView.width / 2f, cy, r)
        }
    }
}

private class Blob(val cy: Float, val r: Float)

/** Центр и радиус капли для текущего растяжения: сползает вниз и набухает, окно растёт из этого же места. */
private fun blobOf(island: AiIslandState, g: IslandGeometry, cy: Float, density: Density): Blob {
    val p = island.pull.coerceAtMost(1.35f)
    val travel = island.travelPx * (if (p <= 1f) p else 1f + (p - 1f) * 0.35f)
    val grow = with(density) { ISLAND_GROW.toPx() }
    val r = g.r + grow * p.coerceAtMost(1f)
    return Blob(cy + travel, r)
}

/** Капля на шейке: пока тянешь — шейка тоньше, у порога почти рвётся. */
private fun DrawScope.drawIslandBlob(
    cx: Float, cy: Float, r0: Float, by: Float, r: Float, pull: Float, alpha: Float,
) {
    val color = Color.Black.copy(alpha = alpha)
    val d = by - cy
    if (d > 1f) {
        val neck = lerp(r0 * 0.95f, r0 * 0.5f, pull.coerceIn(0f, 1f))
        val path = Path().apply {
            moveTo(cx - r0, cy)
            cubicTo(cx - neck, cy + d * 0.38f, cx - neck, cy + d * 0.62f, cx - r, by)
            lineTo(cx + r, by)
            cubicTo(cx + neck, cy + d * 0.62f, cx + neck, cy + d * 0.38f, cx + r0, cy)
            close()
        }
        drawPath(path, color)
    }
    drawCircle(color, r0, Offset(cx, cy))
    drawCircle(color, r, Offset(cx, by))
}
