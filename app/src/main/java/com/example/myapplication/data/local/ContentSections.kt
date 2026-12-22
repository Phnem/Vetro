package com.example.myapplication.data.local

import com.example.myapplication.data.models.Anime
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.example.myapplication.data.models.MediaType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking

/**
 * Разделы приложения, каждый из которых можно выключить в настройках. Выключенный раздел не виден нигде:
 * ни карточек, ни фильтра, ни поиска, ни выбора категории, а у книг пропадает и вкладка в доке.
 * Записи при этом не удаляются: включили обратно — всё на месте.
 */
enum class ContentSection(keyName: String, val onByDefault: Boolean) {
    ANIME("section_anime_enabled", true),
    MANGA("section_manga_enabled", true),
    MOVIES("section_movies_enabled", true),
    SERIES("section_series_enabled", true),
    BOOKS("section_books_enabled", true),

    /** Ключ прежний: тумблер «Игры» появился раньше остальных. */
    GAMES("games_category_enabled", false),
    ;

    val key = booleanPreferencesKey(keyName)

    companion object {
        fun of(type: MediaType): ContentSection = when (type) {
            MediaType.ANIME -> ANIME
            MediaType.MANGA -> MANGA
            MediaType.MOVIE -> MOVIES
            MediaType.SERIES -> SERIES
            MediaType.GAME -> GAMES
        }

        val defaults: Set<ContentSection> = entries.filterTo(LinkedHashSet()) { it.onByDefault }
    }
}

fun Set<ContentSection>.allows(type: MediaType): Boolean = ContentSection.of(type) in this

/** Типы записей включённых разделов, в порядке вкладок: аниме, манга, фильмы, сериалы, игры. */
fun Set<ContentSection>.mediaTypes(): List<MediaType> =
    listOf(MediaType.ANIME, MediaType.MANGA, MediaType.MOVIE, MediaType.SERIES, MediaType.GAME).filter(::allows)

fun Preferences.enabledSections(): Set<ContentSection> =
    ContentSection.entries.filterTo(LinkedHashSet()) { this[it.key] ?: it.onByDefault }

/** Единственное место, где читаются и пишутся тумблеры разделов. */
class ContentSections(private val store: DataStore<Preferences>, scope: CoroutineScope) {

    val enabled: StateFlow<Set<ContentSection>> = store.data
        .map { it.enabledSections() }
        .stateIn(
            scope,
            SharingStarted.Eagerly,
            // Первое значение читается сразу: иначе выключенный раздел на миг появляется при запуске.
            runBlocking(Dispatchers.IO) { store.data.first().enabledSections() },
        )

    fun isEnabled(type: MediaType): Boolean = enabled.value.allows(type)

    /** Записи выключенных разделов: о них не присылают уведомлений. */
    fun switchedOffIds(library: List<Anime>): Set<String> =
        library.filterNot { isEnabled(it.mediaType) }.mapTo(HashSet()) { it.id }
}

/** Последний раздел коллекции выключить нельзя: главной было бы нечего показывать. */
suspend fun DataStore<Preferences>.setContentSection(section: ContentSection, value: Boolean) {
    edit { prefs ->
        if (!value && section != ContentSection.BOOKS &&
            (prefs.enabledSections() - section - ContentSection.BOOKS).isEmpty()
        ) {
            return@edit
        }
        prefs[section.key] = value
    }
}
