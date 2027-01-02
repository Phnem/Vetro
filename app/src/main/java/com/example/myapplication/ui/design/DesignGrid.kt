package com.example.myapplication.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Shapes
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import androidx.compose.foundation.layout.PaddingValues as LayoutPaddingValues
import androidx.compose.foundation.layout.padding as layoutPadding
import androidx.compose.foundation.shape.RoundedCornerShape as FoundationCornerShape

// Функции ниже носят имена стандартных: экран встаёт на сетку, когда импортирует их отсюда.

private const val STEP = 8f

/** Ближайшее кратное 8dp. Отступ меньше 4dp исчезает, всё крупнее сохраняет хотя бы один шаг. */
fun Dp.onGrid(): Dp = if (value < 4f) 0.dp else (floor(value / STEP + .5f) * STEP).dp

/**
 * То же для угла. Радиус «совсем круглый» таким и остаётся, а меньше 6dp — это закругление самой детали (полоска,
 * метка в легенде, переплёт книги): на сетке она превратилась бы в кружок.
 */
fun Dp.cornerOnGrid(): Dp = if (value < 6f || value >= 100f) this else maxOf(onGrid(), STEP.dp)

/**
 * Радиус для мест, где он хранится числом: константа, обводка, рисование. [next] называют, когда угол лежит внутри
 * другого: внутренний радиус равен внешнему минус поле, иначе просвет между ними на повороте не ровный.
 */
internal fun Dp.corner(next: Dp = cornerOnGrid()): Dp = if (isNext) next else this

internal val NextShapes = Shapes(
    extraSmall = FoundationCornerShape(16.dp),
    small = FoundationCornerShape(50),
    medium = FoundationCornerShape(16.dp),
    large = FoundationCornerShape(24.dp),
)

/** [next] называют там, где сетка поняла бы просвет неверно: щель между самостоятельными карточками — не ноль, а шаг. */
internal fun Dp.step(next: Dp = onGrid()): Dp = if (isNext) next else this

internal fun Modifier.padding(all: Dp): Modifier = layoutPadding(all.step())

internal fun Modifier.padding(horizontal: Dp = 0.dp, vertical: Dp = 0.dp): Modifier =
    layoutPadding(horizontal = horizontal.step(), vertical = vertical.step())

internal fun Modifier.padding(start: Dp = 0.dp, top: Dp = 0.dp, end: Dp = 0.dp, bottom: Dp = 0.dp): Modifier =
    layoutPadding(start.step(), top.step(), end.step(), bottom.step())

/** Поле, от которого зависит посадка детали внутри капсулы (ползунок, пилюля, кружок): сетка его не трогает. */
internal fun Modifier.exactPadding(all: Dp): Modifier = layoutPadding(all)

internal fun Modifier.exactPadding(start: Dp = 0.dp, top: Dp = 0.dp, end: Dp = 0.dp, bottom: Dp = 0.dp): Modifier =
    layoutPadding(start, top, end, bottom)

/** Готовые поля (инсеты, поля списка) приходят уже посчитанными: их сетка не трогает. */
internal fun Modifier.padding(paddingValues: PaddingValues): Modifier = layoutPadding(paddingValues)

internal fun PaddingValues(all: Dp): PaddingValues = LayoutPaddingValues(all.step())

internal fun PaddingValues(horizontal: Dp = 0.dp, vertical: Dp = 0.dp): PaddingValues =
    LayoutPaddingValues(horizontal.step(), vertical.step())

internal fun PaddingValues(start: Dp = 0.dp, top: Dp = 0.dp, end: Dp = 0.dp, bottom: Dp = 0.dp): PaddingValues =
    LayoutPaddingValues(start.step(), top.step(), end.step(), bottom.step())

/** [Arrangement.spacedBy] с просветом по сетке. */
internal fun spacedBy(space: Dp): Arrangement.HorizontalOrVertical = Arrangement.spacedBy(space.step())

internal fun spacedBy(space: Dp, alignment: Alignment.Horizontal): Arrangement.Horizontal =
    Arrangement.spacedBy(space.step(), alignment)

internal fun spacedBy(space: Dp, alignment: Alignment.Vertical): Arrangement.Vertical =
    Arrangement.spacedBy(space.step(), alignment)

/** Шов между строками одной группы — линия, а не отступ: сетка его не убирает. */
internal fun groupSeam(): Arrangement.HorizontalOrVertical = Arrangement.spacedBy(3.dp)

/** Строка группы: крайние скруглены наружу, как вся карточка, у соседних углы мелкие, и группа читается цельной. */
internal fun groupRowShape(first: Boolean, last: Boolean): FoundationCornerShape {
    val top = (if (first) 22.dp else 6.dp).corner()
    val bottom = (if (last) 22.dp else 6.dp).corner()
    return FoundationCornerShape(topStart = top, topEnd = top, bottomEnd = bottom, bottomStart = bottom)
}

internal fun RoundedCornerShape(size: Dp): FoundationCornerShape =
    FoundationCornerShape(if (isNext) size.cornerOnGrid() else size)

internal fun RoundedCornerShape(percent: Int): FoundationCornerShape = FoundationCornerShape(percent)

internal fun RoundedCornerShape(
    topStart: Dp = 0.dp, topEnd: Dp = 0.dp, bottomEnd: Dp = 0.dp, bottomStart: Dp = 0.dp,
): FoundationCornerShape = if (!isNext) FoundationCornerShape(topStart, topEnd, bottomEnd, bottomStart)
    else FoundationCornerShape(topStart.cornerOnGrid(), topEnd.cornerOnGrid(), bottomEnd.cornerOnGrid(), bottomStart.cornerOnGrid())
