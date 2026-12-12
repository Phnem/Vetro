package com.example.myapplication.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * Переключатель «Игры» в настройках. Включает вкладку игр в поиске, карточку «Игры» в типе контента и игровые
 * жанры в сортировке. Уже добавленные игры остаются в коллекции и при выключенном переключателе.
 * Отсутствие ключа = ВЫКЛ. Единственное место, где живёт имя ключа.
 */
class GamesCategory(private val store: DataStore<Preferences>, scope: CoroutineScope) {
    val enabled: StateFlow<Boolean> = store.data
        .map { it[ENABLED] ?: false }
        .stateIn(scope, SharingStarted.Eagerly, false)

    suspend fun set(value: Boolean) {
        store.edit { it[ENABLED] = value }
    }

    companion object {
        val ENABLED = booleanPreferencesKey("games_category_enabled")
    }
}
