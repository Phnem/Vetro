package com.example.myapplication.ui.shared.theme

import com.example.myapplication.ui.design.orNext
import com.example.myapplication.ui.design.nextColors
import com.example.myapplication.ui.design.NightTones
import com.example.myapplication.ui.design.DesignSwitch
import com.example.myapplication.ui.design.DayTones
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

// ============================================================
// Брендовая палитра Vetro: чёрный/белый + оттенки серого + фирменные оранжевый и зелёный.
// Источник — брендовый color palette sheet:
//   Branding orange #E85002, Primary #000000, White #F9F9F9,
//   Gray #646464, Light Gray #A7A7A7, Dark Gray #333333,
//   Gradient: #000000 → #C10801 → #F16001 → #D9C3AB.
//   Brand green #34C759 (v3.3.5) — отдельный цвет «успеха».
// Все смысловые роли (акценты, метрики, рейтинги) выражаются через эти тона.
// ============================================================

/** Фирменный оранжевый — главный акцент приложения (#E85002). */
val BrandOrange = Color(0xFFE85002)
/** Яркий оранжевый из брендового градиента (#F16001) — второй, «светящийся» акцент. */
val BrandOrangeBright = Color(0xFFF16001)
/** Глубокий красный из брендового градиента (#C10801) — destructive / ошибки / низкие оценки. */
val BrandDeepRed = Color(0xFFC10801)
/** Фирменный зелёный (#34C759) — второй брендовый цвет, рядом с оранжевым. */
val BrandGreen = Color(0xFF34C759)
/** Песочный из хвоста брендового градиента (#D9C3AB). */
val BrandSand = Color(0xFFD9C3AB)

/** Нейтрали брендового листа — для мест, где нужен сам тон, а не роль (фон/текст/рамка). */
val BrandGray = Color(0xFF646464)
val BrandLightGray = Color(0xFFA7A7A7)
val BrandDarkGray = Color(0xFF333333)

/**
 * «Успех» — один цвет для всех состояний «готово»: просмотрено, скачано, подтверждено. Раньше
 * их было три разных зелёных (#20C997, #34C759, #4CAF50).
 */
val StatusSuccess = BrandGreen
/** Тёплый песочный из хвоста градиента (#D9C3AB) — мягкий тёплый акцент. */
val BrandTan = BrandOrange


/** Акценты плиток настроек — оттенки одной тёплой монохромной гаммы. */
/** Язык — фирменный оранжевый для слайдера */
val SettingsAccentLangDarkBlue: Color get() = BrandOrange.orNext(DesignSwitch.dark) { signal }
/** Тема — яркий оранжевый акцент слайдера */
val SettingsAccentThemeDarkGreen: Color get() = BrandOrangeBright.orNext(DesignSwitch.dark) { signal }
val SettingsAccentCloudLightBlue: Color get() = BrandTan.orNext(DesignSwitch.dark) { signal }
/** Контент — приглушённая обожжённая глина */
val SettingsAccentContentOrange: Color get() = BrandOrange.orNext(DesignSwitch.dark) { signal }
val SettingsAccentContactLightGreen: Color get() = BrandLightGray.orNext(DesignSwitch.dark) { inkSoft }
/** Акцент плитки доната (кофейный / тёплый) */
val SettingsAccentDonationCoffee: Color get() = BrandOrange.orNext(DesignSwitch.dark) { signal }

// M3 Accent — тёплый тонально-оранжевый контейнер (заменил mauve),
// как у FilledTonalButton / secondaryContainer
val AccentMauveDark = BrandOrange
val AccentOnMauveDark = Color(0xFFFFD9C4)
val AccentMauveLight = Color(0xFFFFDCC7)
val AccentOnMauveLight = Color(0xFF3A1800)

// Рейтинг: от глухого серого (плохо) через глубокий красный к яркому оранжевому
// и песочному — луминансная лестница вдоль брендового градиента.
val RateColor1: Color get() = BrandGray.orNext(DesignSwitch.dark) { inkSoft } // Gray — слабо
val RateColor2: Color get() = BrandDeepRed.orNext(DesignSwitch.dark) { signal } // Deep red
val RateColor3: Color get() = BrandOrange.orNext(DesignSwitch.dark) { signal } // Branding orange
val RateColor4: Color get() = Color(0xFFFF8A3D).orNext(DesignSwitch.dark) { action } // Light orange
val RateColor5: Color get() = BrandOrange.orNext(DesignSwitch.dark) { action } // Tan — вершина градиента

