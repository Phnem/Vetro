package com.example.myapplication.ui.shared.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.datastore.preferences.core.Preferences
import com.example.myapplication.data.local.DevPreferencesKeys

/**
 * Экспериментальные настройки внешнего вида из раздела «Разработчик». Это снимок настроек в виде
 * состояния Compose: читать можно прямо из composable, и экран перерисуется, когда значение сменится.
 * Пишет сюда только [apply], его зовёт `SettingsViewModel` на каждое изменение файла настроек.
 */
object DevLook {

    /** Оттенки «чёрного» фона тёмной темы; 0 — прежний чистый чёрный. */
    private val Shades = listOf(
        Color.Black,
        Color(0xFF121110),
        Color(0xFF0F1115),
        Color(0xFF141211),
    )

    /** Число вариантов оттенка вместе с чистым чёрным. */
    val shadeCount: Int get() = Shades.size

    var blackShade by mutableIntStateOf(0)
        private set

    /** Остров-уведомления рисуются чёрными, как камера, а не серыми. */
    var islandAmoled by mutableStateOf(false)
        private set

    /** Мини-плеер аудиокниг в виде «динамического острова» под камерой. */
    var bookIsland by mutableStateOf(false)
        private set

    /** Фон тёмной темы с учётом выбранного оттенка. */
    val darkBackground: Color get() = Shades[blackShade.coerceIn(0, Shades.lastIndex)]

    fun apply(prefs: Preferences) {
        val shade = (prefs[DevPreferencesKeys.BLACK_SHADE] ?: 0).coerceIn(0, Shades.lastIndex)
        if (blackShade != shade) blackShade = shade
        val amoled = prefs[DevPreferencesKeys.ISLAND_AMOLED] ?: false
        if (islandAmoled != amoled) islandAmoled = amoled
        val island = prefs[DevPreferencesKeys.BOOK_ISLAND_PLAYER] ?: false
        if (bookIsland != island) bookIsland = island
    }
}
