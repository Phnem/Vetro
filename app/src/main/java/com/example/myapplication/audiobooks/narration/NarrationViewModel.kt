package com.example.myapplication.audiobooks.narration

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.example.myapplication.audiobooks.playback.AudiobookLauncher
import com.example.myapplication.utils.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class NarrationUiState(
    val open: Boolean = false,
    /** Открыт мастер подключения ключа поверх озвучки. */
    val connecting: Boolean = false,
    val loading: Boolean = false,
    val text: NarrationTextResult? = null,
    val engines: List<NarrationEngine> = emptyList(),
    val hasAnyKey: Boolean = false,
    val engine: NarrationEngine? = null,
    val voice: String = "",
    val launchFailed: Boolean = false,
)

/** Озвучка одной книги на её странице. */
@UnstableApi
class NarrationViewModel(
    private val workId: String,
    private val manager: NarrationManager,
    private val launcher: AudiobookLauncher,
) : ViewModel() {

    private val _state = MutableStateFlow(NarrationUiState())
    val state: StateFlow<NarrationUiState> = _state.asStateFlow()

    val job: StateFlow<NarrationJob?> = manager.jobs
        .map { it[workId] }
        .stateIn(viewModelScope, SharingStarted.Eagerly, manager.jobs.value[workId])

    private var textJob: Job? = null

    /** [vetroId] — книга каталога с текстом, если такая нашлась. */
    fun open(vetroId: String?, preferredLanguage: String) {
        _state.update { it.copy(open = true, launchFailed = false) }
        refreshKeys()
        val current = _state.value
        if (job.value == null && !current.loading && current.text !is NarrationTextResult.Ready && vetroId != null) {
            loadText { manager.catalogText(vetroId, preferredLanguage) }
        }
    }

    fun close() = _state.update { it.copy(open = false) }

    fun pick(uri: Uri) = loadText { manager.pickedText(uri) }

    private fun loadText(load: suspend () -> NarrationTextResult) {
        textJob?.cancel()
        _state.update { it.copy(loading = true, text = null) }
        textJob = viewModelScope.launch {
            val result = runSuspendCatching { load() }.getOrDefault(NarrationTextResult.Unreadable)
            _state.update { it.copy(loading = false, text = result) }
        }
    }

    fun connectKey() = _state.update { it.copy(open = false, connecting = true) }

    fun keyConnected() {
        _state.update { it.copy(connecting = false, open = true) }
        refreshKeys()
    }

    /** Ключи читаются из шифрованного хранилища — не на главном потоке. */
    private fun refreshKeys() {
        viewModelScope.launch {
            val (engines, any) = withContext(Dispatchers.IO) { manager.routes().keys.toList() to manager.hasAnyKey() }
            _state.update { s ->
                val engine = s.engine?.takeIf { it in engines } ?: engines.firstOrNull()
                s.copy(engines = engines, hasAnyKey = any, engine = engine, voice = voiceFor(engine, s.voice))
            }
        }
    }

    fun selectEngine(engine: NarrationEngine) =
        _state.update { it.copy(engine = engine, voice = voiceFor(engine, it.voice)) }

    fun selectVoice(voice: String) = _state.update { it.copy(voice = voice) }

    private fun voiceFor(engine: NarrationEngine?, current: String): String {
        val voices = engine?.let(NarrationVoices::of).orEmpty()
        return voices.firstOrNull { it.id == current }?.id ?: voices.firstOrNull()?.id.orEmpty()
    }

    fun start(target: NarrationTarget) {
        val s = _state.value
        val text = s.text as? NarrationTextResult.Ready ?: return
        val engine = s.engine ?: return
        viewModelScope.launch {
            if (!manager.start(target, text, engine, s.voice)) refreshKeys()
        }
    }

    fun resume() {
        viewModelScope.launch(Dispatchers.IO) { manager.resume(workId) }
    }

    fun remove() {
        viewModelScope.launch {
            manager.remove(workId)
            _state.update { it.copy(open = false, text = null) }
        }
    }

    fun listen() {
        val ready = job.value?.let(manager::opened) ?: return
        viewModelScope.launch {
            val started = launcher.playLocal(ready) == AudiobookLauncher.Result.Started
            _state.update { it.copy(open = !started, launchFailed = !started) }
        }
    }
}
