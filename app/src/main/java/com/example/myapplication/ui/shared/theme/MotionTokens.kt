package com.example.myapplication.ui.shared.theme

import com.example.myapplication.ui.design.isNext
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * Каноническая таблица моушн-токенов Vetro Echoic — единственный источник правды для всех
 * пружин в приложении. Значения выведены из iOS Motion & Materials гайдбука
 * (`vetro_echoic_ios_motion_guidebook.md`, §2).
 *
 * Конвертация SwiftUI (`response`, `dampingFraction`) → Compose (`stiffness`, `dampingRatio`)
 * при mass = 1.0 точна (§2.1):
 *
 * ```
 * stiffness    = (2π / response)²
 * dampingRatio = dampingFraction
 * ```
 *
 * Все spec-функции параметризованы типом `<T>`, поэтому один и тот же токен применим к
 * `Float`, `Dp`, `IntOffset`, `Rect` (boundsTransform) и т.д. — без дублирования.
 *
 * ⚠ НЕ хардкодь `spring(...)` в UI: бери токен отсюда. Если нужного паттерна нет — добавляй
 * его здесь со ссылкой на раздел гайдбука, а не по месту.
 */
object MotionTokens {

    // ---- Аналитические пружины (§2.1 / §2.2) ---------------------------------

    /** Дефолт, если нет более специфичного токена. iOS "standard interactive" (response 0.55/0.825). */
    fun <T> standard(): SpringSpec<T> = next(.84f, 460) ?: spring(dampingRatio = 0.825f, stiffness = 130.5f)

    /** Season/volume reveal: ~0.47 s, nearly settled, matching the supplied stacked-card reference. */
    fun <T> seasonExpansion(): SpringSpec<T> =
        spring(dampingRatio = 0.90f, stiffness = 180f)

    /** Крупные величественные раскрытия (response 0.65/0.86). */
    fun <T> modalSlow(): SpringSpec<T> = spring(dampingRatio = 0.86f, stiffness = 93.5f)

    /** Карточка → полноэкранное окно, hero-переход (response 0.5/0.7). Намеренно «затяжной». */
    fun <T> heroCard(): SpringSpec<T> = spring(dampingRatio = 0.70f, stiffness = 157.9f)

    /** Нажатие кнопки/строки (response 0.2/0.6) — быстрый упругий отклик. */
    fun <T> press(): SpringSpec<T> = next(.50f, 380) ?: spring(dampingRatio = 0.60f, stiffness = 987f)

    // ---- Практические пружины (§2.2) -----------------------------------------

    /** Выпадающие/контекстные меню — лёгкий перелёт (overshoot). */
    fun <T> menuPop(): SpringSpec<T> = next(.70f, 360) ?: spring(dampingRatio = 0.72f, stiffness = 503.6f)

    /** Появление bottom sheet / дока-окна. */
    fun <T> sheetPresent(): SpringSpec<T> = next(.84f, 460) ?: spring(dampingRatio = 0.86f, stiffness = 380f)

    /** Принудительный дисмисс после fling — критическое затухание, без отскока. */
    fun <T> sheetDismissForced(): SpringSpec<T> = next(1f, 320) ?: spring(dampingRatio = 1.0f, stiffness = 700f)

    /** Возврат «резинки» после оверскролла — критическое затухание, без колебаний. */
    fun <T> overscrollReturn(): SpringSpec<T> = next(1f, 480) ?: spring(dampingRatio = 1.0f, stiffness = 400f)

    /** Быстрый возврат плавающего бара при скролле вверх. */
    fun <T> barReveal(): SpringSpec<T> = spring(dampingRatio = 0.9f, stiffness = 500f)

    /** Попап-диалог: «усадка сверху» 1.15→1.0 с лёгкой ударной физикой. */
    fun <T> dialogPop(): SpringSpec<T> = next(.84f, 460) ?: spring(dampingRatio = 0.75f, stiffness = 500f)

    // ---- Крупные поверхности (UNIVERSAL_MOTION_SPEC.md, §4, закон 4 «Large») -----
    // Шторки и полноэкранные окна: масса больше, чем у меню, поэтому период у верхней границы
    // нормативного диапазона. Вход и выход — разные пружины (закон 5).

