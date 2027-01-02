package com.example.myapplication.ui.shared.components

import com.example.myapplication.ui.design.orNext
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.design.nextColors
import com.example.myapplication.ui.shared.theme.LightPalette
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.example.myapplication.ui.shared.back.rememberExteraSheetBack
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.example.myapplication.ui.shared.theme.IosDesign
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.OverlayThemeTokens
import com.example.myapplication.ui.shared.theme.SheetStyle
import com.example.myapplication.ui.shared.theme.sheetFloatingMargin
import com.example.myapplication.ui.shared.theme.sheetPanelShape
import com.example.myapplication.ui.shared.theme.SquircleCornerShape
import com.example.myapplication.ui.shared.theme.SquircleShape
import com.example.myapplication.ui.shared.theme.iosSheetContainer
import kotlinx.coroutines.launch

/**
 * iOS 26 bottom sheet со всей физикой из гайдбука (глава 2):
 *  • фон: затемнение 0→0.35–0.6 градиентом (темнее к верху), на всю ширину без боковых полей;
 *    «вдавливание» (scale + скругление) включается только если [backgroundScaleTarget] < 1;
 *  • grab-индикатор 36×5 поверх контента;
 *  • пружина появления [MotionTokens.sheetPresent]; drag-to-dismiss по скорости/смещению (§2.6);
 *  • принудительный дисмисс [MotionTokens.sheetDismissForced] (критическое затухание, без отскока).
 *
 * Это **scaffold**: [content] — экран под шторкой (он масштабируется/затемняется), [sheetContent] —
 * содержимое шторки (заполняет панель; grab-индикатор рисуется поверх него, поэтому для списков
 * добавляй верхний отступ ~[GrabberReservedTop], а полноэкранный контент вроде картинки может
 * уходить под grab-индикатор).
 *
 * @param sheetHeightFraction доля высоты экрана; `null` — панель по высоте контента (medium-детент).
 * @param sheetContainerColor фон панели; `Color.Transparent` если контент рисует свой фон (Details).
 *
 * Панель поднимается над клавиатурой (инсет `ime`), так что поля ввода внутри шторки не оказываются
 * под ней; прокручиваемое содержимое шторки при этом само сжимается по высоте.
 */
