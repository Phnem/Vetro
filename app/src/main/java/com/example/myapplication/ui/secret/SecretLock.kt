package com.example.myapplication.ui.secret

import com.example.myapplication.ui.design.isNext
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.shared.theme.BrandOrange
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.StatusSuccess

/** Сторона квадрата, в координатах которого нарисован замок. */
private const val LOCK_UNITS = 160f
private const val RIPPLE_MILLIS = 720

/** Металл дужки, стекло корпуса и тень: у тёмной и светлой темы свои нейтрали палитры. */
private class LockColors(
    val shackle: List<Color>,
    val body: List<Color>,
    val rim: List<Color>,
    val sheen: Color,
    val shadow: Color,
) {
    companion object {
        fun of(dark: Boolean) = if (dark) {
            LockColors(
                shackle = listOf(Color(0xFFF9F9F9), Color(0xFFD6D6D6), Color(0xFFA7A7A7), Color(0xFF646464)),
                body = listOf(Color(0xFF3A3633), Color(0xFF221F1D), Color(0xFF131111)),
                rim = listOf(Color.White.copy(0.46f), Color.White.copy(0.12f), Color.White.copy(0.06f), Color.White.copy(0.22f)),
                sheen = Color.White.copy(alpha = 0.16f),
                shadow = Color.Black.copy(alpha = 0.55f),
            )
        } else {
            LockColors(
                shackle = listOf(Color(0xFFD6D6D6), Color(0xFFA7A7A7), Color(0xFF7C7C7C), Color(0xFF4C4C4C)),
                body = listOf(Color(0xFFFFFFFF), Color(0xFFF3ECE7), Color(0xFFDED3CB)),
                rim = listOf(Color.White, Color.Black.copy(0.08f), Color.Black.copy(0.12f), Color.Black.copy(0.20f)),
                sheen = Color.White.copy(alpha = 0.60f),
                shadow = Color.Black.copy(alpha = 0.18f),
            )
        }
    }
}

/**
 * Замок секретной папки. Пока палец на сканере ([touched]) или на самом замке, он сжат и подсвечен;
 * тап вызывает [onClick]. При [unlocked] поворачивается скважина, отщёлкивается дужка и расходится
 * волна, а оранжевый акцент становится зелёным «успехом».
 */
@Composable
internal fun SecretLock(
    touched: Boolean,
    unlocked: Boolean,
    dark: Boolean,
    enabled: Boolean,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = remember(dark, isNext) { LockColors.of(dark) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val held = pressed || touched
    val press = animateFloatAsState(
        targetValue = if (held) 0.92f else 1f,
        animationSpec = if (held) MotionTokens.springPressIn() else MotionTokens.springSnappy(),
        label = "secretLockPress",
    )
    val warmth = animateFloatAsState(
        targetValue = if (held) 1f else 0f,
        animationSpec = if (held) MotionTokens.springPressIn() else MotionTokens.easeEnter(),
        label = "secretLockWarmth",
    )
    // Механика с лёгким перелётом, свет — короткой кривой без него.
    val open = animateFloatAsState(
        targetValue = if (unlocked) 1f else 0f,
        animationSpec = MotionTokens.menuPop(),
        label = "secretLockOpen",
    )
    val wave = animateFloatAsState(
        targetValue = if (unlocked) 1f else 0f,
        animationSpec = MotionTokens.easeEnter(durationMillis = RIPPLE_MILLIS),
        label = "secretLockWave",
    )

    Canvas(
        modifier
            .size(220.dp)
            .graphicsLayer {
                scaleX = press.value
                scaleY = press.value
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .semantics { contentDescription = description },
    ) {
        val light = wave.value
        val warm = warmth.value.coerceIn(0f, 1f)
        val accent = lerp(BrandOrange, StatusSuccess, light)

        // Рассеянный свет за замком.
        val glowRadius = 92.dp.toPx() * (1f + 0.19f * light)
        drawCircle(
            brush = Brush.radialGradient(
                0f to accent.copy(alpha = 0.20f + 0.16f * light + 0.18f * warm),
                0.55f to accent.copy(alpha = 0.07f + 0.08f * light + 0.09f * warm),
                1f to Color.Transparent,
                center = center,
                radius = glowRadius,
            ),
            radius = glowRadius,
        )

        // Волна расходится один раз и гаснет.
        if (light > 0f && light < 1f) {
            drawCircle(
                color = accent.copy(alpha = 0.85f * (1f - light)),
                radius = 71.dp.toPx() * (0.84f + 0.70f * light),
                style = Stroke(1.5.dp.toPx()),
            )
        }

        val unit = 164.dp.toPx() / LOCK_UNITS
        val origin = (size.width - LOCK_UNITS * unit) / 2f
        withTransform({
            translate(origin, origin)
            scale(unit, unit, pivot = Offset.Zero)
        }) {
            drawLockShadow(colors)
            drawShackle(colors, open.value)
            drawLockBody(colors, accent, open.value, warm)
        }
    }
}

private fun DrawScope.drawLockShadow(colors: LockColors) {
    val center = Offset(80f, 150f)
    withTransform({ scale(1f, 0.22f, pivot = center) }) {
        drawCircle(
            brush = Brush.radialGradient(listOf(colors.shadow, Color.Transparent), center = center, radius = 66f),
            radius = 66f,
            center = center,
        )
    }
}

/** Дужка: поднимается и отворачивается вокруг правой ножки. */
private fun DrawScope.drawShackle(colors: LockColors, open: Float) {
    withTransform({
        translate(0f, -15f * open)
        rotate(26f * open, pivot = Offset(108f, 74f))
    }) {
        val metal = Path().apply {
            moveTo(52f, 76f)
            lineTo(52f, 48f)
            cubicTo(52f, 32.536f, 64.536f, 20f, 80f, 20f)
            cubicTo(95.464f, 20f, 108f, 32.536f, 108f, 48f)
            lineTo(108f, 76f)
        }
        drawPath(
            path = metal,
            brush = Brush.linearGradient(
                0f to colors.shackle[0],
                0.38f to colors.shackle[1],
                0.72f to colors.shackle[2],
                1f to colors.shackle[3],
                start = Offset(48f, 18f),
                end = Offset(112f, 76f),
            ),
            style = Stroke(width = 13f, cap = StrokeCap.Round),
        )
        drawPath(
            path = metal,
            brush = Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.85f),
                0.6f to Color.White.copy(alpha = 0.10f),
                1f to Color.Transparent,
                start = Offset(56f, 22f),
                end = Offset(104f, 70f),
            ),
            style = Stroke(width = 2f, cap = StrokeCap.Round),
        )
    }
}

