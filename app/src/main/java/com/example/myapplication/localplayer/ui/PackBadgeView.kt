package com.example.myapplication.localplayer.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.shared.theme.BrandOrangeBright
import com.example.myapplication.ui.shared.theme.MotionTokens

/** Чуть дольше интервала между обновлениями прогресса (200 мс): новая цель подхватывается на ходу, без остановок. */
private const val PROGRESS_GLIDE_MS = 260

/**
 * Значок языкового пакета на плашке языка. Пока пакет не скачан — кольцо со стрелкой вниз; при старте загрузки
 * стрелка сжимается в квадрат «стоп», а по кольцу бежит оранжевая дуга с настоящей долей скачанного.
 * Превращение одно и то же в обе стороны: отмена возвращает стрелку.
 */
@Composable
internal fun PackBadgeView(badge: PackBadge, modifier: Modifier = Modifier) {
    val loading = badge.kind == PackBadgeKind.LOADING
    val morph by animateFloatAsState(if (loading) 1f else 0f, MotionTokens.springSnappy(), label = "pack-morph")
    // Прогресс приходит пять раз в секунду: линейно доезжаем до каждого значения за чуть больший срок, чем интервал между
    // ними, — дуга растёт непрерывно, а не рывками. Пружина на каждое обновление перезапускалась и давала «30 кадров».
    val progress by animateFloatAsState(
        badge.progress.coerceIn(0f, 1f), tween(PROGRESS_GLIDE_MS, easing = LinearEasing), label = "pack-progress",
    )
    // Вращение живёт, только пока дуга видна: иначе значок «скачать» перерисовывал бы плеер каждый кадр.
    val spin = if (loading || morph > 0.01f) {
        rememberInfiniteTransition(label = "pack-spin").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(1_400, easing = LinearEasing)),
            label = "pack-spin-angle",
        )
    } else {
        null
    }
    Canvas(modifier.size(26.dp)) {
        val stroke = 2.2.dp.toPx()
        val inset = stroke / 2 + 1.dp.toPx()
        val ring = Size(size.width - 2 * inset, size.height - 2 * inset)
        val c = center
        drawCircle(Color.White.copy(alpha = 0.28f), radius = ring.width / 2, center = c, style = Stroke(stroke))

        if (morph > 0.01f) {
            // Дуга не короче заметной точки, пока прогресс ещё около нуля; вращение показывает, что загрузка жива.
            val sweep = progress.coerceAtLeast(0.07f) * 360f
            rotate(spin?.value ?: 0f, pivot = c) {
                drawArc(
                    color = BrandOrangeBright.copy(alpha = morph),
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = ring,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
            val half = 3.2.dp.toPx() * morph
            drawRoundRect(
                color = BrandOrangeBright.copy(alpha = morph),
                topLeft = Offset(c.x - half, c.y - half),
                size = Size(half * 2, half * 2),
                cornerRadius = CornerRadius(1.4.dp.toPx()),
            )
        }

        val arrow = 1f - morph
        if (arrow > 0.01f) {
            scale(arrow, pivot = c) {
                val arm = size.width * 0.2f
                val color = BrandOrangeBright.copy(alpha = arrow)
                val width = 2.dp.toPx()
                drawLine(color, Offset(c.x, c.y - arm), Offset(c.x, c.y + arm), strokeWidth = width, cap = StrokeCap.Round)
                drawLine(color, Offset(c.x - arm * 0.8f, c.y + arm * 0.1f), Offset(c.x, c.y + arm), strokeWidth = width, cap = StrokeCap.Round)
                drawLine(color, Offset(c.x + arm * 0.8f, c.y + arm * 0.1f), Offset(c.x, c.y + arm), strokeWidth = width, cap = StrokeCap.Round)
            }
        }
    }
}
