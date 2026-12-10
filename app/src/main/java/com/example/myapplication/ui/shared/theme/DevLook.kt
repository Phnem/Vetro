package com.example.myapplication.ui.shared.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.datastore.preferences.core.Preferences
import com.example.myapplication.data.local.DevPreferencesKeys

/**
 * Экспериментальные настройки внешнего вида из раздела «Разработчик». Это снимок настроек в виде
 * состояния Compose: читать можно прямо из composable, и экран перерисуется, когда значение сменится.
 * Пишет сюда только [apply], его зовёт `SettingsViewModel` на каждое изменение файла настроек.
 */
object DevLook {

    /** Мини-плеер аудиокниг в виде «динамического острова» вокруг камеры. */
    var bookIsland by mutableStateOf(false)
        private set

    fun apply(prefs: Preferences) {
        val island = prefs[DevPreferencesKeys.BOOK_ISLAND_PLAYER] ?: false
        if (bookIsland != island) bookIsland = island
    }
}
