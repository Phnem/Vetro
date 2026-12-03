package com.example.myapplication.media.subtitles.translation

import com.example.myapplication.media.subtitles.whisper.SubtitleCue
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Переводит одну цельную фразу с английского на выбранный язык. Всё считается на устройстве. */
fun interface PhraseTranslator {
    suspend fun translate(text: String): String

    companion object {
        /** Целевой язык — английский: его уже дала задача Whisper «translate», переводить нечего. */
        val Identity = PhraseTranslator { it }
    }
}

/**
 * Перевод английских реплик Whisper: реплики склеиваются в предложения ([SentenceMerger.group]), переводчик видит
 * только целые предложения, результат раскладывается обратно по исходным временным окнам.
 */
suspend fun translateCues(cues: List<SubtitleCue>, translator: PhraseTranslator): List<SubtitleCue> =
    SentenceMerger.group(cues).flatMap { group ->
        val translated = translator.translate(group.text)
        SentenceMerger.redistribute(group, translated)
    }

/**
 * Переводчики на устройстве по языкам. Модель открывается при первом переводе, живёт, пока идёт распознавание
 * серии, и закрывается через [IDLE_MS] простоя: пакет занимает сотни мегабайт памяти.
 */
class SubtitleTranslationService(
    private val packs: TranslationPackStore,
    private val scope: CoroutineScope,
    private val threads: Int = 4,
    private val open: (File, Int) -> MarianTranslator = { dir, n -> MarianTranslator.open(dir, n) },
) {
    private class Loaded(val packId: String, val translator: MarianTranslator)

    private val lock = Mutex()
    private var current: Loaded? = null
    private var idle: Job? = null

    /** Пакет языка скачан и готов — переводчик; иначе null. */
    fun translatorFor(language: String): PhraseTranslator? {
        // Английский — родной язык задачи Whisper «translate»: пакет не нужен, перевод готов сразу.
        if (language == ENGLISH) return PhraseTranslator.Identity
        val ref = packs.refOf(language) ?: return null
        val dir = packs.readyDir(ref.pack) ?: return null
        return PhraseTranslator { text -> tidy(language, translate(ref, dir, text)) }
    }

    /** Версия пакета языка для ключа кэша субтитров: новый пакет — новый перевод. */
    fun versionOf(language: String): String? {
        if (language == ENGLISH) return "whisper"
        val ref = packs.refOf(language) ?: return null
        return packs.manifest.value?.packs?.get(ref.pack)?.sha256?.take(VERSION_CHARS)
    }

    private suspend fun translate(ref: LanguageRef, dir: File, text: String): String = lock.withLock {
        val loaded = current?.takeIf { it.packId == ref.pack } ?: run {
            current?.translator?.close()
            current = null
            withContext(Dispatchers.IO) { Loaded(ref.pack, open(dir, threads)) }.also { current = it }
        }
        scheduleClose()
        withContext(Dispatchers.Default) { loaded.translator.translate(text, ref.token) }
    }

    private fun scheduleClose() {
        idle?.cancel()
        idle = scope.launch {
            delay(IDLE_MS)
            lock.withLock {
                current?.translator?.close()
                current = null
            }
        }
    }

    companion object {
        const val IDLE_MS = 60_000L
        private const val VERSION_CHARS = 8

        /** Язык, который Whisper выдаёт сам: без языкового пакета. */
        const val ENGLISH = "en"

        /** Японская модель Opus-MT отдаёт слова через пробел («わたし は あなた が»): между знаками письма пробел лишний. */
        private const val JA = "\\u3040-\\u30FF\\u4E00-\\u9FFF\\u3001\\u3002\\uFF01\\uFF1F"
        private val JAPANESE_GAP = Regex("(?<=[$JA])\\s+(?=[$JA])")

        /** Правки вывода модели по языку; для остальных языков текст не трогаем. */
        fun tidy(language: String, text: String): String =
            if (language == "ja") JAPANESE_GAP.replace(text, "").trim() else text.trim()
    }
}
