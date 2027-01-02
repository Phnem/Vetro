package com.example.myapplication.ui.home

import com.example.myapplication.utils.performHaptic
import com.example.myapplication.utils.Haptic
import kotlin.math.abs
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.Stable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import com.example.myapplication.ui.design.rememberFollower
import com.example.myapplication.ui.design.orNext
import com.example.myapplication.ui.design.isNext
import com.example.myapplication.ui.design.BrandOrange
import com.example.myapplication.ui.design.RoundedCornerShape
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.design.spacedBy
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.example.myapplication.ui.shared.FrostedMaterials
import com.example.myapplication.ui.shared.frostedGlass
import com.example.myapplication.ui.shared.PlacedCoordinates
import com.example.myapplication.ui.shared.trackPlacement
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.kyant.backdrop.Backdrop
import kotlin.math.roundToInt

/**
 * Один пункт капсульного дока. Подписи у него нет — см. kdoc [CapsuleGlassDock].
 *
 * Иконку рисует ВЫЗЫВАЮЩИЙ, а не док. Это не абстракция ради абстракции: у половины пунктов
 * иконка участвует в shared-element переходе в своё окно (`sharedBounds`/`sharedElement`), а
 * ключи и режимы пересчёта у каждого свои и живут там же, где объявлены области перехода.
 * Док, принимающий `ImageVector`, эти переходы молча терял — окна открывались без анимации.
 */
@Immutable
data class CapsuleDockItem(
    val contentDescription: String,
    val onClick: () -> Unit,
    /**
     * Координаты гнезда для того, что из него растёт (меню ТТМ). Границы считаются по нажатию, а
     * не пишутся на каждом кадре, пока док едет.
     */
    val anchor: PlacedCoordinates? = null,
    /** @param tint цвет содержимого: акцентный у подсвеченного пункта, приглушённый у остальных. */
    val icon: @Composable (tint: Color) -> Unit,
)

private val DOCK_HEIGHT get() = if (isNext) 64.dp else 58.dp

/**
 * Сколько места снизу занимает капсульный док.
 *
 * Отдельно от инсета прежнего дока: капсула ниже на 16dp, и если страницы продолжат резервировать
 * место под старую высоту, под каждой из них останется полоса пустоты — та самая, из-за которой
 * список настроек прокручивался заметно ниже последнего пункта.
 */
val CapsuleDockInset: Dp get() = DOCK_HEIGHT + 16.dp + 12.dp

/** Ширина гнезда. Из неё же считается ширина всей капсулы — см. kdoc [CapsuleGlassDock]. */
private val SLOT_WIDTH get() = if (isNext) 56.dp else 52.dp

/** Диаметр подсветки активного гнезда. */
private val SLOT_SIZE get() = if (isNext) 48.dp else 44.dp
private val DOCK_SIDE_PADDING get() = if (isNext) 8.dp else 6.dp

/**
 * Капсульный док из матового стекла.
 *
 * Отличий от прежнего дока три, и каждое — следствие правил дизайн-документа, а не вкуса.
 *
 * **Материал матовый, а не линзовый.** Прежний док построен на «жидком» стекле: размытие почти
 * нулевое, зато сильная линза — контент под ним увеличивается и читается насквозь. Здесь наоборот,
 * диффузия (см. `FrostedGlass.kt`): под доком едет список обложек, и размытие честно показывает,
 * что капсула лежит ПОВЕРХ него. Стеклу при этом нужна информация под собой — над сплошной
 * заливкой оно выродится в непрозрачный прямоугольник, поэтому док и живёт над списком.
 *
 * **Подписей нет.** Иконка с подписью под ней — это два уровня в высоте одного пункта; капсула
 * из-за этого вырастает и перестаёт быть капсулой. Роль пункта показывает подсветка, а не текст.
 *
 * **Подсветка одна и подвижная.** Не «у каждого пункта свой фон, у активного — ярче», а ровно
 * одна капсула, переезжающая между гнёздами пружиной: объект не телепортируется, а перемещается,
 * и по дороге видно, откуда и куда. Переезд идёт по координате (пространство → пружина), а
 * появление и цвет — коротким затуханием (свет → easing).
 *
 * Круглая кнопка справа от капсулы — отдельная поверхность того же материала. Она не пункт
 * навигации, а самостоятельное действие, и разделение форм читается быстрее любой подписи.
 *
 * **Ширина — по содержимому, а не по экрану.** Капсула ровно на свои гнёзда: плавающая панель тем
 * и отличается от полосы навигации, что не притворяется краем экрана. Растянутая во всю ширину,
 * она читается как приклеенная снизу панель, и запас пустоты внутри ничем не оправдан — по нему
 * нечего нажимать.
 *
 * @param selectedIndex какое гнездо подсвечено; `null` — ни одного. Классический док не
 *   соответствует постоянному разделу (его пункты открывают окна и оверлеи), поэтому подсветка
 *   отмечает последнее активированное гнездо — вызывающий решает, что считать активным.
 */
