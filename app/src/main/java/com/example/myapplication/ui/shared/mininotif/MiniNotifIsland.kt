package com.example.myapplication.ui.shared.mininotif

import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.view.View
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import com.example.myapplication.ui.shared.theme.BrandDeepRed
import com.example.myapplication.ui.shared.theme.BrandGreen
import com.example.myapplication.ui.shared.theme.BrandOrange

/** Геометрия острова в пикселях. Вертикальное положение задаёт [MiniNotifHost] по системным отступам. */
internal data class IslandFrame(
    val centerX: Float,
    val width: Float,
    val height: Float,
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

/**
 * Тонкая окантовка чёрного острова. На светлом фоне её нет (чёрная плашка видна сама), на тёмном она
 * отделяет остров от страницы. Цвет — цвет активности: явный [MiniNotifItem.keylineTint] или по виду
 * плашки; нейтральная кромка слабее цветной.
 */
internal fun islandKeyline(item: MiniNotifItem?, isDark: Boolean): Color? {
    if (!isDark) return null
    val tint = item?.keylineTint ?: when (item?.kind) {
        MiniNotifKind.Success -> BrandGreen
        MiniNotifKind.Warning, MiniNotifKind.Progress -> BrandOrange
        MiniNotifKind.Error -> BrandDeepRed
        else -> Color.White
    }
    return islandKeylineColor(tint)
}

/** Кромка из цвета активности: нейтральный белый слабее, цветные заметнее. */
internal fun islandKeylineColor(tint: Color): Color =
    tint.copy(alpha = if (tint == Color.White) 0.16f else 0.40f)

/** Остров начинает и заканчивает движение на линии камеры под строкой состояния. */
internal fun islandSeed(hole: Rect?, screenWidth: Float, size: Float): IslandFrame =
    IslandFrame(hole?.center?.x ?: screenWidth / 2f, size, size)

/** Раскрытый остров центрируется на экране и принимает размеры содержимого. */
internal fun islandExpanded(
    contentWidth: Float,
    contentHeight: Float,
    screenWidth: Float,
    sideMargin: Float,
): IslandFrame = IslandFrame(
    centerX = screenWidth / 2f,
    width = contentWidth.coerceAtMost(screenWidth - sideMargin * 2),
    height = contentHeight,
)
