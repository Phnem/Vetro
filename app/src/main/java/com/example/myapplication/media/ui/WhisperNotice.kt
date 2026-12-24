package com.example.myapplication.media.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.ui.shared.theme.BrandOrangeBright
import com.example.myapplication.ui.shared.theme.MotionTokens

/** Что сказать на месте субтитров, пока реплики Whisper не готовы. */
internal enum class WhisperNotice { GENERATING, FAILED }

/**
 * Плашка на месте субтитров с первой секунды после включения: «Генерируем субтитры…» с бегущим кольцом, пока на
 * текущем месте реплик ещё нет, и короткое «не удалось» при сбое. Вид — как у самих субтитров (подложка у нижнего края),
 * чтобы было понятно, что включились именно они.
 */
@Composable
internal fun BoxScope.WhisperNoticePill(notice: WhisperNotice, ru: Boolean, inPip: Boolean) {
    val appear = remember { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = appear,
        modifier = Modifier.align(Alignment.BottomCenter),
        enter = fadeIn(MotionTokens.tweenStandard()) + scaleIn(MotionTokens.springSnappy(), initialScale = 0.92f),
        exit = fadeOut(MotionTokens.tweenFast()),
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 48.dp, vertical = if (inPip) 6.dp else 36.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(if (inPip) 8.dp else 18.dp))
                .padding(horizontal = if (inPip) 8.dp else 16.dp, vertical = if (inPip) 3.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val generating = notice == WhisperNotice.GENERATING
            if (generating) {
                NoticeSpinner(if (inPip) 9.dp else 16.dp)
                Spacer(Modifier.width(if (inPip) 5.dp else 10.dp))
            }
            val pulse = if (generating) {
                rememberInfiniteTransition(label = "notice-pulse").animateFloat(
                    initialValue = 0.62f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
                    label = "notice-pulse-alpha",
                )
            } else {
                null
            }
            Text(
                text = if (generating) {
                    if (ru) "Генерируем субтитры…" else "Generating subtitles…"
                } else {
                    if (ru) "Не удалось создать субтитры" else "Could not generate subtitles"
                },
                color = Color.White,
                fontSize = if (inPip) 10.sp else 17.sp,
                // Прозрачность читается при рисовании: пульс не вызывает перекомпоновку на каждый кадр.
                modifier = if (pulse != null) Modifier.graphicsLayer { alpha = pulse.value } else Modifier,
            )
        }
    }
}

/** Кольцо с бегущей оранжевой дугой; угол читается только при рисовании. */
@Composable
private fun NoticeSpinner(diameter: Dp) {
    val angle by rememberInfiniteTransition(label = "notice-spin").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1_000, easing = LinearEasing)),
        label = "notice-spin-angle",
    )
    Canvas(Modifier.size(diameter)) {
        val stroke = size.minDimension * 0.14f
        val inset = stroke / 2
        val ring = Size(size.width - 2 * inset, size.height - 2 * inset)
        drawCircle(Color.White.copy(alpha = 0.28f), radius = ring.width / 2, center = center, style = Stroke(stroke))
        rotate(angle, pivot = center) {
            drawArc(
                color = BrandOrangeBright,
                startAngle = -90f,
                sweepAngle = 100f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = ring,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
    }
}