@Composable
fun IosSheetScaffold(
    sheetVisible: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    sheetHeightFraction: Float? = 0.92f,
    cornerRadius: Dp = IosDesign.SheetCorner,
    scrimMaxAlpha: Float? = null,
    // null — обычный фон на всю ширину, в Extera — вдавливание.
    backgroundScaleTarget: Float? = null,
    dragToDismiss: Boolean = true,
    showGrabber: Boolean = true,
    sheetContainerColor: Color? = null,
    // Фон экрана под шторкой для режима extera: им закрашиваются поля по бокам вдавленного
    // контента (тем же градиентом и в том же масштабе, чтобы шва не было). По умолчанию —
    // общий градиент экранов приложения.
    backdropBrush: Brush? = null,
    // Already-recorded page background, excluding glass controls that sample this same layer.
    // Reusing it avoids recording the entire screen (including its backdrop consumers) again.
    edgeContentLayer: GraphicsLayer? = null,
    content: @Composable () -> Unit,
    sheetContent: @Composable () -> Unit,
) {
    val isDark = isAppInDarkTheme()
    com.example.myapplication.ui.shared.SheetGateEffect(sheetVisible)
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    var dragPx by remember { mutableFloatStateOf(0f) }
    var measuredPanelPx by remember { mutableFloatStateOf(0f) }

    // Режим «назад как в extera» (dev-флаг): null, пока выключен — тогда ниже ничего не меняется.
    // Пока внутри шторки открыт подраздел, «закрыть» относится к нему: жест «назад» достаётся
    // обработчику самого содержимого, а свайп вниз и тап по фону возвращают на шаг раньше.
    val stepBack = remember { SheetStepBack() }
    val sheetBack = rememberExteraSheetBack(enabled = sheetVisible && stepBack.onBack == null, onDismiss = onDismiss)

    // Содержимое дотянуто до верха и палец идёт вниз — едет шторка (см. SheetPullConnection), закрытие по тем же порогам, что у ручки.
    val requestDismiss by androidx.compose.runtime.rememberUpdatedState {
        val back = stepBack.onBack
        if (back == null) {
            onDismiss()
        } else {
            back()
            scope.launch {
                androidx.compose.animation.core.animate(
                    initialValue = dragPx,
                    targetValue = 0f,
                    animationSpec = MotionTokens.sheetPresent(),
                ) { v, _ -> dragPx = v }
            }
        }
    }
    val contentPull = remember {
        SheetPullConnection(
            offset = { dragPx },
            setOffset = { dragPx = it.coerceAtLeast(0f) },
            onRelease = { velocity ->
                val dismiss = MotionTokens.willDismiss(
                    offset = dragPx,
                    containerSize = measuredPanelPx.coerceAtLeast(1f),
                    velocity = velocity / density.density,
                )
                if (dismiss) {
                    requestDismiss()
                } else {
                    scope.launch {
                        androidx.compose.animation.core.animate(
                            initialValue = dragPx,
                            targetValue = 0f,
                            animationSpec = MotionTokens.sheetPresent(),
                        ) { v, _ -> dragPx = v }
                    }
                }
            },
        )
    }
    val extera = sheetBack != null

    LaunchedEffect(sheetVisible) {
        if (sheetVisible) {
            dragPx = 0f
            progress.animateTo(1f, MotionTokens.sheetPresent())
        } else {
            progress.animateTo(0f, MotionTokens.sheetDismissForced())
            dragPx = 0f
        }
    }

    // По умолчанию в Extera фон вдавливается (сжатие + скругление + скрим), а за ним —
    // градиент экрана или продолжение его краёв. Явный масштаб переопределяет глубину.
    val bgScaleTarget = backgroundScaleTarget ?: if (extera) EXTERA_BACKGROUND_SCALE else 1f
    val recessed = bgScaleTarget < 1f
    val edgeLayer = edgeContentLayer
    // Боковой «провал» за вдавленным экраном — нужен, только пока фон реально уменьшается. Сверху
    // контент остаётся edge-to-edge (под status bar / вырез камеры) — иначе появляется чёрная
    // полоса в строке состояния.
    // Провал за вдавленным экраном — того же чёрного, что и фон приложения (в «Разработчике» его оттенок меняется).
    val recessColor = if (com.example.myapplication.ui.shared.theme.isAppInDarkTheme()) {
        com.example.myapplication.ui.shared.theme.DarkBackground
    } else {
        Color.Black
    }
    Box(
        modifier = modifier.fillMaxSize().drawBehind {
            if (recessed && !extera && progress.value > 0.001f) drawRect(recessColor)
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val screenPx = with(density) { maxHeight.toPx() }
            // Прогресс шторки читается только в фазах слоя и отрисовки: раньше он считался прямо
            // в композиции, и каждый кадр анимации/драга пересобирал весь экран под шторкой.
            fun panelHeightPx(): Float = if (measuredPanelPx > 0f) measuredPanelPx
                else screenPx * (sheetHeightFraction ?: 0.9f)
            fun eff(): Float {
                val panelHeightPx = panelHeightPx()
                val dragFraction =
                    if (panelHeightPx > 0f) (dragPx / panelHeightPx).coerceIn(0f, 1f) else 0f
                return (progress.value * (1f - dragFraction)).coerceIn(0f, 1f)
            }
            val sheetShown by remember { derivedStateOf { progress.value > 0.001f } }
            val scrim = (scrimMaxAlpha ?: OverlayThemeTokens.scrimAlpha(isDark)) * SheetStyle.scrimFactor

            // Режим extera: поля вокруг вдавленного фона — тот же градиент экрана, сжатый вместе с
            // контентом (строка в строку, поэтому шва нет), а полоса под ним — нижний цвет градиента.
            if (extera && edgeLayer == null) {
                val marginBrush = backdropBrush ?: remember(isDark, nextColors) { IosDesign.screenGradient(isDark) }
                val marginBottom = IosDesign.groupedBackground(isDark)
                Box(
                    Modifier.fillMaxSize().drawBehind {
                        val e = eff()
                        if (e > 0.001f) {
                            val s = lerp(1f, bgScaleTarget, e * (1f - 0.5f * (sheetBack?.pull ?: 0f)))
                            scale(s, s, pivot = Offset(size.width / 2f, 0f)) {
                                drawRect(
                                    brush = marginBrush,
                                    topLeft = Offset(-size.width, 0f),
                                    size = Size(size.width * 3f, size.height),
                                )
                                drawRect(
                                    color = marginBottom,
                                    topLeft = Offset(-size.width, size.height),
                                    size = Size(size.width * 3f, size.height),
                                )
                            }
                        }
                    },
                )
            }

            // --- Фон: scale от верхнего края, скругление только снизу ---
            val backgroundContent: @Composable () -> Unit = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (!recessed) return@graphicsLayer
                            // Пока шторку тянет жест «назад», фон отпускает вдавливание вместе с ней.
                            val eff = eff() * (1f - 0.5f * (sheetBack?.pull ?: 0f))
                            val s = lerp(1f, bgScaleTarget, eff)
                            scaleX = s
                            scaleY = s
                            transformOrigin = TransformOrigin(0.5f, 0f)
                            clip = eff > 0.001f
                            // eff — значение пружины и может быть чуть ниже нуля; отрицательный радиус роняет RoundedCornerShape.
                            val bottomR = (cornerRadius * eff).coerceAtLeast(0.dp)
                            // RoundedCornerShape: squircle-путь не кэшируется Skia (маска клипа на CPU каждый кадр).
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(
                                topStart = 0.dp,
                                topEnd = 0.dp,
                                bottomEnd = bottomR,
                                bottomStart = bottomR,
                            )
                        }
                        // iOS затемняет фон по-разному: тёмная тема — сильно, светлая — деликатно.
                        // К верху скрим плотнее: экран «уходит вглубь» от шторки, а не гаснет равномерно.
                        .drawWithContent {
                            drawContent()
                            val eff = eff()
                            // В режиме extera скрим рисуется отдельным слоем ниже, на весь экран.
                            if (eff > 0f && !extera) {
                                drawRect(
                                    Brush.verticalGradient(
                                        0f to Color.Black.copy(alpha = (scrim * 1.2f).coerceAtMost(1f) * eff),
                                        1f to Color.Black.copy(alpha = scrim * 0.8f * eff),
                                    ),
                                )
                            }
                        },
                ) {
                    content()
                }
            }
            if (edgeLayer != null) {
                Box(
                    Modifier.fillMaxSize().drawWithContent {
                        drawContent()
                        val e = eff() * (1f - 0.5f * (sheetBack?.pull ?: 0f))
                        if (extera && recessed && e > 0.001f) {
                            val s = lerp(1f, bgScaleTarget, e)
                            drawRecessedContentMargins(edgeLayer, s, cornerRadius.toPx() * e * s)
                        }
                    }
                ) { backgroundContent() }
            } else {
                // Preserve the original hierarchy above the home/workspace glass backdrops.
                backgroundContent()
            }

            // Режим extera: скрим на весь экран, включая поля по бокам вдавленного фона.
            if (extera) {
                Box(
                    Modifier.fillMaxSize().drawBehind {
                        val eff = eff()
                        if (eff > 0f) {
                            drawRect(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = (scrim * 1.2f).coerceAtMost(1f) * eff),
                                    1f to Color.Black.copy(alpha = scrim * 0.8f * eff),
                                ),
                            )
                        }
                    },
                )
            }

            // Слой-ловушка тапа по фону → закрыть.
            if (sheetShown) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { requestDismiss() },
                        ),
                )
            }

            // --- Панель шторки ---
            val panelShape = sheetPanelShape()
            val heightMod = if (sheetHeightFraction != null) {
                Modifier.fillMaxHeight(sheetHeightFraction)
            } else {
                Modifier.wrapContentHeight()
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .sheetFloatingMargin()
                    // Раньше всех размеров: панель встаёт на верх клавиатуры и сжимается, а не
                    // уходит под неё. Инсет при этом потребляется — navigationBarsPadding внутри
                    // шторки не добавит второй отступ поверх клавиатуры.
                    // Закрытая панель за клавиатурой не следит: шторки соседних страниц и самой главной
                    // переразмечались и перерисовывали свою страницу на каждом кадре её выезда.
                    .windowInsetsPadding(if (sheetVisible || sheetShown) WindowInsets.ime else NoInsets)
                    .fillMaxWidth()
                    .then(heightMod)
                    .heightIn(max = maxHeight * 0.94f)
                    .onSizeChanged { measuredPanelPx = it.height.toFloat() }
                    // Режим extera: поза жеста «назад» (сжатие, отрыв от края, скругление) — внешним
                    // слоем, поверх выезда панели ниже.
                    .then(
                        if (sheetBack != null) {
                            Modifier.graphicsLayer { sheetBack.applyTo(this) }
                        } else {
                            Modifier
                        },
                    )
                    // Смещение считаем от СВОЕЙ высоты слоя, а не от panelHeightPx: у панели по
                    // высоте контента (sheetHeightFraction = null) на первых кадрах measuredPanelPx
                    // ещё 0, и panelHeightPx подставляет догадку 0.9 экрана. Панель стартовала с
                    // чужого офсета и дёргалась, когда приезжала реальная высота.
                    .graphicsLayer {
                        val extra = SheetStyle.FloatExtraTravel.toPx()
                        translationY = (1f - progress.value) * (size.height + extra) + dragPx
                        // Закрытая панель остаётся в композиции и прячется только сдвигом на свою
                        // высоту. При возврате из «Недавних» первый кадр рисовался до того, как
                        // высота известна, и шторка (на главной — «Обновление») мелькала на экране.
                        // Закрытую не рисуем вовсе — это свойство слоя, структура не меняется.
                        alpha = if (progress.value > 0.001f) 1f else 0f
                    }
                    .then(if (dragToDismiss) Modifier.nestedScroll(contentPull) else Modifier)
                    // iOS-глубина шторки (окантовка+блик+градиент+тень) — единый рецепт для всех
                    // непрозрачных панелей. Для прозрачной (Details рисует свой hero) — только clip.
                    .then(
                        if (sheetContainerColor == Color.Transparent) {
                            Modifier.clip(panelShape)
                        } else {
                            Modifier.iosSheetContainer(
                                shape = panelShape,
                                isDark = isDark,
                                base = sheetContainerColor ?: IosDesign.sheetSurface(isDark),
                            )
                        }
                    ),
            ) {
                CompositionLocalProvider(
                    LocalSheetStepBack provides stepBack,
                    LocalSheetOnScreen provides (sheetVisible || sheetShown),
                ) {
                    NoOverscroll { sheetContent() }
                }

                if (showGrabber) {
                    val dragMod = if (dragToDismiss) {
                        Modifier.draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { delta ->
                                dragPx = (dragPx + delta).coerceAtLeast(0f)
                            },
                            onDragStopped = { velocity ->
                                val dismiss = MotionTokens.willDismiss(
                                    offset = dragPx,
                                    containerSize = panelHeightPx(),
                                    velocity = velocity / density.density,
                                )
                                if (dismiss) {
                                    requestDismiss()
                                } else {
                                    scope.launch {
                                        val start = dragPx
                                        androidx.compose.animation.core.animate(
                                            initialValue = start,
                                            targetValue = 0f,
                                            animationSpec = MotionTokens.sheetPresent(),
                                        ) { v, _ -> dragPx = v }
                                    }
                                }
                            },
                        )
                    } else Modifier
                    GrabberHandle(
                        isDark = isDark,
                        modifier = Modifier.align(Alignment.TopCenter).then(dragMod),
                    )
                }
            }
        }
    }
}

