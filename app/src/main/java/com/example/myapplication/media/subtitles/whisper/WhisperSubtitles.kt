package com.example.myapplication.media.subtitles.whisper

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.MediaSource
import com.example.myapplication.media.subtitles.translation.PhraseTranslator
import com.example.myapplication.media.subtitles.translation.translateCues
import com.example.myapplication.network.AppJson
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable
data class SubtitleCue(val startMs: Long, val endMs: Long, val text: String)

data class Transcription(val language: String?, val cues: List<SubtitleCue>)

/** Язык распознавания: вручную или определить по речи. */
enum class WhisperLanguage(val code: String?) { AUTO(null), RU("ru"), EN("en") }

/**
 * Распознавание речи на устройстве (whisper.cpp). [isAvailable] — нативная библиотека есть в сборке и
 * загрузилась; без неё Whisper в меню честно недоступен.
 */
interface SpeechEngine {
    val isAvailable: Boolean

    /** [pcm] — 16 кГц моно; метки времени — от начала [pcm]. [onProgress] — 0..100. */
    suspend fun transcribe(model: File, pcm: FloatArray, language: String?, threads: Int, onProgress: (Int) -> Unit): Transcription

    /**
     * Пословно: каждая реплика — одно слово со своими метками. Нужна выравниванию с текстом книги;
     * движок, который так не умеет, отдаёт фразы.
     */
    suspend fun transcribeWords(model: File, pcm: FloatArray, language: String?, threads: Int): Transcription =
        transcribe(model, pcm, language, threads) {}

    /**
     * Задача Whisper «translate»: речь на любом языке выходит английским текстом. Из него переводчик
     * субтитров делает целевой язык. Движок без такой задачи отдаёт null.
     */
    suspend fun transcribeToEnglish(model: File, pcm: FloatArray, language: String?, threads: Int, onProgress: (Int) -> Unit): Transcription? = null
}

/** Готовые субтитры на диске: повторное открытие серии не распознаёт заново. */
@Serializable
data class CachedTranscript(
    val model: String,
    val language: String?,
    val detectedLanguage: String? = null,
    /** Уже распознанные диапазоны видео, [start, end) в мс. */
    val covered: List<List<Long>> = emptyList(),
    val cues: List<SubtitleCue> = emptyList(),
)

class WhisperSubtitleCache(private val dir: File) {
    private fun file(key: String) = File(dir, sha1(key) + ".json")

    fun load(key: String): CachedTranscript? = runCatching {
        file(key).takeIf(File::isFile)?.readText()?.let { AppJson.decodeFromString(CachedTranscript.serializer(), it) }
    }.getOrNull()

    fun save(key: String, transcript: CachedTranscript) {
        dir.mkdirs()
        val tmp = File(dir, sha1(key) + ".tmp")
        tmp.writeText(AppJson.encodeToString(CachedTranscript.serializer(), transcript))
        // renameTo не заменяет существующий файл на части файловых систем — кэш застрял бы на первом куске.
        java.nio.file.Files.move(
            tmp.toPath(), file(key).toPath(),
            java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
        )
    }

    fun clear() {
        dir.listFiles()?.forEach(File::delete)
    }

    private fun sha1(text: String) = MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}

enum class WhisperStatus { RUNNING, DONE, STOPPED, FAILED }

data class WhisperProgress(
    val status: WhisperStatus,
    val cues: List<SubtitleCue>,
    val coveredMs: Long,
    val durationMs: Long,
    val detectedLanguage: String?,
    /** Распознавание медленнее самого видео — стоит предложить модель полегче. */
    val slowerThanRealTime: Boolean = false,
    /** Уже распознанные диапазоны видео, [start, end) в мс: по ним плеер понимает, что на текущем месте субтитры ещё готовятся. */
    val covered: List<List<Long>> = emptyList(),
) {
    /** Место [positionMs] уже распознано (реплики там есть, если была речь). */
    fun covers(positionMs: Long): Boolean = covered.any { positionMs >= it[0] && positionMs < it[1] }
}

/**
 * Что распознавать. [key] — серия + озвучка (разные озвучки — разная речь) + язык + модель;
 * [fromMs] — с какого места начинать: сначала то, что пользователь сейчас смотрит; [recognizer] —
 * модель на устройстве или облако (см. [SpeechRouter]).
 */
