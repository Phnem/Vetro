package com.example.myapplication.ui.redesign

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.ui.shared.theme.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Мягкая поверхность группы: заливка, блик по краю и тень только в светлой теме. */
fun Modifier.softSurface(isDark: Boolean, shape: Shape = Redesign.CardShape): Modifier = this
    .shadow(
        elevation = if (isDark) 0.dp else 6.dp,
        shape = shape,
        ambientColor = Color.Black.copy(alpha = 0.06f),
        spotColor = Color.Black.copy(alpha = 0.10f),
    )
    .clip(shape)
    .background(Redesign.surface(isDark))
    .border(1.dp, Redesign.edge(isDark), shape)

/**
 * Отклик на палец: вниз — быстро и без отскока, обратно — живой пружиной. Масштаб читается в слое,
 * поэтому нажатие не пересобирает содержимое. При отключённых анимациях вместо сжатия гаснет свет.
 */
fun Modifier.tactile(
    pressedScale: Float = 0.96f,
    enabled: Boolean = true,
    onClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduced = rememberReducedMotion()
    val amount = animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = if (pressed) MotionTokens.springPressIn() else MotionTokens.press(),
        label = "tactile",
    )
    graphicsLayer {
        if (reduced) {
            alpha = 1f - 0.25f * amount.value.coerceIn(0f, 1f)
        } else {
            val scale = 1f - (1f - pressedScale) * amount.value
            scaleX = scale
            scaleY = scale
        }
    }.combinedClickable(
        interactionSource = interaction,
        indication = null,
        enabled = enabled,
        role = Role.Button,
        onClickLabel = onClickLabel,
        onLongClick = onLongClick,
        onClick = onClick,
    )
}

/**
 * Появление блока при первом открытии экрана: лесенкой по [index]. Возврат на экран и поворот его
 * не повторяют (признак сохраняется), иначе он спорил бы с переходом карточки обратно в список.
 */
fun Modifier.revealOnce(index: Int): Modifier = composed {
    var done by rememberSaveable { mutableStateOf(false) }
    val reduced = rememberReducedMotion()
    if (done) return@composed Modifier
    val light = remember { Animatable(0f) }
    val shift = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        val order = index.coerceIn(0, MotionTokens.StaggerMaxItems)
        if (!reduced) delay(MotionTokens.ContentRevealDelayMillis + order * MotionTokens.StaggerMillis.toLong())
        val fade = launch { light.animateTo(1f, MotionTokens.easeEnter(MotionTokens.DurationStandardMillis)) }
        if (!reduced) shift.animateTo(0f, MotionTokens.springObject())
        fade.join()
        done = true
    }
    graphicsLayer {
        alpha = light.value
        translationY = if (reduced) 0f else shift.value * 18.dp.toPx()
    }
}

/** Остаток горизонтального жеста остаётся в ряду: иначе конец прокрутки листал бы страницы или закрывал экран. */
@Composable
fun rememberRowSwipeGuard(canScroll: () -> Boolean): NestedScrollConnection = remember {
    object : NestedScrollConnection {
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
            if (canScroll()) Offset(available.x, 0f) else Offset.Zero

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
            if (canScroll()) Velocity(available.x, 0f) else Velocity.Zero
    }
}

@Composable
fun rememberRowSwipeGuard(state: ScrollState): NestedScrollConnection = rememberRowSwipeGuard { state.maxValue > 0 }

/** Ряд прокручивается от края до края экрана, хотя лежит в колонке с полем [inset]. */
fun Modifier.bleedHorizontally(inset: Dp): Modifier = layout { measurable, constraints ->
    val extra = inset.roundToPx()
    val width = constraints.maxWidth + extra * 2
    val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
}

/** Компактная подпись-пилюля: тип, число серий, статус. Не нажимается. */
@Composable
fun SoftPill(
    text: String,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    icon: Painter? = null,
    fill: Color = Redesign.inset(isDark),
    content: Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f),
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(fill)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(13.dp))
        Text(
            text = text,
            color = content,
            fontFamily = SnProFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Заголовок раздела; счётчик прижат к правому краю, как у полки «Избранное». */
@Composable
fun SoftSectionTitle(text: String, modifier: Modifier = Modifier, count: Int? = null) {
    Row(
        modifier.fillMaxWidth().semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onBackground,
            fontFamily = SnProFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 21.sp,
            letterSpacing = (-0.2).sp,
        )
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = count.toString(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = SnProFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
            )
        }
    }
}

/** Круглое действие. [active] заливает круг фирменным оранжевым. */
@Composable
fun CircleAction(
    icon: Painter,
    contentDescription: String,
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = Redesign.ActionSize,
    active: Boolean = false,
) {
    val fill by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primary else Redesign.inset(isDark),
        animationSpec = MotionTokens.springSurface(),
        label = "circleActionFill",
    )
    val tint by animateColorAsState(
        targetValue = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
        animationSpec = MotionTokens.springSurface(),
        label = "circleActionTint",
    )
    Box(
        modifier = modifier
            .size(size)
            .tactile(pressedScale = 0.90f, onClick = onClick)
            .clip(CircleShape)
            .background(fill)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.43f))
    }
}

/** Полоса прогресса: доля читается в отрисовке. */
@Composable
fun SoftProgress(fraction: Float, isDark: Boolean, color: Color, modifier: Modifier = Modifier, height: Dp = 5.dp) {
    val shown = animateFloatAsState(fraction.coerceIn(0f, 1f), MotionTokens.standard(), label = "softProgress")
    val track = Redesign.track(isDark)
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(CircleShape)
            .drawBehind {
                drawRect(track)
                val width = size.width * shown.value.coerceIn(0f, 1f)
                if (width > 0f) {
                    drawRoundRect(
                        color = color,
                        size = size.copy(width = width.coerceAtLeast(size.height)),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
                    )
                }
            },
    )
}

/**
 * Растворение арта в листе под ним: к верхнему краю листа цвет уже сплошной, поэтому ни кромки, ни
 * начала затемнения не видно. [covered] — нижняя часть арта, на которую лист уже заехал.
 */
@Composable
fun BoxScope.HeroFade(tone: Color, covered: Dp) {
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
        Box(
            Modifier.fillMaxWidth().height(190.dp).background(
                remember(tone) {
                    Brush.verticalGradient(
                        0f to tone.copy(alpha = 0f),
                        0.25f to tone.copy(alpha = 0.10f),
                        0.50f to tone.copy(alpha = 0.42f),
                        0.75f to tone.copy(alpha = 0.82f),
                        1f to tone,
                    )
                },
            ),
        )
        Box(Modifier.fillMaxWidth().height(covered).background(tone))
    }
}
