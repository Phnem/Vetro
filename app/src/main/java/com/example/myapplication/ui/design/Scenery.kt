package com.example.myapplication.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import com.example.myapplication.ui.shared.theme.MotionTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.floor

/** Насколько содержимое страницы прокручено от своего начала, px. Экран отдаёт сюда состояние своего списка. */
@Stable
internal class Travel {
    var source: (() -> Float)? by mutableStateOf(null)
    val px: Float get() = source?.invoke() ?: 0f
}

/** Прокрутка страницы, которой принадлежит содержимое; null — под экраном нет пейзажа. */
internal val LocalTravel = staticCompositionLocalOf<Travel?> { null }

/** Страница рассказывает пейзажу о своём списке. Читается при рисовании, поэтому прокрутка ничего не пересобирает. */
@Composable
internal fun TravelsWith(list: LazyListState) {
    val travel = LocalTravel.current ?: return
    DisposableEffect(travel, list) {
        travel.source = { if (list.firstVisibleItemIndex > 0) FAR_AWAY else list.firstVisibleItemScrollOffset.toFloat() }
        onDispose { travel.source = null }
    }
}

private const val FAR_AWAY = 1e5f

/**
 * Пейзаж за рабочей областью: одна панорама на всё приложение, у каждого раздела в ней своя точка. Камеру двигает
 * пейджер ([position] — страница с дробью), и всё читается только при рисовании.
 */
@Stable
internal class Scenery(private val cameras: List<Sight>, private val position: () -> Float) {
    val travels = List(cameras.size) { Travel() }

    /** Свет солнца: ярче, когда в коллекции есть что-то новое. */
    val sun = Animatable(CALM)

    internal var art by mutableStateOf<LandscapeArt?>(null)
    internal var tones by mutableStateOf(NightTones)
    /** Другое время суток, которое гаснет после смены темы. */
    internal var past by mutableStateOf<Pair<LandscapeArt, DesignTones>?>(null)
    internal val dawn = Animatable(1f)

    fun sight(density: Float): Sight {
        val at = position().coerceIn(0f, cameras.size - 1f)
        val left = floor(at).toInt()
        val from = cameras[left].scrolled(travels[left].px, density)
        if (at == left.toFloat()) return from
        return lerp(from, cameras[left + 1].scrolled(travels[left + 1].px, density), at - left)
    }

    companion object {
        const val CALM = .6f
        const val FRESH = 1f
    }
}

@Composable
internal fun LandscapeCanvas(scenery: Scenery, modifier: Modifier = Modifier) {
    val tones = designTones(DesignSwitch.dark)
    // Считается один раз на тему; дальше пейзаж есть уже в первом кадре.
    LandscapeArt.ready(tones.isDark)?.let { if (scenery.art == null) { scenery.art = it; scenery.tones = tones } }
    LaunchedEffect(scenery, tones) {
        val art = withContext(Dispatchers.Default) { LandscapeArt.of(tones.isDark) }
        val before = scenery.art
        if (before != null && scenery.tones !== tones) {
            scenery.dawn.snapTo(0f)
            scenery.past = before to scenery.tones
        }
        scenery.art = art
        scenery.tones = tones
        scenery.dawn.animateTo(1f, MotionTokens.standard())
        scenery.past = null
    }
    Spacer(modifier.drawBehind { drawScenery(scenery) })
}

private fun DrawScope.drawScenery(scenery: Scenery) {
    val sight = scenery.sight(density)
    val tones = scenery.tones
    val art = scenery.art
    drawRect(tones.page)
    if (art == null) {
        // Первый миг, пока картинка не готова: те же тона без облаков.
        drawRect(Brush.verticalGradient(0f to tones.main[20], sight.horizon to tones.main[if (tones.isDark) 30 else 10], 1f to tones.page))
        drawRect(tones.page, alpha = sight.veil)
    } else {
        val past = scenery.past
        if (past != null) {
            drawLandscape(past.first, past.second, size, sight, scenery.sun.value)
            val fade = Paint().apply { alpha = scenery.dawn.value.coerceIn(0f, 1f) }
            drawIntoCanvas { it.saveLayer(Rect(Offset.Zero, size), fade) }
            drawRect(tones.page)
        }
        drawLandscape(art, tones, size, sight, scenery.sun.value)
        if (past != null) drawIntoCanvas { it.restore() }
    }
    drawGrain(if (tones.isDark) .030f else .022f)
}

/** Прокрученному содержимому нужен покой: пейзаж уходит вдвое медленнее него и тонет в тоне страницы. */
internal fun Sight.scrolled(travel: Float, density: Float): Sight {
    if (travel <= 0f) return this
    val t = (travel / (160f * density)).coerceIn(0f, 1f)
    return copy(lift = lift + minOf(travel, 320f * density) * .5f, veil = veil + (1f - veil) * t * t * (3f - 2f * t))
}

internal fun lerp(from: Sight, to: Sight, share: Float): Sight = Sight(
    from.pan + (to.pan - from.pan) * share, from.horizon + (to.horizon - from.horizon) * share,
    from.veil + (to.veil - from.veil) * share, from.lift + (to.lift - from.lift) * share,
)