    /** Появление: T≈0.46 с, ζ 0.92 — перелёт ≈0.1%, на глаз его нет, но ход мягкий. */
    fun <T> largeSurfaceEnter(): SpringSpec<T> = next(.94f, 440) ?: spring(dampingRatio = 0.92f, stiffness = 186.6f)

    /**
     * Уход: критическое затухание и ≈60–65% времени входа (T≈0.30 с) — закрытие освобождает
     * дорогу, а не прощается покачиванием.
     */
    fun <T> largeSurfaceExit(): SpringSpec<T> = next(1f, 320) ?: spring(dampingRatio = 1f, stiffness = 438.6f)

    /** То же для `boundsTransform` окна, вырастающего из кнопки. */
    private val largeSurfaceEnterBoundsClassic: SpringSpec<Rect> =
        spring(dampingRatio = 0.92f, stiffness = 186.6f, visibilityThreshold = Rect.VisibilityThreshold)
    val largeSurfaceEnterBounds: SpringSpec<Rect> get() = next(.94f, 440, Rect.VisibilityThreshold) ?: largeSurfaceEnterBoundsClassic
    private val largeSurfaceExitBoundsClassic: SpringSpec<Rect> =
        spring(dampingRatio = 1f, stiffness = 438.6f, visibilityThreshold = Rect.VisibilityThreshold)
    val largeSurfaceExitBounds: SpringSpec<Rect> get() = next(1f, 320, Rect.VisibilityThreshold) ?: largeSurfaceExitBoundsClassic

