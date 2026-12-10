package com.example.myapplication.audiobooks.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Цвет окантовки острова из обложки книги. Окантовка рисуется на тёмном фоне, поэтому цвет обложки поднимается до
 * яркого, но оттенок остаётся её: тёмно-синяя обложка даёт синюю кромку, а не серую. Почти бесцветная обложка
 * (серая, чёрно-белая) даёт нейтральную белую кромку.
 */
internal fun coverKeylineTint(rgb: Int): Color {
    val r = (rgb shr 16 and 0xFF) / 255f
    val g = (rgb shr 8 and 0xFF) / 255f
    val b = (rgb and 0xFF) / 255f
    val hi = max(r, max(g, b))
    val lo = min(r, min(g, b))
    val delta = hi - lo
    val saturation = if (hi == 0f) 0f else delta / hi
    if (saturation < NeutralSaturation || hi < 0.12f) return Color.White
    val hue = when (hi) {
        r -> 60f * (((g - b) / delta) % 6f)
        g -> 60f * ((b - r) / delta + 2f)
        else -> 60f * ((r - g) / delta + 4f)
    }.let { if (it < 0f) it + 360f else it }
    return Color.hsv(hue, saturation.coerceIn(0.5f, 0.9f), 0.95f)
}

private const val NeutralSaturation = 0.14f
private const val PROBE = 96

/** Кромка, пока обложка не прочитана, и для книги без неё: нейтральная. */
internal val NeutralCoverTint = Color.White

/**
 * Цвет обложки [uri] для окантовки: яркий насыщенный оттенок по Palette, считается один раз на обложку в фоне.
 * Пока считается или если не вышло — нейтральный.
 */
@Composable
internal fun rememberCoverTint(uri: String?): Color {
    val context = LocalContext.current
    val tint by produceState(NeutralCoverTint, uri) {
        value = NeutralCoverTint
        if (uri == null) return@produceState
        value = withContext(Dispatchers.Default) {
            runCatching {
                val request = ImageRequest.Builder(context).data(uri).size(PROBE, PROBE).allowHardware(false).build()
                val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
                    ?: return@runCatching NeutralCoverTint
                val bitmap = result.image.toBitmap(PROBE, PROBE)
                val palette = Palette.from(bitmap).maximumColorCount(16).generate()
                val swatch = palette.vibrantSwatch ?: palette.lightVibrantSwatch ?: palette.mutedSwatch
                    ?: palette.dominantSwatch
                swatch?.rgb?.let(::coverKeylineTint) ?: NeutralCoverTint
            }.getOrDefault(NeutralCoverTint)
        }
    }
    return tint
}
