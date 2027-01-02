package com.example.myapplication.ui.design

import com.example.myapplication.ui.shared.theme.BrandLightGray as ClassicLightGray
import com.example.myapplication.ui.shared.theme.BrandGray as ClassicGray
import com.example.myapplication.ui.shared.theme.BrandGreen as ClassicGreen
import com.example.myapplication.ui.shared.theme.BrandSand as ClassicSand
import com.example.myapplication.ui.shared.theme.BrandOrangeBright as ClassicOrangeBright
import com.example.myapplication.ui.shared.theme.BrandOrange as ClassicOrange
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Один базовый цвет десятью ступенями, `scale[10]`..`scale[100]`; сотая ступень — сам базовый цвет. */
@Immutable
class ToneScale(private vararg val steps: Int) {
    init { require(steps.size == 10) }
    operator fun get(percent: Int): Color {
        require(percent in 10..100 && percent % 10 == 0)
        return Color(0xFF000000.toInt() or steps[percent / 10 - 1])
    }
}

/**
 * Палитра нового дизайна: три цвета бренда по десять ступеней. Настроение — закат над рекой, как у Куинджи
 * («Красный закат на Днепре»), но цвета взяты из бренда, с картины они не измерялись.
 * - Main — фирменный оранжевый: ночью #F16001, днём тот же оттенок темнее, чтобы текст на нём читался.
 * - Accent — песочный #D9C3AB, второй цвет светлой темы.
 * - Text — тёплый почти чёрный и почти белый.
 * Ступени смешаны с тоном бумаги [ground] в OKLab; насыщенность растёт медленнее светлоты, поэтому младшие
 * ступени спокойные. Ночь — своя шкала, а роли общие.
 */
@Immutable
class DesignTones(
    val isDark: Boolean,
    val ground: Color,
    val main: ToneScale,
    val accent: ToneScale,
    val text: ToneScale,
    /** Зелёный бренда для «готово» и «просмотрено»: днём темнее, иначе на песочном он не читается. */
    val success: Color,
) {
    /** Main 10: страница. */
    val page get() = main[10]
    /** Main 20: карточки, панели и спокойные блоки. */
    val panel get() = main[20]
    /** Main 40: то, что выбрано. */
    val active get() = main[40]
    /** Main 100: одно главное действие экрана и больше ничего. */
    val action get() = main[100]
    val onAction get() = ground
    /** Text 100: заголовки и главное содержимое. */
    val ink get() = text[100]
    /** Text 70: подписи и вторичный текст. */
    val inkSoft get() = text[70]
    /** Accent: только статусы, метки и мелкие знаки. */
    val signal get() = accent[100]
    /** Main 20 стеклом: пейзаж просвечивает, текст на нём держит контраст. */
    val pane get() = main[20].copy(alpha = .70f)
    /** Спокойный блок, который может лежать на странице, панели или стекле. */
    val idle get() = main[50].copy(alpha = if (isDark) .30f else .20f)
    val hairline get() = text[100].copy(alpha = if (isDark) .14f else .10f)
}

val DayTones = DesignTones(
    isDark = false,
    ground = Color(0xFFFFFBF6),
    main = ToneScale(0xF3EBE0, 0xE9DBC9, 0xE1CAB3, 0xDAB99D, 0xD3A787, 0xCD9571, 0xC6805A, 0xBE6942, 0xB55227, 0xA93801),
    accent = ToneScale(0xEFEAE4, 0xDFDAD3, 0xD0C9C2, 0xC1B9B1, 0xB2A9A0, 0xA39A90, 0x948B80, 0x867C70, 0x786D61, 0x6A5F52),
    text = ToneScale(0xE6E1DC, 0xCDC8C3, 0xB4AFAA, 0x9D9792, 0x817A76, 0x675F5B, 0x4F4844, 0x403834, 0x2F2723, 0x1E1713),
    success = Color(0xFF1B6F32),
)

