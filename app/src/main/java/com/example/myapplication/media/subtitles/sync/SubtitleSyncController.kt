package com.example.myapplication.media.subtitles.sync

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.MediaSource
import com.example.myapplication.media.source.VetroSubtitleTrack
import com.example.myapplication.media.subtitles.cloud.CloudSubtitleService
import com.example.myapplication.media.subtitles.whisper.AudioExtractor
import com.example.myapplication.media.subtitles.whisper.SubtitleCue
import java.io.File
import java.net.URI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/**
 * Состояние проверки синхронизации в меню «Субтитры». [keys] — номера дорожек плеера, к которым оно
 * относится (число после `opensubtitles:`): меню показывает его только на этих дорожках, на других
 * начинается с чистого листа.
 */
sealed interface SyncState {
    val keys: Set<Long>

    data object Idle : SyncState {
        override val keys: Set<Long> = emptySet()
    }

    data class Checking(override val keys: Set<Long>, val percent: Int) : SyncState

    data class Done(override val keys: Set<Long>, val verdict: SyncVerdict) : SyncState

    /** Файл или звук прочитать не удалось. */
    data class Failed(override val keys: Set<Long>) : SyncState

    /** Исправленная копия включена; оригинал остаётся в плеере, [originalId] — чтобы вернуться к нему. */
    data class Applied(override val keys: Set<Long>, val originalId: String) : SyncState
}

/** Номер дорожки в плеере: цифры после `opensubtitles:` в её id. */
fun syncKeyOf(trackId: String?): Long? =
    trackId?.substringAfter(VetroSubtitleTrack.USER_ADDED_PREFIX, "")?.takeWhile(Char::isDigit)?.toLongOrNull()

/** Исправленная копия получает номер оригинала плюс этот сдвиг: он не пересекается ни с файлами OpenSubtitles, ни с облачным переводом. */
internal const val SYNCED_KEY_SHIFT = 50_000_000_000L

/**
 * Проверка и исправление синхронизации выбранной дорожки (файл OpenSubtitles, Wyzie или облачный перевод).
 * Звук берётся тем же [AudioExtractor], что у Whisper; исправление пишется в НОВЫЙ файл `sync-<номер>.srt` и
 * подключается как отдельная дорожка, так что оригинал не теряется и возврат к нему — один пункт меню.
 * Дорожки, которые пришли с видео, и сгенерированные Whisper не проверяются: их время уже по этому звуку.
 */
@OptIn(UnstableApi::class)
class SubtitleSyncController(
    private val extractor: AudioExtractor,
    private val dir: File,
    private val analyzer: SubtitleSyncAnalyzer = SubtitleSyncAnalyzer(),
) {
    private val mutableState = MutableStateFlow<SyncState>(SyncState.Idle)
    val state: StateFlow<SyncState> = mutableState

    private var job: Job? = null
    private var subject: Subject? = null

    private class Subject(val track: VetroSubtitleTrack, val key: Long, val cues: List<SubtitleCue>, val verdict: SyncVerdict)

    fun check(scope: CoroutineScope, track: VetroSubtitleTrack, mediaItem: MediaItem, sourceFactory: MediaSource.Factory, durationMs: Long) {
        val key = syncKeyOf(track.id) ?: return
        val keys = setOf(key)
        job?.cancel()
        mutableState.value = SyncState.Checking(keys, 0)
        job = scope.launch {
            val cues = withContext(Dispatchers.IO) { runCatching { parseSubtitleCues(readText(track)) }.getOrNull() }
            if (cues.isNullOrEmpty()) {
                mutableState.value = SyncState.Failed(keys)
                return@launch
            }
            val report = try {
                analyzer.analyze(
                    cues, durationMs,
                    audio = { from, to -> extractor.extract(mediaItem, sourceFactory, from, to) },
                    onProgress = { mutableState.value = SyncState.Checking(keys, it) },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.value = SyncState.Failed(keys)
                return@launch
            }
            subject = Subject(track, key, cues, report.verdict)
            mutableState.value = SyncState.Done(keys, report.verdict)
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        mutableState.value = SyncState.Idle
    }

    /**
     * Пишет исправленную копию и возвращает дорожку для плеера; null — исправлять нечего (проверка не
     * найдена или вердикт не «сдвиг»). Состояние становится [SyncState.Applied].
     */
    suspend fun apply(ru: Boolean): VetroSubtitleTrack? {
        val subject = subject ?: return null
        val fix = (subject.verdict as? SyncVerdict.NeedsFix)?.correction ?: return null
        val key = subject.key + SYNCED_KEY_SHIFT
        val file = File(dir, "sync-$key.srt")
        withContext(Dispatchers.IO) {
            dir.mkdirs()
            file.writeText(fix.applyTo(subject.cues), Charsets.UTF_8)
        }
        val synced = VetroSubtitleTrack(
            url = file.toURI().toString(),
            lang = subject.track.lang,
            mimeType = "application/x-subrip",
            id = "${VetroSubtitleTrack.USER_ADDED_PREFIX}$key",
            label = listOfNotNull(subject.track.label, if (ru) "синхр." else "synced").joinToString(" · "),
        )
        mutableState.value = SyncState.Applied(setOf(subject.key, key), subject.track.id.orEmpty())
        return synced
    }

    /** Возвращает id исходной дорожки (её нужно включить) и делает состояние снова «проверено, можно исправить». */
    fun revert(): String? {
        val applied = mutableState.value as? SyncState.Applied ?: return null
        val subject = subject ?: return null
        mutableState.value = SyncState.Done(setOf(subject.key), subject.verdict)
        return applied.originalId
    }

    private fun readText(track: VetroSubtitleTrack): String {
        val uri = URI(track.url)
        require(uri.scheme == "file") { "не файл: ${track.url}" }
        return CloudSubtitleService.decode(File(uri).readBytes(), track.lang)
    }
}
