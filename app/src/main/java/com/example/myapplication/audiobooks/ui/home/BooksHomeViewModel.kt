package com.example.myapplication.audiobooks.ui.home

import com.example.myapplication.utils.runSuspendCatching
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.example.myapplication.data.local.DevPreferencesKeys
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.example.myapplication.audiobooks.data.AudiobookRepository
import com.example.myapplication.audiobooks.data.BooksCatalog
import com.example.myapplication.audiobooks.data.CachedBook
import com.example.myapplication.audiobooks.data.CachedShelf
import com.example.myapplication.audiobooks.data.CatalogShelf
import com.example.myapplication.audiobooks.data.ContinueItem
import com.example.myapplication.audiobooks.data.LibraryBook
import com.example.myapplication.audiobooks.data.OpenedBook
import com.example.myapplication.audiobooks.data.local.LocalLibraryImporter
import com.example.myapplication.audiobooks.playback.AudiobookLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** Дом «Книги»: «Продолжить» из БД, витрина и полки из кэша каталога с обновлением в фоне. */
@UnstableApi
class BooksHomeViewModel(
    private val catalog: BooksCatalog,
    private val repository: AudiobookRepository,
    private val launcher: AudiobookLauncher,
    private val importer: LocalLibraryImporter,
    private val adder: com.example.myapplication.audiobooks.data.BookSearchAdder,
    settings: DataStore<Preferences>,
) : ViewModel() {

    // The first value is read before the page is drawn. Starting from `false` showed the old flat books
    // for a moment and then swapped them for the new ones as soon as DataStore answered.
    val newBooks = settings.data.map { it[DevPreferencesKeys.NEW_BOOKS] ?: false }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            runBlocking(Dispatchers.IO) { settings.data.first()[DevPreferencesKeys.NEW_BOOKS] ?: false },
        )

    init {
        // Книги из каталога, добавленные без озвучки: пока раздел открыт, ищем им озвучку у источников.
        viewModelScope.launch { runSuspendCatching { adder.attachPending() } }
    }

    /**
     * Библиотека пользователя (свои папки и избранное). null — ещё не прочитана: пока так, дом не
     * решает, что показывать, и не мигает витриной у того, у кого библиотека есть.
     */
    val library: StateFlow<List<LibraryBook>?> = repository.library()
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Сколько папок сейчас добавляется (0 — ничего): для строки «Добавляю…» под заголовком. */
    private val _importing = MutableStateFlow(0)
    val importing: StateFlow<Int> = _importing.asStateFlow()

    private val _importProblem = MutableStateFlow<LocalLibraryImporter.ImportResult?>(null)
    /** Часть папки не добавилась: сколько удалось и сколько нет. null — сообщать нечего. */
    val importProblem: StateFlow<LocalLibraryImporter.ImportResult?> = _importProblem.asStateFlow()

    fun consumeImportProblem() {
        _importProblem.value = null
    }

    /** Папка из системного выбора: книги из неё — в библиотеку, с добором метаданных у источников. */
    fun importFolder(uri: android.net.Uri) {
        _importing.update { it + 1 }
        viewModelScope.launch {
            try {
                com.example.myapplication.utils.runSuspendCatching { importer.importTree(uri) }
                    .onSuccess { if (it.failed > 0) _importProblem.value = it }
                    // Папку не удалось прочитать вовсе.
                    .onFailure { _importProblem.value = LocalLibraryImporter.ImportResult(0, 0) }
            } finally {
                _importing.update { (it - 1).coerceAtLeast(0) }
            }
        }
    }

    /** Своя книга с полки: играет сразу, в полном плеере. */
    fun playLibrary(book: LibraryBook) {
        val narration = book.narrationId ?: return
        val variant = book.variantId ?: return
        if (_launch.value is LaunchState.Starting) return
        start(variant.value) { launcher.playLocal(OpenedBook(book.workId, narration, variant)) }
    }

    val shelves: List<CatalogShelf> = catalog.shelves

    val continueItems: StateFlow<List<ContinueItem>> = repository.continueListening()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _content = MutableStateFlow<Map<String, CachedShelf>>(emptyMap())
    /** Ключ — `BooksCatalog.SHOWCASE_KEY` или ключ полки. */
    val content: StateFlow<Map<String, CachedShelf>> = _content.asStateFlow()

    /** Полки, которые не удалось загрузить: карточка говорит об этом и повторяет по нажатию. */
    private val _failed = MutableStateFlow<Set<String>>(emptySet())
    val failed: StateFlow<Set<String>> = _failed.asStateFlow()

    private val _weekListenedMs = MutableStateFlow(0L)
    val weekListenedMs: StateFlow<Long> = _weekListenedMs.asStateFlow()

    private val _launch = MutableStateFlow<LaunchState>(LaunchState.Idle)
    val launch: StateFlow<LaunchState> = _launch.asStateFlow()

    init {
        // Папки, добавленные раньше отдельной страницей, — в библиотеку (один раз на папку).
        viewModelScope.launch {
            runSuspendCatching { importer.syncExisting() }
            // Потом — обложки книгам, у которых их нет (каталоги и английские названия).
            runSuspendCatching { importer.backfillCovers() }
        }
        viewModelScope.launch {
            _weekListenedMs.value = repository.listenedSince(System.currentTimeMillis() - WEEK_MS)
        }
        viewModelScope.launch {
            val keys = listOf(BooksCatalog.SHOWCASE_KEY) + shelves.map { it.key }
            // Сначала всё из кэша — дом появляется целиком; потом по очереди обновляем устаревшее.
            keys.forEach { key -> catalog.cached(key)?.let { put(key, it) } }
            keys.forEach { key ->
                val cached = _content.value[key]
                if (cached == null || catalog.isStale(cached)) refresh(key)
            }
        }
    }

    fun retry(key: String) {
        viewModelScope.launch { refresh(key) }
    }

    private suspend fun refresh(key: String) {
        _failed.update { it - key }
        val fresh = if (key == BooksCatalog.SHOWCASE_KEY) catalog.refreshShowcase() else catalog.refreshShelf(key)
        if (fresh != null) put(key, fresh) else if (_content.value[key] == null) _failed.update { it + key }
    }

    fun play(book: CachedBook) {
        if (!book.playable || _launch.value is LaunchState.Starting) return
        start(book.key) { launcher.play(book.toSourceBook()) }
    }

    fun resume(item: ContinueItem, expand: Boolean = false) {
        val variant = item.variantId?.value ?: return
        // Своя книга (папка на телефоне) страницы у сайта не имеет: запускаем её как локальную, иначе
        // «Продолжить» искал бы несуществующий источник и минутами обходил сайты, прежде чем сдаться.
        if (variant.startsWith(com.example.myapplication.audiobooks.data.local.LocalFolderSource.PREFIX)) {
            if (_launch.value is LaunchState.Starting) return
            start(variant) { launcher.playLocal(OpenedBook(item.workId, item.narrationId, com.example.myapplication.audiobooks.domain.model.VariantId(variant)), expand = expand) }
            return
        }
        val source = variant.substringBefore(':')
        val key = variant.substringAfter(':')
        val book = CachedBook(source, key, item.title, item.authors, item.narrators, item.coverUrl, null, 1)
        start(key) { launcher.play(book.toSourceBook(), expand = expand) }
    }

    fun consumeLaunch() {
        if (_launch.value !is LaunchState.Starting) _launch.value = LaunchState.Idle
    }

    private fun start(key: String, block: suspend () -> AudiobookLauncher.Result) {
        _launch.value = LaunchState.Starting(key)
        viewModelScope.launch {
            _launch.value = when (runSuspendCatching { block() }.getOrNull()) {
                AudiobookLauncher.Result.Started -> LaunchState.Started
                AudiobookLauncher.Result.Restricted -> LaunchState.Restricted
                else -> LaunchState.Unavailable
            }
        }
    }

    private fun put(key: String, shelf: CachedShelf) = _content.update { it + (key to shelf) }

    sealed interface LaunchState {
        data object Idle : LaunchState
        data class Starting(val key: String) : LaunchState
        data object Started : LaunchState
        data object Restricted : LaunchState
        data object Unavailable : LaunchState
    }

    private companion object {
        const val WEEK_MS = 7 * 24 * 60 * 60 * 1000L
    }
}