val NightTones = DesignTones(
    isDark = true,
    ground = Color(0xFF0D0A09),
    main = ToneScale(0x191411, 0x291E18, 0x3A271D, 0x4E3022, 0x643824, 0x7B4026, 0x944B24, 0xB05420, 0xCF5A17, 0xF16001),
    accent = ToneScale(0x1D1916, 0x2F2924, 0x413A33, 0x554B42, 0x695E53, 0x7F7163, 0x948575, 0xAB9986, 0xC2AE98, 0xD9C3AB),
    text = ToneScale(0x201C1B, 0x34302E, 0x494543, 0x605C59, 0x777370, 0x908B88, 0xA9A5A1, 0xC3BEBA, 0xDED9D4, 0xF9F4EF),
    success = Color(0xFF34C759),
)

fun designTones(dark: Boolean): DesignTones = if (dark) NightTones else DayTones

/** Тона текущей темы — для кода, который не знает, тёмная она или светлая. */
internal val tones: DesignTones get() = designTones(DesignSwitch.dark)

/** Цвет, записанный для прежнего вида, и то, что стоит на его месте в новом. */
internal inline fun Color.orNext(dark: Boolean, next: DesignTones.() -> Color): Color =
    if (nextColors) designTones(dark).next() else this

// Брендовые цвета под прежними именами: экран получает их вместо исходных, когда импортирует отсюда. Плееры,
// читалки и виджеты импортируют исходные, поэтому их новый дизайн не перекрашивает.

val BrandOrange: Color get() = if (nextColors) tones.action else ClassicOrange
val BrandOrangeBright: Color get() = if (nextColors) tones.action else ClassicOrangeBright
val BrandTan: Color get() = BrandOrange

/** Заливка выбранного пункта. Раньше это тот же оранжевый, что у главной кнопки; в новом дизайне роли разные. */
val Chosen: Color get() = if (nextColors) tones.active else ClassicOrange
val OnChosen: Color get() = if (nextColors) tones.ink else Color.White
/** Текст и значки на [BrandOrange]: ночью фирменный оранжевый светлый, белое на нём не читается. */
val OnBrand: Color get() = if (nextColors) tones.onAction else Color.White

/** Второстепенный текст «основным цветом с прозрачностью»: в новом дизайне он не бледнее, чем 4,5:1. */
fun Color.faded(alpha: Float): Color = copy(alpha = if (nextColors) maxOf(alpha, .68f) else alpha)
val BrandSand: Color get() = if (nextColors) tones.accent[if (tones.isDark) 100 else 50] else ClassicSand
val BrandGreen: Color get() = if (nextColors) tones.success else ClassicGreen
val StatusSuccess: Color get() = BrandGreen
val BrandGray: Color get() = if (nextColors) tones.inkSoft else ClassicGray
val BrandLightGray: Color get() = if (nextColors) tones.inkSoft else ClassicLightGray

/** Роли Material из тех же тонов: экраны продолжают читать `MaterialTheme.colorScheme`. */
internal fun nextColorScheme(dark: Boolean): ColorScheme {
    val t = designTones(dark)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = t.action, onPrimary = t.onAction, primaryContainer = t.active, onPrimaryContainer = t.ink,
        secondary = t.inkSoft, onSecondary = t.ground, secondaryContainer = t.active, onSecondaryContainer = t.ink,
        tertiary = t.signal, onTertiary = t.ground, tertiaryContainer = t.accent[30], onTertiaryContainer = t.ink,
        background = t.page, onBackground = t.ink, surface = t.panel, onSurface = t.ink,
        surfaceVariant = t.main[30], onSurfaceVariant = t.inkSoft, surfaceTint = Color.Transparent,
        outline = t.text[60], outlineVariant = t.hairline,
        surfaceContainerLowest = t.page, surfaceContainerLow = t.panel, surfaceContainer = t.panel,
        surfaceContainerHigh = t.main[30], surfaceContainerHighest = t.main[30],
    )
}
