package com.example.myapplication.ui.shared.mascot

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.unit.IntSize

/** Общее время от открытия шторки. Только у Уика первые 19 кадров повторяют глоток. */
internal enum class ReminderClip(val first: Int, private val coffeeIn: Float, private val coffeeOut: Float) {
    Wick(19, 5.46f, 5.52f),
    Jotaro(0, 5.545f, 5.545f),
    Elric(0, 5.545f, 5.545f),
    Neo(0, 5.545f, 5.545f);

    companion object {
        const val LAST = 186
        const val FPS = 24
        const val START = 3.64f
        private const val DISSOLVE = 0.32f
    }

    val finish get() = START + (LAST - first).toFloat() / FPS
    val end get() = finish + DISSOLVE

    fun frame(t: Float): Int = (first + ((t - START) * FPS + 0.0001f).toInt()).coerceIn(first, LAST)

    fun reveal(t: Float) = ramp(t, START - DISSOLVE, START) * (1 - ramp(t, finish, end))

    // В первой позе чашка уже опущена. В последней маскот снова смотрит на звезду.
    fun coffeeTime(t: Float): Float =
        when {
            t < 3f -> 2.69f + 1.2f * (t - 0.5f).coerceAtLeast(0f)
            t < finish -> 5.69f + (coffeeIn - 5.69f) * ramp(t, 3.04f, START - 0.10f)
            else -> coffeeOut + (t - finish - 0.24f).coerceAtLeast(0f)
        }
}

internal fun DrawScope.drawClipReminder(clip: ReminderClip, image: ImageBitmap?, elapsed: Float, palette: MascotPalette) {
    val progress = clip.reveal(elapsed)
    val time = clip.coffeeTime(elapsed)
    if (image == null || progress <= 0f) {
        drawScene(CoffeeScene, time, clamp01(elapsed * 2f), palette)
        return
    }
    val frame = (elapsed - ReminderClip.START) * ReminderClip.FPS + clip.first
    if (progress >= 1f) {
        drawClipFrame(clip, image, frame)
        return
    }

    // Волна проходит от звезды к чашке. Смешиваются лишь пиксели у кромки волны.
    val center = Offset(241f, 175f)
    val radius = 320f * progress + 0.01f
    val feather = (44f / radius).coerceAtMost(0.98f)
    val wave = Brush.radialGradient(
        1f - feather to Color.White, 1f to Color.Transparent,
        center = center, radius = radius,
    )
    val glow = Brush.radialGradient(
        1f - feather to Color.Transparent, 1f - feather / 2 to Color(0x48FFBF65), 1f to Color.Transparent,
        center = center, radius = radius,
    )
    val bounds = Rect(-115f, 0f, 415f, 300f)
    val layer = Paint()
    drawContext.canvas.withSaveLayer(bounds, layer) {
        drawScene(CoffeeScene, time, 1f, palette)
        drawCircle(glow, radius, center, blendMode = BlendMode.SrcAtop)
        drawRect(wave, bounds.topLeft, bounds.size, blendMode = BlendMode.DstOut)
    }
    drawContext.canvas.withSaveLayer(bounds, layer) {
        drawClipFrame(clip, image, frame)
        drawCircle(glow, radius, center, blendMode = BlendMode.SrcAtop)
        drawRect(wave, bounds.topLeft, bounds.size, blendMode = BlendMode.DstIn)
    }
}

private fun DrawScope.drawClipFrame(clip: ReminderClip, image: ImageBitmap, frame: Float) {
    // На узких экранах вписываем широкие сцены, сохраняя размер кресла на стыках.
    val wide = when (clip) {
        ReminderClip.Wick -> ramp(frame, 24f, 47f) * (1 - ramp(frame, 137f, 151f))
        ReminderClip.Neo -> ramp(frame, 66f, 78f) * (1 - ramp(frame, 137f, 148f))
        ReminderClip.Elric -> ramp(frame, 96f, 112f) * (1 - ramp(frame, 128f, 141f))
        ReminderClip.Jotaro -> ramp(frame, 25f, 44f) * (1 - ramp(frame, 143f, 153f))
    }
    val height: Float
    val cx: Float
    val cy: Float
    if (clip == ReminderClip.Wick) {
        height = 233f + 67f * wide
        cx = 161f - 11f * wide
        cy = 164f - 14f * wide
    } else {
        val fit = (size.width / size.minDimension * image.height / image.width).coerceAtMost(1f)
        height = 300f * (1f - wide * (1f - fit))
        cx = 150f
        cy = 150f
    }
    val scale = height / image.height
    withTransform({
        translate(cx - image.width * scale / 2, cy - height / 2)
        scale(scale, scale, Offset.Zero)
    }) {
        drawImage(image, dstSize = IntSize(image.width, image.height))
    }
}