    /** `EaseEnter` (§4): проявление содержимого, когда оболочка уже набрала площадь. */
    val EaseEnter: Easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)
    const val EaseEnterMillis: Int = 140

    /** `EaseExit` (§4): содержимое гаснет раньше, чем край оболочки пройдёт через него. */
    val EaseExit: Easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
    const val EaseExitMillis: Int = 100

    /**
     * Когда проявляется содержимое окна, вырастающего из кнопки (§5): к этому моменту оболочка
     * на пружине [largeSurfaceEnterBounds] прошла ≈80% пути, и текст появляется почти на месте,
     * а не внутри крошечной плашки.
     */
    const val WindowContentRevealDelayMillis: Int = 200

    // ---- Нормативная таблица пружин (UNIVERSAL_MOTION_SPEC.md, §4) -------------
    // Спека задаёт пару (ζ, T) при массе 1: stiffness = (2π / T)². Масса больше единицы
    // (закон 4, «Large») закладывается делением жёсткости, отдельного параметра у Compose нет.

    /** Сжатие при нажатии: ζ 1.0, T 80 мс. */
    fun <T> springPressIn(): SpringSpec<T> = next(1f, 120) ?: specSpring(dampingRatio = 1.00f, periodMillis = 80)

    /** Отпускание, тумблер, шеврон: ζ 0.86, T 200 мс. */
    fun <T> springSnappy(): SpringSpec<T> = next(.74f, 400) ?: specSpring(dampingRatio = 0.86f, periodMillis = 200)

    /** Плавающий док, кнопка скролла, тост, всплывающая карточка: ζ 0.88, T 240 мс. */
    fun <T> springSurface(): SpringSpec<T> = specSpring(dampingRatio = 0.88f, periodMillis = 240)

    /** Появление новых объектов в списке: ζ 0.92, T 320 мс. */
    fun <T> springObject(): SpringSpec<T> = specSpring(dampingRatio = 0.92f, periodMillis = 320)

    /** Любое закрытие: ζ 1.0 (нулевой отскок), T 160 мс ≈ 65% входа (закон 5). */
    fun <T> springExit(): SpringSpec<T> = specSpring(dampingRatio = 1.00f, periodMillis = 160)

    // ---- Плашки уведомлений ---------------------------------------------------
    // Стопка на главной и центр уведомлений говорят на одном наборе пружин: плашка — лёгкий
    // физический объект, поэтому прилёт и заполнение слота слегка перелетают, а уход — нет.
    // Перелёт для ζ < 1: OS = exp(−πζ / √(1 − ζ²)). Скорость пальца везде — начальное условие.

    /** Прилёт плашки сверху: ζ 0.80, T 380 мс — перелёт ≈1.5%, мягкое «приземление». */
    fun <T> notificationArrive(): SpringSpec<T> = specSpring(dampingRatio = 0.80f, periodMillis = 380)

    /** Возврат недосвайпнутой плашки: ζ 0.78, T 300 мс — остаток броска гасится одним покачиванием. */
    fun <T> notificationRebound(): SpringSpec<T> = specSpring(dampingRatio = 0.78f, periodMillis = 300)

    /** Улёт за край: критическое затухание, T 220 мс — плашка не возвращается и не качается. */
    fun <T> notificationFling(): SpringSpec<T> = specSpring(dampingRatio = 1.00f, periodMillis = 220)

    /** Соседи занимают освободившийся слот: ζ 0.72, T 340 мс — перелёт ≈4%, «приятное падение». */
    fun <T> notificationReflow(): SpringSpec<T> = specSpring(dampingRatio = 0.72f, periodMillis = 340)

    /**
     * Сдвиг элемента списка на освободившееся место. Каскад без таймеров: у каждой следующей
     * плашки период на 8% длиннее, и волна сама бежит вниз, не обрывая скорость ни одной из них.
     */
    fun notificationReflowOffset(order: Int): SpringSpec<IntOffset> {
        val stretch = 1f + 0.08f * order.coerceIn(0, StaggerMaxItems)
        val omega = 2f * Math.PI.toFloat() / (0.340f * stretch)
        return spring(
            dampingRatio = 0.72f,
            stiffness = omega * omega,
            visibilityThreshold = IntOffset.VisibilityThreshold,
        )
    }

    /** Доля ширины, после которой отпущенная плашка уходит. */
    const val NotificationDismissFraction: Float = 0.32f

    /** Бросок быстрее этого уводит плашку даже с короткого хода (по направлению броска). */
    const val NotificationFlingVelocityDpPerSec: Float = 1000f

    /** Каскад содержимого (§5.3): сдвиг на элемент и предел очереди. */
    const val StaggerMillis: Int = 24
    const val StaggerMaxItems: Int = 6

    /** Когда содержимое начинает проявляться относительно старта оболочки (§5.3, кадр 50–100 мс). */
    const val ContentRevealDelayMillis: Int = 60

    // ---- Поле с пределом длины (designbookmark «Letter Limit», shared/tokens.css) -------
    // Референс задаёт пружину парой «жёсткость k, затухание c» при массе 1 и считает её методом
    // Эйлера; у Compose та же пружина задаётся как stiffness = k, dampingRatio = c / (2·√k).
    // При «Отключить анимации» референс делает затухание критическим — [reduced] делает то же.

    /** Толчок счётчика и кнопки (--spring-pop 520/16, ζ≈0.35): заметный перелёт. */
    fun <T> limitPop(reduced: Boolean = false): SpringSpec<T> = referenceSpring(520f, 16f, reduced)

    /** Заполнение кольца (--spring-settle 280/22, ζ≈0.66): один небольшой перелёт. */
    fun <T> limitSettle(reduced: Boolean = false): SpringSpec<T> = referenceSpring(280f, 22f, reduced)

    /** «Мотание головой» на отклонённой букве (700/12, ζ≈0.23): несколько быстрых качаний. */
    fun <T> limitShake(reduced: Boolean = false): SpringSpec<T> = referenceSpring(700f, 12f, reduced)

    // ---- mininotif (designbookmark «Morph island», shared/tokens.css) -----------------
    // Ширина жёстче высоты: каждое изменение сначала уходит вбок и только потом оседает по вертикали.

    /** Морфинг ширины плашки (--island-w 380/24, ζ≈0.62). */
    fun <T> islandWidth(reduced: Boolean = false): SpringSpec<T> = referenceSpring(380f, 24f, reduced)

    /** Морфинг высоты при росте (--island-h 300/22, ζ≈0.64): ложится чуть позже ширины. */
    fun <T> islandHeight(reduced: Boolean = false): SpringSpec<T> = referenceSpring(300f, 22f, reduced)

    /** Высота при сжатии: референс делает пружину в 1.3 раза жёстче (300·1.3, то же затухание 22). */
    fun <T> islandHeightShrink(reduced: Boolean = false): SpringSpec<T> = referenceSpring(390f, 22f, reduced)

    /**
     * Уход острова в камеру: без перелёта. С перелётом ширина на пути от карточки к вырезу проскакивает
     * ноль, и вместо камеры кружок возникает заново.
     */
    fun <T> islandSink(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 420f)

    /** Нажатие на плашку (island.js: S(1, 520, 18)). */
    fun <T> islandPress(reduced: Boolean = false): SpringSpec<T> = referenceSpring(520f, 18f, reduced)

    /** Максимальный радиус углов плашки, dp (--island-radius 32). */
    val IslandRadius = 32.dp

    // ---- Springy input (designbookmark «Springy input», shared/tokens.css и input.js) ------

    /** Каретка едет к новой позиции и вытягивается по скорости (--input-caret 700/32, ζ≈0.60). */
    fun <T> inputCaret(reduced: Boolean = false): SpringSpec<T> = referenceSpring(700f, 32f, reduced)

    /** Морфинг рамки поля при фокусе (--input-morph 300/20, ζ≈0.58). */
    fun <T> inputMorph(reduced: Boolean = false): SpringSpec<T> = referenceSpring(300f, 20f, reduced)

    /** Всплытие подписи над текстом (input.js: S(0, 420, 26), ζ≈0.63). */
    fun <T> inputLabel(reduced: Boolean = false): SpringSpec<T> = referenceSpring(420f, 26f, reduced)

    /** Встряска поля при ошибке (input.js: S(0, 700, 10), ζ≈0.19): несколько быстрых качаний. */
    fun <T> inputShake(reduced: Boolean = false): SpringSpec<T> = referenceSpring(700f, 10f, reduced)

    private fun <T> referenceSpring(stiffness: Float, damping: Float, reduced: Boolean): SpringSpec<T> =
        spring(dampingRatio = if (reduced) 1f else damping / (2f * sqrt(stiffness)), stiffness = stiffness)

    /** Жёсткость пружины по периоду спеки: `k = (2π / T)²` при массе 1. */
    fun stiffnessForPeriod(periodMillis: Int): Float {
        val omega = (2.0 * Math.PI / (periodMillis / 1000.0))
        return (omega * omega).toFloat()
    }

    // ---- Новый дизайн (`ui/design`): пружины в манере iOS, пара (ζ, период в мс) ------

    /** Пружина нового дизайна на месте прежней; null — стоит прежний вид, и остаётся исходное число. */
    private fun <T> next(dampingRatio: Float, periodMillis: Int, visibilityThreshold: T? = null): SpringSpec<T>? =
        if (isNext) spring(dampingRatio, stiffnessForPeriod(periodMillis), visibilityThreshold) else null

    /** Палец лёг на элемент. */
    fun <T> touchDown(): SpringSpec<T> = specSpring(1.00f, 120)

    /** Палец убран: один ясный перелёт, тап читается как толчок. */
    fun <T> touchUp(): SpringSpec<T> = specSpring(0.50f, 380)

    /** Значок внутри нажатого элемента подпрыгивает сам, живее самой кнопки. */
    fun <T> symbolPop(): SpringSpec<T> = specSpring(0.38f, 430)

    /** Подсветки и бегунки едут с места на место. */
    fun <T> glide(): SpringSpec<T> = specSpring(0.74f, 400)

    /** Пейзаж за приложением: тяжёлый, идёт следом с опозданием. */
    fun <T> camera(): SpringSpec<T> = specSpring(0.95f, 900)

    private fun <T> specSpring(dampingRatio: Float, periodMillis: Int): SpringSpec<T> =
        spring(dampingRatio = dampingRatio, stiffness = stiffnessForPeriod(periodMillis))

    // ---- Длительности для оптики (закон 2: свет — короткие кривые) ---------------

    const val DurationFastMillis: Int = 160
    const val DurationStandardMillis: Int = 220
    const val DurationEmphasizedMillis: Int = 300

    /** Прозрачность и цвет — короткие кривые (см. длительности выше). */
    fun <T> tweenFast(): FiniteAnimationSpec<T> = tween(DurationFastMillis)
    fun <T> tweenStandard(delayMillis: Int = 0): FiniteAnimationSpec<T> =
        tween(DurationStandardMillis, delayMillis = delayMillis)
    fun <T> tweenEmphasized(): FiniteAnimationSpec<T> = tween(DurationEmphasizedMillis)

    /** Появление/уход с кривыми спеки [EaseEnter] / [EaseExit]. */
    fun <T> easeEnter(durationMillis: Int = EaseEnterMillis, delayMillis: Int = 0): FiniteAnimationSpec<T> =
        tween(durationMillis, delayMillis = delayMillis, easing = EaseEnter)
    fun <T> easeExit(durationMillis: Int = EaseExitMillis): FiniteAnimationSpec<T> =
        tween(durationMillis, easing = EaseExit)

    /** Половина цикла «дыхания» заготовки текста на время загрузки. */
    fun <T> skeletonPulse(): androidx.compose.animation.core.TweenSpec<T> =
        tween(durationMillis = 900, easing = FastOutSlowInEasing)

    /** Переход, который ведёт палец (свайп «назад»): кривая должна быть линейной. */
    fun <T> gestureLinear(durationMillis: Int): FiniteAnimationSpec<T> =
        tween(durationMillis, easing = LinearEasing)

    // ---- Типизированные удобные алиасы (частые случаи) -----------------------

    private val standardFloatClassic: SpringSpec<Float> = spring(dampingRatio = 0.825f, stiffness = 130.5f)
    val standardFloat: SpringSpec<Float> get() = next(.84f, 460) ?: standardFloatClassic
    private val pressFloatClassic: SpringSpec<Float> = spring(dampingRatio = 0.60f, stiffness = 987f)
    val pressFloat: SpringSpec<Float> get() = next(.50f, 380) ?: pressFloatClassic
    private val menuPopFloatClassic: SpringSpec<Float> = spring(dampingRatio = 0.72f, stiffness = 503.6f)
    val menuPopFloat: SpringSpec<Float> get() = next(.70f, 360) ?: menuPopFloatClassic

    /** Пружина для `boundsTransform` shared-element переходов (карточка/иконка → окно). */
    private val heroBoundsClassic: SpringSpec<Rect> = heroCard()
    val heroBounds: SpringSpec<Rect> get() = next(.84f, 460) ?: heroBoundsClassic
    private val sheetBoundsClassic: SpringSpec<Rect> = spring(dampingRatio = 0.86f, stiffness = 380f)
    val sheetBounds: SpringSpec<Rect> get() = next(.84f, 460) ?: sheetBoundsClassic

    private val standardOffsetClassic: SpringSpec<IntOffset> =
        spring(dampingRatio = 0.825f, stiffness = 130.5f, visibilityThreshold = IntOffset.VisibilityThreshold)
    val standardOffset: SpringSpec<IntOffset> get() = next(.84f, 460, IntOffset.VisibilityThreshold) ?: standardOffsetClassic
    private val sheetOffsetClassic: SpringSpec<IntOffset> =
        spring(dampingRatio = 0.86f, stiffness = 380f, visibilityThreshold = IntOffset.VisibilityThreshold)
    val sheetOffset: SpringSpec<IntOffset> get() = next(.84f, 460, IntOffset.VisibilityThreshold) ?: sheetOffsetClassic
    private val dismissOffsetClassic: SpringSpec<IntOffset> =
        spring(dampingRatio = 1.0f, stiffness = 700f, visibilityThreshold = IntOffset.VisibilityThreshold)
    val dismissOffset: SpringSpec<IntOffset> get() = next(1f, 320, IntOffset.VisibilityThreshold) ?: dismissOffsetClassic

    val standardDp: SpringSpec<Dp> =
        spring(dampingRatio = 0.825f, stiffness = 130.5f, visibilityThreshold = Dp.VisibilityThreshold)
    val barRevealDp: SpringSpec<Dp> =
        spring(dampingRatio = 0.9f, stiffness = 500f, visibilityThreshold = Dp.VisibilityThreshold)

    // ---- Tween-таймингы, где пружина не нужна --------------------------------

    /** Scrim/диалог: строго синхронный fade со входом контента (§10, §3.2). */
    const val ScrimFadeMillis: Int = 250

    /** Уход скрима: ≈65% входа (закон 5) — фон возвращается, не дожидаясь, пока уедет шторка. */
    const val ScrimExitMillis: Int = 160

    /** Каскад появления пунктов меню (§5.1): delay = index * этого. */
    const val MenuItemCascadeStaggerMillis: Int = 30

    /**
     * «Лесенка» круглых кнопок под карточкой (контекстное меню по удержанию): шаг между кнопками.
     * Крупнее [MenuItemCascadeStaggerMillis] — кнопки большие и разнесены по ширине, при 30 мс
     * каскад сливается в одно движение; 60 мс читается как «одна за другой», но ряд собирается
     * меньше чем за четверть секунды.
     */
    const val CardActionStaggerMillis: Int = 60

    /**
     * Фон под всплывающей поверхностью — затемнение и размытие главной одной кривой. Мягкий
     * ease-in-out, а не `EaseEnter`/`EaseExit`: у тех почти весь ход в первых кадрах, и на полный
     * экран это читается как вспышка. Уход короче входа (закон 5), но не обрывом.
     */
    const val BackdropExitMillis: Int = 220
    fun <T> backdropEnter(): FiniteAnimationSpec<T> = tween(ScrimFadeMillis, easing = FastOutSlowInEasing)
    fun <T> backdropExit(): FiniteAnimationSpec<T> = tween(BackdropExitMillis, easing = FastOutSlowInEasing)

    fun <T> dialogExit(): FiniteAnimationSpec<T> = tween(150)
    fun <T> scrimFade(): FiniteAnimationSpec<T> = tween(ScrimFadeMillis)

    // ---- Математика движения (§2.3–§2.7) -------------------------------------

    /**
     * Время устаканивания пружины (§2.3): `t_settle ≈ 4.6 / (dampingRatio · ωn)`, ωn = √(stiffness/mass).
     * Возвращает секунды. Полезно, чтобы дождаться конца первой анимации в цепочке,
     * а не гадать таймером (сценарии 2, 6).
     */
    fun settleTimeSeconds(stiffness: Float, dampingRatio: Float, mass: Float = 1f): Float {
        val omegaN = sqrt(stiffness / mass)
        return 4.6f / (dampingRatio * omegaN)
    }

    fun settleTimeMillis(stiffness: Float, dampingRatio: Float, mass: Float = 1f): Long =
        (settleTimeSeconds(stiffness, dampingRatio, mass) * 1000f).toLong()

    /** Константа Apple для rubber-band сопротивления (§2.4). */
    const val RubberBandConstant: Float = 0.55f

    /**
     * Rubber-band оверскролл (§2.4, исправленная асимптотическая формула):
     * `b(x,d,c) = (x·d·c) / (d + c·x)`. Значение никогда не достигает `d`.
     *
     * @param x дистанция протяжки за границу (px)
     * @param viewport размер вьюпорта `d`, к которому асимптотически стремится эффект (px).
     *   Для компонента (не всего экрана) бери 150–200dp в px — эффект ощущается «тугим».
     * @param c константа Apple, дефолт 0.55
     */
    fun rubberBand(x: Float, viewport: Float, c: Float = RubberBandConstant): Float {
        if (viewport <= 0f) return 0f
        return (x * viewport * c) / (viewport + c * x)
    }

    /** Apple deceleration rates для fling (§2.5), доля скорости за миллисекунду. */
    const val DecelerationNormal: Float = 0.998f
    const val DecelerationFast: Float = 0.990f

    /**
     * Финальная точка остановки инерционного списка (§2.5): `X_final = x0 − v0 / ln(δ)`.
     * @param v0 скорость в момент отпускания (px/ms), @param delta decelerationRate.
     */
    fun flingFinalPosition(x0: Float, v0: Float, delta: Float = DecelerationNormal): Float =
        x0 - v0 / ln(delta)

    /**
     * Порог принудительного дисмисса шторки/окна (§2.7):
     * `willDismiss = offset > 0.5·size OR |velocity| > vThreshold`.
     * Рекомендованный старт vThreshold ≈ 800 dp/с.
     */
    const val DismissVelocityThresholdDpPerSec: Float = 800f

    fun willDismiss(
        offset: Float,
        containerSize: Float,
        velocity: Float,
        offsetFraction: Float = 0.5f,
        velocityThreshold: Float = DismissVelocityThresholdDpPerSec,
    ): Boolean = offset > offsetFraction * containerSize || kotlin.math.abs(velocity) > velocityThreshold
}

/** Синоним для читаемости на call-site: `MotionSpec.standard()` эквивалент `MotionTokens.standard()`. */
typealias MotionSpec = MotionTokens