/** Стеклянный корпус со скважиной: корпус чуть проседает, скважина поворачивается на 90°. */
private fun DrawScope.drawLockBody(colors: LockColors, accent: Color, open: Float, warm: Float) {
    withTransform({
        translate(0f, 3f * open)
        scale(1f + 0.025f * open, 1f + 0.025f * open, pivot = Offset(80f, 106f))
    }) {
        val topLeft = Offset(34f, 68f)
        val bodySize = Size(92f, 76f)
        val corner = CornerRadius(23f)
        val diagonalStart = Offset(34f, 68f)
        val diagonalEnd = Offset(126f, 144f)
        drawRoundRect(
            brush = Brush.linearGradient(colors.body, start = diagonalStart, end = diagonalEnd),
            topLeft = topLeft,
            size = bodySize,
            cornerRadius = corner,
        )
        // Тёплый отсвет акцента снизу связывает стекло с палитрой приложения.
        drawRoundRect(
            brush = Brush.verticalGradient(
                listOf(accent.copy(alpha = 0.10f * warm), accent.copy(alpha = 0.18f + 0.20f * warm)),
                startY = 96f,
                endY = 144f,
            ),
            topLeft = topLeft,
            size = bodySize,
            cornerRadius = corner,
        )
        drawRoundRect(
            brush = Brush.verticalGradient(
                0f to colors.sheen,
                0.45f to colors.sheen.copy(alpha = colors.sheen.alpha * 0.2f),
                1f to Color.Transparent,
                startY = 68f,
                endY = 118f,
            ),
            topLeft = Offset(35.5f, 69.5f),
            size = Size(89f, 73f),
            cornerRadius = CornerRadius(21.5f),
        )
        drawRoundRect(
            brush = Brush.linearGradient(
                0f to colors.rim[0],
                0.35f to colors.rim[1],
                0.75f to colors.rim[2],
                1f to colors.rim[3],
                start = diagonalStart,
                end = diagonalEnd,
            ),
            topLeft = topLeft,
            size = bodySize,
            cornerRadius = corner,
            style = Stroke(1.5f),
        )
        // Подсветка под пальцем: кромка корпуса загорается акцентом.
        if (warm > 0f) {
            drawRoundRect(
                color = accent.copy(alpha = 0.70f * warm),
                topLeft = topLeft,
                size = bodySize,
                cornerRadius = corner,
                style = Stroke(1.5f),
            )
        }

        withTransform({ rotate(90f * open, pivot = Offset(80f, 105f)) }) {
            drawCircle(accent, radius = 7.5f, center = Offset(80f, 100f))
            drawRoundRect(
                color = accent,
                topLeft = Offset(76.25f, 103f),
                size = Size(7.5f, 14.5f),
                cornerRadius = CornerRadius(3.75f),
            )
        }
    }
}
