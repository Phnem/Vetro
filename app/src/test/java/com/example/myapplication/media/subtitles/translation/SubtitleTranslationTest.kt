package com.example.myapplication.media.subtitles.translation

import com.example.myapplication.media.subtitles.whisper.SubtitleCue
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleTranslationTest {
    @Test
    fun `japanese loses the spaces between its own characters but keeps latin words apart`() {
        assertEquals("わたしはあなたがたに、ここにはいった。", SubtitleTranslationService.tidy("ja", "わたし は あなた がた に 、 ここ に は い っ た 。"))
        assertEquals("Senpai は強い", SubtitleTranslationService.tidy("ja", "Senpai は 強 い"))
        assertEquals("Hello big world", SubtitleTranslationService.tidy("ja", "Hello big world"))
    }

    @Test
    fun `other languages are only trimmed`() {
        assertEquals("ich bin da", SubtitleTranslationService.tidy("de", "  ich bin da "))
    }

    @Test
    fun `translateCues sends whole sentences and keeps the cue windows`() = runBlocking {
        val seen = mutableListOf<String>()
        val cues = listOf(SubtitleCue(0, 1_000, "Come here"), SubtitleCue(1_100, 2_000, "right now."), SubtitleCue(5_000, 6_000, "Go."))
        val result = translateCues(cues) { text -> seen += text; text.uppercase() }
        assertEquals(listOf("Come here right now.", "Go."), seen)
        assertEquals(listOf(0L, 1_100L, 5_000L), result.map { it.startMs })
        assertEquals("COME HERE RIGHT NOW. GO.", result.joinToString(" ") { it.text })
    }
}
