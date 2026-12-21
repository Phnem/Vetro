package com.example.myapplication.ui.support

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplication.support.SupportCharacter
import com.example.myapplication.support.SupportOffer
import com.example.myapplication.support.SupportReminderManager
import com.example.myapplication.ui.shared.mascot.CoffeeScene
import com.example.myapplication.ui.shared.mascot.MascotPalette
import com.example.myapplication.ui.shared.mascot.ReminderClip
import com.example.myapplication.ui.shared.mascot.at
import com.example.myapplication.ui.shared.mascot.clamp01
import com.example.myapplication.ui.shared.mascot.drawClipReminder
import com.example.myapplication.ui.shared.mascot.drawScene
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.example.myapplication.ui.shared.theme.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

// Кофе до превращения: глоток начинается с 2,69 с сцены и идёт в 1,2 раза быстрее обычного.
private const val COFFEE_START = 2.69f
private const val COFFEE_RATE = 1.2f

@Composable
internal fun SupportMascot(
    offer: SupportOffer,
    visible: Boolean,
    manager: SupportReminderManager,
    modifier: Modifier,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val palette = if (isAppInDarkTheme()) MascotPalette.Dark else MascotPalette.Light
    val reduced = rememberReducedMotion()
    var elapsed by remember(offer) { mutableFloatStateOf(offer.visibleNanos / 1e9f) }
    var character by remember(offer) { mutableStateOf(offer.character) }
    // Панель остаётся в композиции за экраном. Время идёт только у открытой шторки.
    if (visible && !reduced) {
        LaunchedEffect(offer, lifecycle) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                var previous = withFrameNanos { it }
                while (isActive) {
                    val now = withFrameNanos { it }
                    offer.visibleNanos += now - previous
                    previous = now
                    if (offer.ready && character == null) {
                        character = manager.startTransformation(offer) ?: break
                    }
                    elapsed = offer.visibleNanos / 1e9f
                }
            }
        }
    }
    if (!visible) {
        // Сохраняем позу на время выезда панели, затем освобождаем рисунок скрытой шторки.
        LaunchedEffect(offer) {
            delay(500)
            character = null
        }
    }
    val clip = when (character) {
        SupportCharacter.Wick -> ReminderClip.Wick
        SupportCharacter.Jotaro -> ReminderClip.Jotaro
        SupportCharacter.Alchemist -> ReminderClip.Elric
        SupportCharacter.Neo -> ReminderClip.Neo
        null -> null
    }
    val playback = if (!reduced && clip != null) rememberClipPlayback(offer, clip) { elapsed } else null
    Canvas(modifier.clearAndSetSemantics { }) {
        val scale = size.minDimension / 300f
        at((size.width - 300 * scale) / 2, (size.height - 300 * scale) / 2, sx = scale) {
            when {
                reduced -> drawScene(CoffeeScene, CoffeeScene.still, 1f, palette)
                // Пока кадр ролика не готов (или ролик не читается), остаётся кофе без превращения.
                clip != null && playback != null -> drawClipReminder(clip, playback.value, elapsed, palette)
                else -> drawScene(CoffeeScene, COFFEE_START + COFFEE_RATE * (elapsed - 0.5f).coerceAtLeast(0f), clamp01(elapsed * 2f), palette)
            }
        }
    }
}
