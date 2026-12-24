package com.example.myapplication.ui.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Сколько соседних страниц пейджера держать готовыми: ни одной, пока экран въезжает, и одну после.
 *
 * Соседняя страница собиралась в том же кадре, что и видимая, и удлиняла первый кадр перехода.
 * Экран становится RESUMED по окончании перехода; небольшая пауза отводит сборку от его последних
 * кадров. Если листнуть раньше, пейджер соберёт страницу сам. Обратно значение не падает.
 */
@Composable
fun rememberSettledBeyondPages(): Int {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(lifecycle) {
        lifecycle.currentStateFlow.first { it == Lifecycle.State.RESUMED }
        delay(NEIGHBOUR_PAGE_DELAY_MS)
        settled = true
    }
    return if (settled) 1 else 0
}

private const val NEIGHBOUR_PAGE_DELAY_MS = 250L

/**
 * Экран въезжает так, что в первые кадры его не видно: главная закрыта уходящими деталями. Тогда
 * тяжёлые части можно собрать не в первом кадре перехода, а в следующих (см. [rememberBuildStep]).
 * Возврат через shared-element сюда не входит: его паре нужен готовый экран сразу.
 */
val LocalHiddenEntry = compositionLocalOf { false }

/**
 * Шаг поэтапной сборки: 0 в первом кадре, дальше по одному на кадр до [last]. Один длинный кадр
 * превращается в несколько коротких. При [staged] = false сразу возвращает [last].
 */
@Composable
fun rememberBuildStep(last: Int, staged: Boolean = true): Int {
    var step by remember { mutableIntStateOf(if (staged) 0 else last) }
    LaunchedEffect(Unit) {
        while (step < last) {
            withFrameNanos { }
            step++
        }
    }
    return step
}

/** true только при первом заходе на экран: при возврате на него содержимое нужно сразу. */
@Composable
fun rememberFirstEntry(): Boolean {
    var entered by rememberSaveable { mutableStateOf(false) }
    val first = remember { !entered }
    LaunchedEffect(Unit) { entered = true }
    return first
}
