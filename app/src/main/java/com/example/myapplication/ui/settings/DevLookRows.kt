package com.example.myapplication.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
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
 *
 * Оттенок чёрного фона (#141211) и чёрный остров уведомлений больше не переключатели: это вид по умолчанию.
 */

/** Мини-плеер аудиокниг в виде динамического острова вокруг камеры, а не капсулой внизу. */
@Composable
internal fun DevBookIslandRow(ru: Boolean, isDark: Boolean, devIcon: Color) {
    val store = koinInject<DataStore<Preferences>>(qualifier = named("settings"))
    val scope = rememberCoroutineScope()
    val checked = DevLook.bookIsland
    IosRow(
        title = if (ru) "Плеер книг как остров" else "Book player as island",
        subtitle = if (ru) {
            "Мини-плеер аудиокниг — пилюля вокруг камеры; тап раскрывает карточку под ней, как на iPhone"
        } else {
            "The audiobook mini player is a pill around the camera; tap opens a card under it, like on iPhone"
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