@OptIn(UnstableApi::class)
data class WhisperRequest(
    val key: String,
    val mediaItem: MediaItem,
    val sourceFactory: MediaSource.Factory,
    val durationMs: Long,
    val fromMs: Long,
    val language: WhisperLanguage,
    val recognizer: Recognizer,
    /**
     * Перевод субтитров: Whisper выдаёт английский, [translation] делает из него целевой язык (на
     * устройстве, предложениями целиком). null — обычные субтитры на языке речи.
     */
    val translation: PhraseTranslator? = null,
    /** Где сейчас просмотр (мс): следующий кусок берётся оттуда, а не с места запуска. null — всегда с [fromMs]. */
    val playhead: (suspend () -> Long)? = null,
)

/**
 * Фоновое распознавание кусками по минуте: звук куска → Whisper → реплики с метками от начала видео →
 * кэш на диске. Начинает с текущего места и идёт к концу, потом дочитывает начало; уже распознанное
 * пропускает. Интерфейс плеера не ждёт — реплики появляются по мере готовности.
 */
@OptIn(UnstableApi::class)
class WhisperSubtitleManager(
    /** Звук диапазона [start, end) видео, 16 кГц моно (в приложении — [AudioExtractor]). */
    private val extract: suspend (WhisperRequest, LongRange) -> FloatArray,
    private val cache: WhisperSubtitleCache,
    private val scope: CoroutineScope,
    private val threads: Int,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private val progress = MutableStateFlow<Map<String, WhisperProgress>>(emptyMap())
    private val jobs = mutableMapOf<String, Job>()

    fun progress(key: String): Flow<WhisperProgress?> = progress.map { it[key] }

    /** Готовое из кэша (без запуска распознавания). */
    fun cached(key: String, durationMs: Long): WhisperProgress? = cache.load(key)?.let { c ->
        val covered = c.covered.sumOf { it[1] - it[0] }
        WhisperProgress(
            status = if (covered >= durationMs - CHUNK_MS / 2) WhisperStatus.DONE else WhisperStatus.STOPPED,
            cues = c.cues,
            coveredMs = covered,
            durationMs = durationMs,
            detectedLanguage = c.detectedLanguage,
            covered = c.covered,
        )
    }

    @Synchronized
    fun start(request: WhisperRequest) {
        if (jobs[request.key]?.isActive == true) return
        jobs[request.key] = scope.launch(Dispatchers.Default) { run(request) }
    }

    @Synchronized
    fun stop(key: String) {
        jobs.remove(key)?.cancel()
        // Законченное (DONE, FAILED) остановкой не становится: меню по статусу решает, показывать или запускать.
        progress.update { all -> all[key]?.takeIf { it.status == WhisperStatus.RUNNING }?.let { all + (key to it.copy(status = WhisperStatus.STOPPED)) } ?: all }
    }

    private suspend fun run(r: WhisperRequest) {
        var transcript = cache.load(r.key) ?: CachedTranscript(r.recognizer.id, r.language.code)
        fun emit(status: WhisperStatus, slow: Boolean = false) = progress.update {
            it + (r.key to WhisperProgress(status, transcript.cues, transcript.covered.sumOf { c -> c[1] - c[0] }, r.durationMs, transcript.detectedLanguage, slow, transcript.covered))
        }
        emit(WhisperStatus.RUNNING)
        var slow = false
        try {
            var step = 0
            var lastCostMs = 0L
            while (scope.isActive) {
                // Каждый кусок берётся от текущего места просмотра: пока считался прошлый, видео ушло вперёд.
                val head = r.playhead?.invoke() ?: r.fromMs
                val chunk = nextChunk(r.durationMs, head, transcript.covered.map { it[0] until it[1] }, step, lastCostMs) ?: break
                if (chunk.first >= head) step++
                val started = nowMs()
                val pcm = extract(r, chunk)
                val language = r.language.code ?: transcript.detectedLanguage
                val result = withContext(Dispatchers.Default) {
                    if (r.translation != null) {
                        // Нет задачи «translate» (облако, чужой движок) — честный сбой, а не молча исходный язык.
                        r.recognizer.transcribeToEnglish(pcm, language, threads) ?: error("recognizer cannot translate")
                    } else {
                        r.recognizer.transcribe(pcm, language, threads)
                    }
                }
                val english = result.cues
                    .filter { it.text.isNotBlank() && it.text.trim() !in NOISE }
                    .map { it.copy(startMs = it.startMs + chunk.first, endMs = (it.endMs + chunk.first).coerceAtMost(chunk.last + 1)) }
                // Английский уже есть: задача Whisper «translate» отдаёт его сама, второй перевод не нужен.
                val shifted = if (r.translation != null && r.translation !== PhraseTranslator.Identity) translateCues(english, r.translation) else english
                transcript = transcript.copy(
                    detectedLanguage = transcript.detectedLanguage ?: result.language,
                    covered = mergeRanges(transcript.covered + listOf(listOf(chunk.first, chunk.last + 1))),
                    cues = (transcript.cues.filterNot { it.startMs in chunk } + shifted).sortedBy { it.startMs },
                )
                cache.save(r.key, transcript)
                // Короткие первые куски стоят дороже своей длины (загрузка модели, окно Whisper в 30 с): на скорость по ним не судим.
                lastCostMs = nowMs() - started
                slow = slow || (chunk.last + 1 - chunk.first >= SLOW_CHECK_MIN_MS && lastCostMs > (chunk.last + 1 - chunk.first))
                emit(WhisperStatus.RUNNING, slow)
            }
            emit(WhisperStatus.DONE, slow)
        } catch (e: CancellationException) {
            emit(WhisperStatus.STOPPED, slow)
            throw e
        } catch (e: Exception) {
            emit(WhisperStatus.FAILED, slow)
        }
    }

    companion object {
        const val CHUNK_MS = 60_000L

        /**
         * Первые куски от места просмотра: короткие, чтобы субтитры появились почти сразу, и растущие до [CHUNK_MS].
         * Окно Whisper — 30 с, поэтому рост упирается в него: 8, 12, 20, 30, 45, дальше обычные минутные.
         */
        val RAMP_MS = longArrayOf(8_000, 12_000, 20_000, 30_000, 45_000)

        private const val SLOW_CHECK_MIN_MS = 30_000L

        /** Служебные метки Whisper вместо речи. */
        private val NOISE = setOf("[BLANK_AUDIO]", "[МУЗЫКА]", "[Музыка]", "[Music]", "[MUSIC]", "(music)")

        /** Верхняя граница роста куска от цены прошлого — чтобы один вызов не держал движок слишком долго. */
        private const val MAX_ADAPTIVE_MS = 90_000L

        /**
         * Следующий кусок от текущего места [headMs]. Кусок стоит почти фиксированное время (окно Whisper в 30 с),
         * а видео за это время уходит вперёд, поэтому длина не меньше 1,5 цены прошлого куска ([lastCostMs]):
         * иначе мелкие куски никогда не догонят просмотр. null — всё распознано.
         */
        fun nextChunk(durationMs: Long, headMs: Long, covered: List<LongRange>, step: Int, lastCostMs: Long): LongRange? {
            val minLen = (lastCostMs * 3 / 2).coerceIn(0L, MAX_ADAPTIVE_MS)
            val ramp = RAMP_MS.drop(step).map { maxOf(it, minLen) }.toLongArray()
            return progressivePlan(durationMs, headMs, covered, ramp, maxOf(CHUNK_MS, minLen)).firstOrNull()
        }

        /**
         * Куски для распознавания: от [fromMs] к концу — сначала короткие по [ramp], потом по [chunkMs]; затем начало до
         * [fromMs] обычными кусками. Уже распознанное ([covered]) пропускается, кусок не залезает на него.
         */
        fun progressivePlan(
            durationMs: Long,
            fromMs: Long,
            covered: List<LongRange>,
            ramp: LongArray = RAMP_MS,
            chunkMs: Long = CHUNK_MS,
        ): List<LongRange> {
            if (durationMs <= 0) return emptyList()
            val start = fromMs.coerceIn(0, durationMs - 1)
            val done = mergeRanges(covered.map { listOf(it.first, it.last + 1) })
            // Свободные участки видео [from, to).
            val free = mutableListOf<LongRange>()
            var cursor = 0L
            for (range in done) {
                if (range[0] > cursor) free += cursor until minOf(range[0], durationMs)
                cursor = maxOf(cursor, range[1])
            }
            if (cursor < durationMs) free += cursor until durationMs
            val plan = mutableListOf<LongRange>()
            var step = 0
            fun slice(from: Long, to: Long, ramped: Boolean) {
                var pos = from
                while (pos < to) {
                    val size = if (ramped && step < ramp.size) ramp[step] else chunkMs
                    val end = minOf(to, pos + size)
                    plan += pos until end
                    pos = end
                    if (ramped) step++
                }
            }
            for (gap in free) if (gap.last + 1 > start) slice(maxOf(gap.first, start), gap.last + 1, ramped = true)
            for (gap in free) if (gap.first < start) slice(gap.first, minOf(gap.last + 1, start), ramped = false)
            return plan
        }

        fun mergeRanges(ranges: List<List<Long>>): List<List<Long>> {
            val sorted = ranges.sortedBy { it[0] }
            val out = mutableListOf<MutableList<Long>>()
            for (r in sorted) {
                val last = out.lastOrNull()
                if (last != null && r[0] <= last[1]) last[1] = maxOf(last[1], r[1]) else out += mutableListOf(r[0], r[1])
            }
            return out
        }
    }
}