@Composable
fun CapsuleGlassDock(
    backdrop: Backdrop,
    items: List<CapsuleDockItem>,
    selectedIndex: Int?,
    trailingButton: CapsuleDockItem?,
    trailingActive: Boolean,
    modifier: Modifier = Modifier,
    /** Положение пейджера в гнёздах с дробью; null — подсветка стоит на [selectedIndex]. Только новый дизайн. */
    position: (() -> Float)? = null,
    /** Подсветку подняли пальцем и отпустили над гнездом. Только новый дизайн. */
    onDragSelect: ((Int) -> Unit)? = null,
) {
    if (items.isEmpty()) return
    val grip = remember { DockGrip() }
    val isDark = isAppInDarkTheme()
    val material = FrostedMaterials.dock()
    val dockShape = RoundedCornerShape(DOCK_HEIGHT / 2)
    val idleTint = (if (isDark) Color.White.copy(alpha = 0.72f) else Color(0xFF1C1C1E)).orNext(isDark) { inkSoft }
    val activeTint = BrandOrange.orNext(isDark) { ink }

    // Капсула и круглая кнопка стоят В ОДНУ СТРОКУ, как на референсе: это две поверхности
    // одного уровня, а не кнопка, висящая над доком. Ряд, а не наложение в Box, — тогда ширину
    // капсулы задаёт остаток строки и они не наезжают друг на друга ни на одном экране.
    val capsuleWidth = SLOT_WIDTH * items.size + DOCK_SIDE_PADDING * 2
    val highlightInset = (SLOT_WIDTH - SLOT_SIZE) / 2

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = spacedBy(TRAILING_GAP, Alignment.CenterHorizontally),
    ) {
        Box(
            modifier = Modifier
                .width(capsuleWidth)
                .height(DOCK_HEIGHT)
                .dockDrag(grip, items.size, selectedIndex, onDragSelect)
                .clip(dockShape)
                .frostedGlass(backdrop = backdrop, shape = dockShape, material = material),
        ) {
            if (selectedIndex != null && isNext) {
                GlideHighlight(grip, selectedIndex, position, isDark, Modifier.fillMaxSize())
            } else if (selectedIndex != null) {
                SlidingHighlight(
                    index = selectedIndex,
                    stride = SLOT_WIDTH,
                    leading = DOCK_SIDE_PADDING + highlightInset,
                    isDark = isDark,
                    modifier = Modifier.align(Alignment.CenterStart),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = DOCK_SIDE_PADDING),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { index, item ->
                    DockSlot(
                        item = item,
                        width = SLOT_WIDTH,
                        tint = if (index == selectedIndex) activeTint else idleTint,
                    )
                }
            }
        }

        if (trailingButton != null) {
            val trailingShape = CircleShape
            val interactionSource = remember { MutableInteractionSource() }
            val pressed by interactionSource.collectIsPressedAsState()
            val scale by animateFloatAsState(
                targetValue = if (pressed) 0.90f else 1f,
                animationSpec = MotionTokens.pressFloat,
                label = "dockTrailingPress",
            )
            Box(
                modifier = Modifier
                    // Ровно высота капсулы: два круга разного диаметра в одной строке читаются
                    // как ошибка вёрстки, а не как замысел.
                    .size(DOCK_HEIGHT)
                    .clip(trailingShape)
                    .frostedGlass(backdrop = backdrop, shape = trailingShape, material = material)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = trailingButton.onClick,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier.graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    trailingButton.icon(if (trailingActive) activeTint else idleTint)
                }
            }
        }
    }
}

/** Подсветка в руке: номер гнезда с дробью под пальцем, отрицательный — пока её никто не держит. */
@Stable
private class DockGrip {
    var held by mutableFloatStateOf(-1f)
    /** Где подсветка сейчас: поднять можно только её, а не пустое место дока. */
    var at = 0f
}

