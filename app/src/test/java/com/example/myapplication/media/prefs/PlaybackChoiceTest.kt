package com.example.myapplication.media.prefs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackChoiceTest {

    @Test
    fun `title choice wins, missing fields come from the content type`() {
        val title = PlaybackChoice(sourceName = "AniLibria", subtitlesOff = true)
        val type = PlaybackChoice(sourceName = "AniDUB", audioLanguage = "ja", subtitleLanguage = "ru", subtitlesOff = false)

        val merged = title.orElse(type)

        assertEquals("AniLibria", merged.sourceName)
        assertEquals("ja", merged.audioLanguage)
        assertEquals("ru", merged.subtitleLanguage)
        assertEquals(true, merged.subtitlesOff)
    }

    @Test
    fun `nothing chosen stays nothing`() {
        assertEquals(PlaybackChoice(), PlaybackChoice().orElse(null))
    }

    @Test
    fun `generated subtitles remember their translation and speech language`() {
        val choice = PlaybackChoice(whisperMode = PlaybackChoice.whisperTranslate("he"), whisperSpeech = "AUTO")
        assertEquals("he", choice.whisperTranslateTo)
        assertTrue(choice.whisperWanted)
        assertTrue(PlaybackChoice(whisperMode = PlaybackChoice.WHISPER_ORIGINAL).whisperWanted)
        assertNull(PlaybackChoice(whisperMode = PlaybackChoice.WHISPER_ORIGINAL).whisperTranslateTo)
    }

    @Test
    fun `switched off or never chosen generated subtitles are not started by themselves`() {
        assertFalse(PlaybackChoice(whisperMode = PlaybackChoice.WHISPER_OFF).whisperWanted)
        assertFalse(PlaybackChoice().whisperWanted)
    }

    @Test
    fun `generated subtitles belong to the title only, the content type never lends them`() {
        val own = PlaybackChoice(whisperMode = PlaybackChoice.whisperTranslate("de"), whisperSpeech = "RU")
        val type = PlaybackChoice(whisperMode = PlaybackChoice.WHISPER_ORIGINAL, whisperSpeech = "EN", audioLanguage = "ja")
        val merged = own.orElse(type)
        assertEquals("de", merged.whisperTranslateTo)
        assertEquals("RU", merged.whisperSpeech)
        assertEquals("ja", merged.audioLanguage)
        // У тайтла Whisper не выбирался — «как у типа» не наследуется.
        assertFalse(PlaybackChoice(audioLanguage = "ru").orElse(type).whisperWanted)
    }

    @Test
    fun `old prefs files without whisper fields still load`() {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val choice = json.decodeFromString(PlaybackChoice.serializer(), """{"sourceName":"AniLibria","subtitlesOff":false}""")
        assertEquals("AniLibria", choice.sourceName)
        assertNull(choice.whisperMode)
    }
}