/** Куда шторка отдаёт «закрыть», пока внутри открыт подраздел. */
class SheetStepBack {
    var onBack by mutableStateOf<(() -> Unit)?>(null)
}

val LocalSheetStepBack = compositionLocalOf<SheetStepBack?> { null }

/**
 * Видно ли содержимое шторки. Закрытая панель остаётся в композиции (спрятана сдвигом), поэтому
 * бесконечная анимация внутри неё заставляла бы всё окно рисоваться каждый кадр. Любой такой цикл
 * в содержимом шторки должен останавливаться при false. Вне шторки — всегда true.
 */
val LocalSheetOnScreen = compositionLocalOf { true }

private val NoInsets = WindowInsets(0, 0, 0, 0)

/** Вызывается содержимым шторки: пока [enabled], все способы закрытия ведут в [onBack]. */
@Composable
fun SheetStepBackEffect(enabled: Boolean, onBack: () -> Unit) {
    val holder = LocalSheetStepBack.current ?: return
    val current by androidx.compose.runtime.rememberUpdatedState(onBack)
    androidx.compose.runtime.DisposableEffect(holder, enabled) {
        if (enabled) holder.onBack = { current() }
        onDispose { holder.onBack = null }
    }
}

/** Во сколько сжимается фон под шторкой в режиме extera (там же 0.85 у закрывающейся страницы). */
private const val EXTERA_BACKGROUND_SCALE = 0.93f

