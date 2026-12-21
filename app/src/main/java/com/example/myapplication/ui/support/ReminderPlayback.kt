package com.example.myapplication.ui.support

import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.example.myapplication.support.SupportOffer
import com.example.myapplication.ui.shared.mascot.ReminderClip
import com.phnem.vetro.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.withContext
import java.io.IOException

/** Отдельных часов у ролика нет. В паузе время шторки не меняется, декодер тоже ждёт. */
@Composable
internal fun rememberClipPlayback(
    offer: SupportOffer,
    timing: ReminderClip,
    elapsed: () -> Float,
): State<ImageBitmap?>? {
    val resource = when (timing) {
        ReminderClip.Wick -> R.raw.wick_rain
        ReminderClip.Jotaro -> R.raw.jotaro
        ReminderClip.Elric -> R.raw.elric
        ReminderClip.Neo -> R.raw.neo
    }
    val resources = LocalContext.current.resources
    var failed by remember(offer, timing) { mutableStateOf(false) }
    val frame = produceState<ImageBitmap?>(null, offer, resources, timing) {
        if (elapsed() >= timing.end) return@produceState
        try {
            withContext(Dispatchers.IO) {
                val clip = resources.openRawResource(resource).use { ReminderWebp(it.readBytes()) }
                snapshotFlow {
                    val time = elapsed()
                    if (time >= timing.end) null else timing.frame(time)
                }.conflate().takeWhile { it != null }.collect { index ->
                    val encoded = clip.frame(requireNotNull(index))
                    val bitmap = BitmapFactory.decodeByteArray(encoded, 0, encoded.size)
                        ?: throw IOException("$timing WebP frame $index")
                    value = bitmap.asImageBitmap()
                }
            }
        } catch (_: IOException) {
            failed = true
        } catch (_: IllegalArgumentException) {
            failed = true
        } finally {
            value = null
        }
    }
    return if (failed) null else frame
}
