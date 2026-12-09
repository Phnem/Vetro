package com.example.myapplication.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Color
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.example.myapplication.data.local.DevPreferencesKeys
import com.example.myapplication.ui.shared.components.IosRow
import com.example.myapplication.ui.shared.components.IosSwitch
import com.example.myapplication.ui.shared.theme.DevLook
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import org.koin.core.qualifier.named

/*
 * Экспериментальные переключатели вида из раздела «Разработчик». Подписи зашиты здесь, а не в UiStrings:
 * там почти нет места (за пределом 254 полей RELEASE падает с VerifyError в clinit).
 * Значения лежат в DevLook (состояние Compose), поэтому строкам не нужны ни ViewModel, ни обратные вызовы.
 */

/** Подписи трёх оттенков чёрного, по номеру из [DevPreferencesKeys.BLACK_SHADE] (1..3). */
private val ShadeHex = listOf("", "#121110", "#0F1115", "#141211")

/**
 * Один из трёх взаимоисключающих переключателей оттенка чёрного фона тёмной темы. Включение одного
 * выключает остальные (значение в файле настроек одно), выключение возвращает чистый #000000.
 */
@Composable
internal fun DevBlackShadeRow(shade: Int, ru: Boolean, isDark: Boolean, devIcon: Color) {
    val store = koinInject<DataStore<Preferences>>(qualifier = named("settings"))
    val scope = rememberCoroutineScope()
    val checked = DevLook.blackShade == shade
    val onChange: (Boolean) -> Unit = { on ->
        scope.launch { store.edit { it[DevPreferencesKeys.BLACK_SHADE] = if (on) shade else 0 } }
    }
    IosRow(
        title = (if (ru) "Чёрный фон " else "Black background ") + ShadeHex[shade],
        subtitle = if (ru) {
            "Вместо чистого #000000 во всех тёмных экранах; три варианта исключают друг друга"
        } else {
            "Instead of pure #000000 on every dark screen; the three options are mutually exclusive"
        },
        isDark = isDark,
        icon = Icons.Filled.DarkMode,
        iconBackground = devIcon,
        trailing = { IosSwitch(checked = checked, onCheckedChange = onChange) },
    )
}

/** Остров-уведомления чёрные (AMOLED), чтобы сливались с камерой, а не серые. */
@Composable
internal fun DevIslandAmoledRow(ru: Boolean, isDark: Boolean, devIcon: Color) {
    val store = koinInject<DataStore<Preferences>>(qualifier = named("settings"))
    val scope = rememberCoroutineScope()
    val checked = DevLook.islandAmoled
    IosRow(
        title = if (ru) "AMOLED-чёрный остров" else "AMOLED-black island",
        subtitle = if (ru) {
            "Уведомления динамического острова чёрные, как камера; только в тёмной теме"
        } else {
            "Dynamic island notifications are black like the camera; dark theme only"
        },
        isDark = isDark,
        icon = Icons.Filled.NotificationsActive,
        iconBackground = devIcon,
        trailing = {
            IosSwitch(
                checked = checked,
                onCheckedChange = { on -> scope.launch { store.edit { it[DevPreferencesKeys.ISLAND_AMOLED] = on } } },
            )
        },
    )
}

/** Мини-плеер аудиокниг в виде динамического острова под камерой, а не капсулой внизу. */
@Composable
internal fun DevBookIslandRow(ru: Boolean, isDark: Boolean, devIcon: Color) {
    val store = koinInject<DataStore<Preferences>>(qualifier = named("settings"))
    val scope = rememberCoroutineScope()
    val checked = DevLook.bookIsland
    IosRow(
        title = if (ru) "Плеер книг как остров" else "Book player as island",
        subtitle = if (ru) {
            "Мини-плеер аудиокниг — пилюля под камерой; тап раскрывает карточку, как на iPhone"
        } else {
            "The audiobook mini player is a pill under the camera; tap opens a card, like on iPhone"
        },
        isDark = isDark,
        icon = Icons.Filled.Headphones,
        iconBackground = devIcon,
        trailing = {
            IosSwitch(
                checked = checked,
                onCheckedChange = { on -> scope.launch { store.edit { it[DevPreferencesKeys.BOOK_ISLAND_PLAYER] = on } } },
            )
        },
    )
}