val RateColorEmpty = Color(0xFFE0E0E0)
val EpisodesColor: Color get() = BrandOrangeBright.orNext(DesignSwitch.dark) { action }
val TimeColor: Color get() = BrandLightGray.orNext(DesignSwitch.dark) { inkSoft }
val RatingColor: Color get() = BrandOrange.orNext(DesignSwitch.dark) { action }
val RankColor: Color get() = BrandTan.orNext(DesignSwitch.dark) { action }

/** Тёмная тема: тёплый почти-чёрный базовый фон #141211 + нейтральные серые ступени. */
val DarkBackground: Color get() = if (nextColors) NightTones.page else Color(0xFF141211)
val DarkSurface: Color get() = if (nextColors) NightTones.panel else Color(0xFF262626)
val DarkSurfaceVariant: Color get() = if (nextColors) NightTones.main[30] else BrandDarkGray
val DarkTextPrimary: Color get() = if (nextColors) NightTones.ink else Color(0xFFF9F9F9)
val DarkTextSecondary: Color get() = if (nextColors) NightTones.inkSoft else BrandLightGray
val DarkBorder: Color get() = if (nextColors) NightTones.hairline else Color.White.copy(alpha = 0.08f)
/** Нейтральная «чистая» светлая палитра (без тёплого крема). */
val LightBackground: Color get() = if (nextColors) DayTones.page else if (LightPalette.warm) LightPalette.Background else Color(0xFFF9F9F9)
val LightSurface: Color get() = if (nextColors) DayTones.panel else Color.White
val LightSurfaceVariant: Color get() = if (nextColors) DayTones.main[30] else if (LightPalette.warm) LightPalette.Fill else Color(0xFFF0F0F0)
val LightTextPrimary: Color get() = if (nextColors) DayTones.ink else Color(0xFF1A1A1A)
val LightTextSecondary: Color get() = if (nextColors) DayTones.inkSoft else BrandGray
val LightBorder: Color get() = if (nextColors) DayTones.hairline else if (LightPalette.warm) LightPalette.Border else Color(0xFFE2E2E2)

/**
 * Светлая тема нового дизайна: второй цвет — фирменный песочный
 * [BrandSand]. Фон экрана песочный, карточки белые, плитки и пилюли — плотнее фона. Флаг общий на
 * процесс: эти цвета читают и обычные функции [IosDesign], где composition local недоступен.
 */
object LightPalette {
    /** Новый дизайн постоянный, поэтому песочная палитра включена всегда. */
    val warm: Boolean get() = true

    val Background = Color(0xFFF4EDE6)
    val Fill = Color(0xFFE9DDD0)
    val Border = Color(0xFFE0D0BE)
}

/** Пастельная подложка иконки + tint с достаточным контрастом на светлой теме. */
data class IconWellColors(
    val background: Color,
    val tint: Color,
)

private fun Color.relativeLuminance(): Float {
    fun linearize(c: Float): Float =
        if (c <= 0.04045f) c / 12.92f
        else StrictMath.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
    val r = linearize(red)
    val g = linearize(green)
    val b = linearize(blue)
    return 0.2126f * r + 0.7152f * g + 0.0722f * b
}

fun iconWellColorsLight(accent: Color): IconWellColors {
    val background = lerp(Color.White, accent, 0.18f)
    val lum = accent.relativeLuminance()
    val tint = when {
        lum > 0.62f -> lerp(accent, Color(0xFF1A1A1C), 0.62f)
        lum > 0.38f -> lerp(accent, Color(0xFF1A1A1C), 0.42f)
        else -> lerp(accent, Color(0xFF1A1A1C), 0.22f)
    }
    return IconWellColors(background = background, tint = tint)
}

fun settingsIconWellColors(isDark: Boolean, accent: Color): IconWellColors =
    if (isDark) {
        IconWellColors(background = OverlayThemeTokens.TileIconBgDark, tint = accent)
    } else {
        iconWellColorsLight(accent)
    }

/** Цвет по 10-балльному рейтингу: пять ступеней вдоль брендового градиента. */
fun getRatingColor(rating: Float): Color = when {
    rating <= 0f -> Color.Gray
    rating <= 2f -> RateColor1
    rating <= 4f -> RateColor2
    rating <= 6f -> RateColor3
    rating <= 8f -> RateColor4
    else -> RateColor5
}
