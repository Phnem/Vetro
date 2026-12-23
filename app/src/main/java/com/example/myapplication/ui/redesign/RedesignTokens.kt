package com.example.myapplication.ui.redesign

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.shared.theme.BrandOrange
import com.example.myapplication.ui.shared.theme.BrandSand

/**
 * Токены нового дизайна (dev-флаг `DevPreferencesKeys.NEW_DESIGN`).
 *
 * Цвета берутся только из брендовой палитры ([com.example.myapplication.ui.shared.theme.BrandOrange]
 * и нейтрали), пружины — только из `MotionTokens`. Всё новое лежит в пакете `ui/redesign`: экраны
 * ветвятся по `LocalNewDesign` и зовут отсюда, поэтому утверждённый дизайн переносится целиком, а
 * отклонённый удаляется вместе с пакетом.
 */
object Redesign {
    val ScreenInset = 16.dp
    val Gap = 10.dp
    val SectionGap = 26.dp

    /** Совпадает со скруглением, по которому карточка клипается в переходе главная → Details. */
    val RadiusCard = 24.dp
    /** Вложенная поверхность: радиус карточки минус её поле, углы идут концентрически. */
    val RadiusInner = 14.dp
    val CardPadding = 10.dp

    val ActionSize = 54.dp
    val PillHeight = 38.dp

    val CardShape = RoundedCornerShape(RadiusCard)
    val InnerShape = RoundedCornerShape(RadiusInner)

    /** Мягкая поверхность группы: в тёмной теме подсвечивает фон, в светлой — белый лист с тенью. */
    fun surface(isDark: Boolean): Color =
        if (isDark) Color.White.copy(alpha = 0.065f) else Color.White

    /** Вложенная в группу плитка или невыбранная пилюля. */
    fun inset(isDark: Boolean): Color =
        if (isDark) Color.White.copy(alpha = 0.09f) else BrandSand.copy(alpha = 0.42f)

    /** Блик сверху вниз: край поверхности виден, а рамкой не читается. */
    fun edge(isDark: Boolean): Brush =
        if (isDark) {
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.13f), Color.White.copy(alpha = 0.03f)))
        } else {
            Brush.verticalGradient(listOf(BrandSand.copy(alpha = 0.25f), BrandSand.copy(alpha = 0.55f)))
        }

    fun divider(isDark: Boolean): Color =
        if (isDark) Color.White.copy(alpha = 0.08f) else BrandSand.copy(alpha = 0.55f)

    fun track(isDark: Boolean): Color =
        if (isDark) Color.White.copy(alpha = 0.14f) else BrandSand.copy(alpha = 0.60f)

    /** Тёплая засветка под шапкой главной: фирменный оранжевый, растворяющийся в фоне. */
    fun ambient(isDark: Boolean): Brush = Brush.verticalGradient(
        0f to BrandOrange.copy(alpha = if (isDark) 0.24f else 0.16f),
        0.55f to BrandOrange.copy(alpha = if (isDark) 0.07f else 0.05f),
        1f to Color.Transparent,
    )
}
