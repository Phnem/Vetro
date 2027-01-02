package com.example.myapplication.ui.redesign

import com.example.myapplication.ui.design.BrandOrange
import com.example.myapplication.ui.design.BrandSand
import com.example.myapplication.ui.design.RoundedCornerShape
import androidx.compose.ui.graphics.SolidColor
import com.example.myapplication.ui.design.step
import com.example.myapplication.ui.design.orNext
import com.example.myapplication.ui.design.nextColors
import com.example.myapplication.ui.design.designTones
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Токены нового дизайна. Он постоянный: `LocalNewDesign` всегда `true`.
 *
 * Цвета берутся только из брендовой палитры ([com.example.myapplication.ui.design.BrandOrange]
 * и нейтрали), пружины — только из `MotionTokens`. Всё новое лежит в пакете `ui/redesign`: экраны
 * ветвятся по `LocalNewDesign` и зовут отсюда, поэтому утверждённый дизайн переносится целиком, а
 * отклонённый удаляется вместе с пакетом.
 */
object Redesign {
    val ScreenInset = 16.dp
    val Gap get() = 10.dp.step()

    /** Совпадает со скруглением, по которому карточка клипается в переходе главная → Details. */
    val RadiusCard = 24.dp
    /** Вложенная поверхность: радиус карточки минус её поле, углы идут концентрически. */
    val RadiusInner get() = 14.dp.step()
    val CardPadding get() = 10.dp.step()

    val ActionSize get() = 54.dp.step()
    val PillHeight get() = 38.dp.step()

    val CardShape get() = RoundedCornerShape(RadiusCard)
    val InnerShape get() = RoundedCornerShape(RadiusInner)

    /** Мягкая поверхность группы: в тёмной теме подсвечивает фон, в светлой — белый лист с тенью. */
    fun surface(isDark: Boolean): Color =
        (if (isDark) Color.White.copy(alpha = 0.065f) else Color.White).orNext(isDark) { pane }

    /** Вложенная в группу плитка или невыбранная пилюля. */
    fun inset(isDark: Boolean): Color =
        (if (isDark) Color.White.copy(alpha = 0.09f) else BrandSand.copy(alpha = 0.42f)).orNext(isDark) { idle }

    /** Блик сверху вниз: край поверхности виден, а рамкой не читается. */
    fun edge(isDark: Boolean): Brush =
        if (nextColors) {
            designTones(isDark).hairline.let { Brush.verticalGradient(listOf(it, it.copy(alpha = it.alpha * .4f))) }
        } else if (isDark) {
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.13f), Color.White.copy(alpha = 0.03f)))
        } else {
            Brush.verticalGradient(listOf(BrandSand.copy(alpha = 0.25f), BrandSand.copy(alpha = 0.55f)))
        }

    fun track(isDark: Boolean): Color =
        (if (isDark) Color.White.copy(alpha = 0.14f) else BrandSand.copy(alpha = 0.60f)).orNext(isDark) { main[50].copy(alpha = .36f) }

    /** Тёплая засветка под шапкой главной: фирменный оранжевый, растворяющийся в фоне. */
    fun ambient(isDark: Boolean): Brush = if (nextColors) SolidColor(Color.Transparent) else Brush.verticalGradient(
        0f to BrandOrange.copy(alpha = if (isDark) 0.24f else 0.16f),
        0.55f to BrandOrange.copy(alpha = if (isDark) 0.07f else 0.05f),
        1f to Color.Transparent,
    )
}
