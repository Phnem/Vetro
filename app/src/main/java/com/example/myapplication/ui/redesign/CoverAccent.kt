package com.example.myapplication.ui.redesign

import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.example.myapplication.utils.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val accents = LruCache<String, Int>(256)

/** Главный цвет обложки по адресу, как у постера в Details; null — ещё не посчитан или обложки нет. */
@Composable
internal fun rememberCoverAccent(url: String?): Color? {
    val context = LocalContext.current
    var accent by remember(url) { mutableStateOf(url?.let(accents::get)) }
    LaunchedEffect(url) {
        if (url == null || accent != null) return@LaunchedEffect
        accent = runSuspendCatching {
            val request = ImageRequest.Builder(context).data(url).size(160, 240).allowHardware(false).build()
            val bitmap = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
            bitmap?.let {
                withContext(Dispatchers.Default) {
                    val palette = Palette.from(it).maximumColorCount(16).generate()
                    // Фон обложки, а не цвет букв: решает площадь, насыщенность только помогает.
                    palette.swatches.maxByOrNull { it.population * (0.25f + it.hsl[1]) }?.rgb
                }
            }
        }.getOrNull()?.also { accents.put(url, it) }
    }
    return accent?.let(::Color)
}