/** Новый дизайн: подсветку берут пальцем, ведут вдоль значков и отпускают на нужном. Тапы по гнёздам не трогает. */
@Composable
private fun Modifier.dockDrag(grip: DockGrip, count: Int, selected: Int?, onSelect: ((Int) -> Unit)?): Modifier {
    val current by rememberUpdatedState(selected)
    val choose by rememberUpdatedState(onSelect)
    val view = LocalView.current
    return pointerInput(grip, count) {
        fun place(x: Float) = ((x - DOCK_SIDE_PADDING.toPx()) / SLOT_WIDTH.toPx() - .5f).coerceIn(0f, count - 1f)
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!isNext || choose == null || current == null || abs(place(down.position.x) - grip.at) > .55f) return@awaitEachGesture
            val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() } ?: return@awaitEachGesture
            grip.held = place(start.position.x)
            var over = grip.held.roundToInt()
            val finished = horizontalDrag(start.id) { change ->
                grip.held = place(change.position.x)
                if (grip.held.roundToInt() != over) {
                    over = grip.held.roundToInt()
                    performHaptic(view, Haptic.Light)
                }
                change.consume()
            }
            grip.held = -1f
            if (finished && over != current) choose?.invoke(over)
        }
    }
}

/** Подсветка нового дизайна: висит на пружине за страницей, вытягивается со скоростью и приподнимается в руке. */
@Composable
private fun GlideHighlight(grip: DockGrip, index: Int, position: (() -> Float)?, isDark: Boolean, modifier: Modifier) {
    val pill = rememberFollower(MotionTokens.glide()) {
        if (grip.held >= 0f) grip.held else position?.invoke() ?: index.toFloat()
    }
    val lift = animateFloatAsState(if (grip.held >= 0f) 1f else 0f, MotionTokens.touchUp(), label = "dockPillLift")
    val fill = highlightFill(isDark).orNext(isDark) { active }
    Spacer(modifier.drawBehind {
        grip.at = pill.value
        val slot = SLOT_WIDTH.toPx()
        val rush = (abs(pill.velocity) * .03f).coerceAtMost(.4f)
        val w = slot * (1f + rush) + 8.dp.toPx() * lift.value
        val h = SLOT_SIZE.toPx() * (1f - rush * .3f) + 6.dp.toPx() * lift.value
        drawRoundRect(
            color = fill,
            topLeft = Offset(DOCK_SIDE_PADDING.toPx() + slot * (pill.value + .5f) - w / 2f, (size.height - h) / 2f),
            size = Size(w, h),
            cornerRadius = CornerRadius(h / 2f),
        )
    })
}

@Composable
private fun highlightFill(isDark: Boolean): Color = when {
    com.example.myapplication.ui.shared.LocalNewDesign.current -> BrandOrange.copy(alpha = if (isDark) 0.24f else 0.16f)
    isDark -> Color.White.copy(alpha = 0.16f)
    else -> Color.White.copy(alpha = 0.82f)
}

/** Зазор между капсулой и отдельным пузырьком справа. */
private val TRAILING_GAP = 10.dp

/**
 * Подсветка активного гнезда.
 *
 * Едет через `offset` (раскладкой), а не через `translationX` в `graphicsLayer`: узел лежит внутри
 * поверхности, которая сэмплит бэкдроп, и сдвиг слоем в этой кодовой базе роняет стекло в плоскую
 * заливку.
 */
@Composable
private fun SlidingHighlight(
    index: Int,
    stride: Dp,
    leading: Dp,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val targetX = leading + stride * index
    val animatedX by animateFloatAsState(
        targetValue = targetX.value,
        // Перемещение — пространство, значит пружина. Та же, что у раскрытия капсулы в доке
        // рабочей области: два дока не должны двигаться по-разному.
        animationSpec = MotionTokens.sheetPresent(),
        label = "dockHighlightX",
    )
    val density = androidx.compose.ui.platform.LocalDensity.current
    val fill = highlightFill(isDark)

    Box(
        modifier = modifier
            .offset { IntOffset(with(density) { animatedX.dp.toPx() }.roundToInt(), 0) }
            .size(SLOT_SIZE)
            .clip(CircleShape)
            .background(fill),
    )
}

@Composable
private fun DockSlot(
    item: CapsuleDockItem,
    width: Dp,
    tint: Color,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    // Нажатие сжимает, а не увеличивает: палец уже закрывает иконку, и рост из-под пальца
    // выглядит как промах. Пружина короткая и упругая.
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = MotionTokens.pressFloat,
        label = "dockSlotPress",
    )

    Box(
        modifier = Modifier
            .width(width)
            .height(SLOT_SIZE)
            .then(item.anchor?.let { Modifier.trackPlacement(it) } ?: Modifier)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = item.onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
            contentAlignment = Alignment.Center,
        ) {
            item.icon(tint)
        }
    }
}
