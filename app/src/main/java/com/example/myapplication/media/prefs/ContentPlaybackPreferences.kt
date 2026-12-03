package com.example.myapplication.media.prefs

import android.content.Context
import com.example.myapplication.data.local.JsonMapFileStore
import java.io.File
import kotlinx.serialization.Serializable

/**
 * Что пользователь выбрал при просмотре: озвучку (студию), язык звуковой дорожки и субтитры.
 * null в поле — «не выбирал», а не «выключено»: для субтитров выключение — отдельный флаг.
 */
@Serializable
data class PlaybackChoice(
    val sourceName: String? = null,
    val audioLanguage: String? = null,
    val subtitleLanguage: String? = null,
    val subtitlesOff: Boolean? = null,
    /**
     * Субтитры, сгенерированные на устройстве: [WHISPER_ORIGINAL] — на языке речи, [WHISPER_TRANSLATE_PREFIX] + код —
     * перевод, [WHISPER_OFF] — пользователь их выключил. null — Whisper не выбирался. Только у самого тайтла:
     * «как обычно у таких» для сгенерированных субтитров не бывает.
     */
    val whisperMode: String? = null,
    /** Язык речи для Whisper ([com.example.myapplication.media.subtitles.whisper.WhisperLanguage].name). */
    val whisperSpeech: String? = null,
) {
    /** Поля этого выбора, а где их нет — из [fallback]. */
    fun orElse(fallback: PlaybackChoice?): PlaybackChoice = if (fallback == null) this else PlaybackChoice(
        sourceName = sourceName ?: fallback.sourceName,
        audioLanguage = audioLanguage ?: fallback.audioLanguage,
        subtitleLanguage = subtitleLanguage ?: fallback.subtitleLanguage,
        subtitlesOff = subtitlesOff ?: fallback.subtitlesOff,
        whisperMode = whisperMode,
        whisperSpeech = whisperSpeech,
    )

    /** Код языка перевода из [whisperMode]; null — оригинал, выключено или не выбиралось. */
    val whisperTranslateTo: String?
        get() = whisperMode?.takeIf { it.startsWith(WHISPER_TRANSLATE_PREFIX) }?.removePrefix(WHISPER_TRANSLATE_PREFIX)

    /** Сгенерированные субтитры стоит включить сами на следующей серии. */
    val whisperWanted: Boolean
        get() = whisperMode == WHISPER_ORIGINAL || whisperTranslateTo != null

    companion object {
        const val WHISPER_ORIGINAL = "original"
        const val WHISPER_OFF = "off"
        const val WHISPER_TRANSLATE_PREFIX = "to:"

        fun whisperTranslate(code: String) = WHISPER_TRANSLATE_PREFIX + code
    }
}

/**
 * Предпочтения, которые следуют за контентом, а не за устройством: на аниме — AniLibria без
 * субтитров, на западном сериале — оригинал с русскими субтитрами, на фильмах — оригинал с
 * английскими. Два уровня: конкретный тайтл и тип контента (ANIME / SERIES / MOVIE). Выбор по
 * тайтлу важнее: он точнее, а тип — это «как обычно у таких».
 *
 * Пишется при каждом явном выборе пользователя в плеере — и в тайтл, и в его тип.
 */
class ContentPlaybackPreferences(context: Context) {

    private val store = JsonMapFileStore(
        File(context.filesDir, "content_playback_prefs_v1.json"),
        PlaybackChoice.serializer(),
        TAG,
    )

    /** Итоговый выбор для тайтла: сначала его собственный, недостающее — от типа контента. */
    suspend fun choiceFor(animeId: String, contentType: String): PlaybackChoice {
        store.ensureLoaded()
        val own = store[titleKey(animeId)]
        val byType = store[typeKey(contentType)]
        return (own ?: PlaybackChoice()).orElse(byType)
    }

    suspend fun rememberSource(animeId: String, contentType: String, sourceName: String) =
        update(animeId, contentType) { it.copy(sourceName = sourceName) }

    suspend fun rememberAudio(animeId: String, contentType: String, language: String) =
        update(animeId, contentType) { it.copy(audioLanguage = language) }

    /** [language] null и [off] true — субтитры выключены; язык — включены на этом языке. */
    suspend fun rememberSubtitles(animeId: String, contentType: String, language: String?, off: Boolean) =
        update(animeId, contentType) {
            // Дорожка выбрана вручную — сгенерированные субтитры тайтла больше не включаются сами (иначе два слоя сразу).
            val whisper = if (!off && it.whisperMode != null) PlaybackChoice.WHISPER_OFF else it.whisperMode
            if (off) it.copy(subtitlesOff = true) else it.copy(subtitlesOff = false, subtitleLanguage = language ?: it.subtitleLanguage, whisperMode = whisper)
        }

    /**
     * Сгенерированные субтитры тайтла: [mode] — одно из [PlaybackChoice.WHISPER_ORIGINAL], [PlaybackChoice.WHISPER_OFF]
     * или [PlaybackChoice.whisperTranslate]; [speech] — язык речи. Пишется только в сам тайтл: на другие тайтлы того же
     * типа выбор не переносится. Следующая серия включает те же субтитры сама.
     */
    suspend fun rememberWhisper(animeId: String, mode: String, speech: String? = null) {
        store.ensureLoaded()
        store.update { map ->
            val title = titleKey(animeId)
            val own = map[title] ?: PlaybackChoice()
            map + (title to own.copy(whisperMode = mode, whisperSpeech = speech ?: own.whisperSpeech))
        }
    }

    private suspend fun update(animeId: String, contentType: String, change: (PlaybackChoice) -> PlaybackChoice) {
        store.ensureLoaded()
        store.update { map ->
            val title = titleKey(animeId)
            val type = typeKey(contentType)
            map + (title to change(map[title] ?: PlaybackChoice())) + (type to change(map[type] ?: PlaybackChoice()))
        }
    }

    private fun titleKey(animeId: String) = "title:$animeId"
    private fun typeKey(contentType: String) = "type:$contentType"

    private companion object {
        const val TAG = "ContentPlaybackPrefs"
    }
}
