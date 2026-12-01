package com.example.myapplication.ui.shared.mininotif

import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.view.View
import androidx.compose.ui.geometry.Rect
import kotlin.math.max
import kotlin.math.min

/**
 * Экспериментальный режим «динамический остров»: плашка mininotif вырастает из выреза камеры и
 * прячется обратно в него. Здесь — где этот вырез и какие размеры у острова; рисует [MiniNotifHost].
 */

/** Положение плашки в координатах окна, px: центр по горизонтали, верх и размеры. */
internal data class IslandFrame(
    val centerX: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    /** Высота верхней части, занятой камерой: содержимое центрируется ниже неё. */
    val cameraZone: Float = 0f,
)

/**
 * Вырез камеры у верхнего края окна, px; null — выреза нет (или он скрыт под экраном). С Android 12
 * берётся точный контур, раньше — прямоугольник системы, который у «дырки» бывает вытянут до самого края.
 */
internal fun cameraHole(view: View): Rect? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
    val cutout = view.rootWindowInsets?.displayCutout ?: return null
    val top = cutout.boundingRectTop.takeUnless { it.isEmpty } ?: return null
    val box = RectF(top)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        cutout.cutoutPath?.let { shape ->
            val upper = Path().apply { addRect(box, Path.Direction.CW) }
            if (upper.op(shape, Path.Op.INTERSECT) && !upper.isEmpty) {
                val exact = RectF()
                @Suppress("DEPRECATION")
                upper.computeBounds(exact, true)
                return squareHole(Rect(exact.left, exact.top, exact.right, exact.bottom))
            }
        }
    }
    return squareHole(Rect(box.left, box.top, box.right, box.bottom))
}

/**
 * Вытянутый вниз прямоугольник — не форма камеры, а место под неё на всю высоту строки состояния
 * (так объявляет вырез HyperOS: даже его «контур» — прямоугольник от края экрана). Сама дырка —
 * круг посередине, на одной линии со значками.
 */
internal fun squareHole(box: Rect): Rect {
    if (box.height <= box.width) return box
    val top = box.center.y - box.width / 2f
    return Rect(box.left, top, box.right, top + box.width)
}

/** Из чего остров вылезает и во что возвращается: сам вырез; без него — точка у верхнего края. */
internal fun islandSeed(hole: Rect?, screenWidth: Float, fallbackTop: Float, fallbackSize: Float): IslandFrame =
    if (hole != null) {
        IslandFrame(hole.center.x, hole.top, hole.width, hole.height)
    } else {
        IslandFrame(screenWidth / 2f, fallbackTop, fallbackSize, fallbackSize)
    }

/**
 * Раскрытый остров: по центру экрана (дырка в углу — он переезжает к центру), верх чуть выше камеры,
 * содержимое целиком ниже неё — камера его не перекрывает.
 */
internal fun islandExpanded(
    hole: Rect?,
    contentWidth: Float,
    contentHeight: Float,
    screenWidth: Float,
    sideMargin: Float,
    gap: Float,
    fallbackTop: Float,
): IslandFrame {
    val top = if (hole != null) max(hole.top - gap, 0f) else fallbackTop
    val cameraZone = if (hole != null) hole.bottom - top else 0f
    val widest = screenWidth - sideMargin * 2
    val width = min(max(contentWidth, (hole?.width ?: 0f) + gap * 2), widest)
    return IslandFrame(screenWidth / 2f, top, width, contentHeight + cameraZone, cameraZone)
}