/** Высота, которую резервирует grab-индикатор сверху панели — отступ для списочного контента. */
val GrabberReservedTop: Dp = 22.dp

/**
 * Swipe-down-to-dismiss для «ручных» шторок (те, что рисуются через собственный AnimatedVisibility,
 * а не через [IosSheetScaffold]). Применяй [IosSheetSwipe.panelModifier] к панели (сдвигает её за
 * пальцем) и [IosSheetSwipe.handleModifier] к grab-индикатору. Дисмисс — по смещению >130dp или
 * скорости >900dp/с (§2.6/§2.7), иначе пружинит обратно.
 */
@Composable
fun rememberIosSheetSwipe(onDismiss: () -> Unit): IosSheetSwipe {
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val density = LocalDensity.current
    val currentOnDismiss by androidx.compose.runtime.rememberUpdatedState(onDismiss)
    val dragState = androidx.compose.foundation.gestures.rememberDraggableState { delta ->
        scope.launch { offset.snapTo((offset.value + delta).coerceAtLeast(0f)) }
    }
    val thresholdPx = with(density) { 130.dp.toPx() }
    fun release(velocityPx: Float) {
        if (offset.value > thresholdPx || velocityPx / density.density > 900f) {
            currentOnDismiss()
        } else {
            scope.launch { offset.animateTo(0f, MotionTokens.sheetPresent()) }
        }
    }
    // Потянул содержимое вниз, а оно уже в самом верху: вместо резинки едет вся шторка (и закрывается).
    val pull = remember {
        SheetPullConnection(
            offset = { offset.value },
            setOffset = { v -> scope.launch(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { offset.snapTo(v) } },
            onRelease = ::release,
        )
    }
    val panel = Modifier.graphicsLayer { translationY = offset.value }.nestedScroll(pull)
    val handle = Modifier.draggable(
        state = dragState,
        orientation = Orientation.Vertical,
        onDragStopped = { velocity -> release(velocity) },
    )
    return IosSheetSwipe(panel, handle)
}

class IosSheetSwipe(val panelModifier: Modifier, val handleModifier: Modifier)

/**
 * Передаёт шторке то, что содержимое не смогло прокрутить: когда список уже в самом верху и палец
 * тянет вниз, сдвигается панель, а на отпускании она закрывается или пружинит назад (те же пороги,
 * что у ручки). Работает только когда у содержимого нет собственного эффекта «резинки» — иначе он
 * забирает остаток раньше; поэтому шторки оборачивают содержимое в [NoOverscroll].
 */
internal class SheetPullConnection(
    private val offset: () -> Float,
    private val setOffset: (Float) -> Unit,
    private val onRelease: (velocityY: Float) -> Unit,
) : NestedScrollConnection {

    override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: NestedScrollSource): androidx.compose.ui.geometry.Offset {
        val current = offset()
        // Шторка уже оттянута, и палец идёт вверх: сначала возвращаем её на место, потом листаем.
        if (source != NestedScrollSource.UserInput || current <= 0f || available.y >= 0f) {
            return androidx.compose.ui.geometry.Offset.Zero
        }
        val next = (current + available.y).coerceAtLeast(0f)
        setOffset(next)
        return androidx.compose.ui.geometry.Offset(0f, next - current)
    }

    override fun onPostScroll(
        consumed: androidx.compose.ui.geometry.Offset,
        available: androidx.compose.ui.geometry.Offset,
        source: NestedScrollSource,
    ): androidx.compose.ui.geometry.Offset {
        if (source != NestedScrollSource.UserInput || available.y <= 0f) return androidx.compose.ui.geometry.Offset.Zero
        setOffset(offset() + available.y)
        return androidx.compose.ui.geometry.Offset(0f, available.y)
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (offset() <= 0f) return Velocity.Zero
        onRelease(available.y)
        return Velocity(0f, available.y)
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        // Резкий бросок вниз от самого верха списка закрывает шторку, как бросок за ручку.
        if (offset() <= 0f && available.y > 0f) onRelease(available.y)
        return Velocity.Zero
    }
}

