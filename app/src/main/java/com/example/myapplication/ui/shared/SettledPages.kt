package com.example.myapplication.ui.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
