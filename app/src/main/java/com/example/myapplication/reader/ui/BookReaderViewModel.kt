package com.example.myapplication.reader.ui

import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.AppScope
import com.example.myapplication.reader.model.BookDocument
import com.example.myapplication.reader.model.BookFormat
import com.example.myapplication.reader.model.BookPosition
import com.example.myapplication.reader.net.BookFileLink
import com.example.myapplication.reader.net.BookFilePicker
import com.example.myapplication.reader.net.BookFileStore
import com.example.myapplication.reader.net.BookFilesApi
import com.example.myapplication.reader.parse.BookParser
import com.example.myapplication.reader.position.ReadingPositionStore
import com.example.myapplication.reader.position.ReadingProgress
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/** Какую книгу открыть. [language] — язык, на котором её искали или смотрели. */
data class BookRequest(val vetroId: String, val title: String, val language: String?)

/** Настройки читалки. [theme] = null — как тема приложения, [brightness] = null — как в системе. */
data class ReaderSettings(
    val theme: ReaderTheme? = null,
    val statusBar: Boolean = true,
    val flow: ReaderFlow = ReaderFlow.PAGE,
    val typography: Typography = Typography(),
    val brightness: Float? = null,
)

enum class ReaderFailure { NO_NETWORK, NO_TEXT, BROKEN }

sealed interface BookLoad {
    data class Loading(val progress: Float? = null) : BookLoad
    data class Failed(val reason: ReaderFailure) : BookLoad
    data class Ready(val document: BookDocument, val file: File, val link: BookFileLink, val start: BookPosition) : BookLoad
}

/** Последняя открытая ссылка книги: по ней скачанная книга открывается без сети. */
class ReaderLinkMemory(private val preferences: SharedPreferences) {
    fun get(vetroId: String): BookFileLink? = runCatching {
        val saved = preferences.getString(vetroId, null) ?: return null
        val o = Json.parseToJsonElement(saved).jsonObject
        fun text(key: String) = o[key]?.jsonPrimitive?.contentOrNull
        BookFileLink(
            vetroId = vetroId,
            n = text("n")?.toIntOrNull() ?: 0,
            format = BookFormat.fromCode(text("fmt") ?: return null) ?: return null,
            language = text("lang").orEmpty(),
            url = text("url") ?: return null,
            page = text("page"),
            source = text("src").orEmpty(),
            license = text("lic").orEmpty(),
            size = null,
            title = text("t"),
        )
    }.getOrNull()

    fun put(link: BookFileLink) {
        val json = buildJsonObject {
            put("n", link.n.toString())
            put("fmt", link.format.extension)
            put("lang", link.language)
            put("url", link.url)
            link.page?.let { put("page", it) }
            put("src", link.source)
            put("lic", link.license)
            link.title?.let { put("t", it) }
        }
        preferences.edit().putString(link.vetroId, json.toString()).apply()
    }
}