/** Без «резинки» на краю прокрутки: внутри шторки остаток жеста должен дойти до самой шторки. */
@Composable
fun NoOverscroll(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalOverscrollFactory provides null) { content() }
}

/**
 * Прокручиваемое содержимое шторки заезжает под ручку: область прокрутки растёт вверх на
 * [GrabberReservedTop], и контент при прокрутке не режется ровной линией под ручкой, а уходит под
 * край шторки. Первым элементом внутри прокрутки нужен `Spacer(GrabberReservedTop)`, чтобы в покое
 * всё стояло на прежних местах; сама ручка рисуется выше ([GrabberHandle], zIndex 1).
 */
fun Modifier.extendUnderGrabber(): Modifier = layout { measurable, constraints ->
    val extra = GrabberReservedTop.roundToPx()
    val maxHeight = if (constraints.hasBoundedHeight) constraints.maxHeight + extra else constraints.maxHeight
    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = maxHeight))
    layout(placeable.width, (placeable.height - extra).coerceAtLeast(0)) { placeable.place(0, -extra) }
}

/** Системный grab-индикатор iOS: 36×5, `systemFill`, отступ 8 сверху (§2.3). */
@Composable
fun GrabberHandle(isDark: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            // Ручка лежит ПОВЕРХ прокручиваемого содержимого (см. [extendUnderGrabber]), а не на своей плашке.
            .zIndex(1f)
            .fillMaxWidth()
            .height(GrabberReservedTop),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            Modifier
                .padding(top = 8.dp)
                .size(width = 36.dp, height = 5.dp)
                .clip(SquircleShape(2.5.dp, smoothing = 0.3f))
                // iOS grabber ≈ tertiary fill: чуть плотнее, чем 0.22, иначе теряется на elevated-панели.
                .background((if (isDark) Color.White else Color.Black).orNext(isDark) { ink }.copy(alpha = 0.28f)),
        )
    }
}