class BookReaderViewModel(
    val request: BookRequest,
    private val files: BookFilesApi,
    private val store: BookFileStore,
    private val positions: ReadingPositionStore,
    private val links: ReaderLinkMemory,
    private val preferences: DataStore<Preferences>,
    private val background: AppScope,
) : ViewModel() {

    private val mutableState = MutableStateFlow<BookLoad>(BookLoad.Loading())
    val state: StateFlow<BookLoad> = mutableState.asStateFlow()

    val settings: StateFlow<ReaderSettings?> = preferences.data.map(::read)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private var saveJob: Job? = null
    private var pending: (() -> Unit)? = null

    init {
        load()
    }

    fun load() {
        mutableState.value = BookLoad.Loading()
        viewModelScope.launch {
            val remembered = links.get(request.vetroId)
            if (remembered != null && store.cached(remembered) != null && open(remembered)) return@launch
            val available = files.files(request.vetroId)
            if (available == null) {
                mutableState.value = BookLoad.Failed(ReaderFailure.NO_NETWORK)
                return@launch
            }
            if (available.isEmpty()) {
                mutableState.value = BookLoad.Failed(ReaderFailure.NO_TEXT)
                return@launch
            }
            val languages = listOfNotNull(request.language, "en", "ru").distinct()
            // Битая или переехавшая ссылка не повод сдаваться: пробуем следующие по старшинству.
            for (link in BookFilePicker.rank(available, languages).take(MAX_ATTEMPTS)) {
                if (open(link)) return@launch
            }
            mutableState.value = BookLoad.Failed(ReaderFailure.BROKEN)
        }
    }

    private suspend fun open(link: BookFileLink): Boolean {
        return try {
            val file = store.fetch(link) { received, total ->
                val share = total?.takeIf { it > 0 }?.let { (received.toFloat() / it).coerceIn(0f, 1f) }
                mutableState.value = BookLoad.Loading(share)
            }
            val document = BookParser.open(file)
            val start = withContext(Dispatchers.IO) {
                val saved = positions.get(request.vetroId, link.url) ?: positions.latest(request.vetroId)
                saved?.let { ReadingProgress.restore(document, it) } ?: BookPosition.START
            }
            links.put(link)
            mutableState.value = BookLoad.Ready(document, file, link, start)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            store.remove(link)
            false
        }
    }

    /** Место чтения меняется на каждой странице — на диск пишется не чаще раза в секунду. */
    fun onPosition(position: BookPosition) {
        val ready = mutableState.value as? BookLoad.Ready ?: return
        val write = {
            positions.save(
                ReadingProgress.capture(ready.document, request.vetroId, ready.link.url, position, System.currentTimeMillis()),
            )
        }
        pending = write
        saveJob?.cancel()
        saveJob = viewModelScope.launch(Dispatchers.IO) {
            delay(SAVE_DELAY_MS)
            write()
        }
    }

    /** Уход с экрана: дописать место, не дожидаясь паузы. */
    fun flush() {
        val write = pending ?: return
        pending = null
        saveJob?.cancel()
        background.launch { write() }
    }

    override fun onCleared() = flush()

    fun update(change: (ReaderSettings) -> ReaderSettings) {
        viewModelScope.launch {
            preferences.edit { write(it, change(read(it))) }
        }
    }

    private fun read(p: Preferences): ReaderSettings {
        val base = Typography()
        return ReaderSettings(
            theme = p[THEME]?.let { name -> ReaderTheme.entries.firstOrNull { it.name == name } },
            statusBar = p[STATUS_BAR] ?: true,
            flow = if (p[FLOW] == ReaderFlow.SCROLL.name) ReaderFlow.SCROLL else ReaderFlow.PAGE,
            typography = Typography(
                fontSize = (p[FONT_SIZE] ?: base.fontSize).coerceIn(MIN_FONT, MAX_FONT),
                lineHeight = (p[LINE_HEIGHT] ?: base.lineHeight).coerceIn(MIN_LINE, MAX_LINE),
                serif = p[SERIF] ?: base.serif,
                justify = p[JUSTIFY] ?: base.justify,
                hyphens = p[HYPHENS] ?: base.hyphens,
            ),
            brightness = p[BRIGHTNESS]?.coerceIn(0.02f, 1f),
        )
    }

    private fun write(p: MutablePreferences, s: ReaderSettings) {
        s.theme?.let { p[THEME] = it.name }
        p[STATUS_BAR] = s.statusBar
        p[FLOW] = s.flow.name
        p[FONT_SIZE] = s.typography.fontSize
        p[LINE_HEIGHT] = s.typography.lineHeight
        p[SERIF] = s.typography.serif
        p[JUSTIFY] = s.typography.justify
        p[HYPHENS] = s.typography.hyphens
        s.brightness?.let { p[BRIGHTNESS] = it }
    }

    companion object {
        const val MIN_FONT = 13
        const val MAX_FONT = 28
        const val MIN_LINE = 1.2f
        const val MAX_LINE = 2.0f
        private const val MAX_ATTEMPTS = 4
        private const val SAVE_DELAY_MS = 800L

        private val THEME = stringPreferencesKey("reader_theme")
        private val STATUS_BAR = booleanPreferencesKey("reader_status_bar")
        private val FLOW = stringPreferencesKey("reader_flow")
        private val FONT_SIZE = intPreferencesKey("reader_font_size")
        private val LINE_HEIGHT = floatPreferencesKey("reader_line_height")
        private val SERIF = booleanPreferencesKey("reader_serif")
        private val JUSTIFY = booleanPreferencesKey("reader_justify")
        private val HYPHENS = booleanPreferencesKey("reader_hyphens")
        private val BRIGHTNESS = floatPreferencesKey("reader_brightness")
    }
}
