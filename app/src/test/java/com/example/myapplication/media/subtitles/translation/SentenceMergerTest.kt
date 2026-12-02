package com.example.myapplication.media.subtitles.translation

import com.example.myapplication.media.subtitles.whisper.SubtitleCue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SentenceMergerTest {
    private fun cue(start: Long, end: Long, text: String) = SubtitleCue(start, end, text)

    @Test
    fun `fragments of one sentence are glued, the period closes it`() {
        val cues = listOf(
            cue(0, 1_500, "If you had told me last year"),
            cue(1_600, 3_000, "that I would be standing here,"),
            cue(3_100, 4_200, "I would not have believed you."),
            cue(4_300, 5_000, "Well."),
        )
        val groups = SentenceMerger.group(cues)
        assertEquals(2, groups.size)
        assertEquals("If you had told me last year that I would be standing here, I would not have believed you.", groups[0].text)
        assertEquals(3, groups[0].cues.size)
        assertEquals("Well.", groups[1].text)
    }

    @Test
    fun `a long pause closes a sentence without punctuation`() {
        val cues = listOf(cue(0, 1_000, "and then"), cue(5_000, 6_000, "we left"))
        assertEquals(2, SentenceMerger.group(cues).size)
    }

    @Test
    fun `size caps split a run that never ends`() {
        val cues = (0 until 40).map { cue(it * 1_000L, it * 1_000L + 900, "word number $it goes on") }
        val groups = SentenceMerger.group(cues)
        assertTrue(groups.size > 1)
        assertTrue(groups.all { it.text.length <= SentenceMerger.MAX_CHARS })
        assertEquals(cues.size, groups.sumOf { it.cues.size })
    }

    @Test
    fun `blank cues are dropped and a closing quote still ends the sentence`() {
        val groups = SentenceMerger.group(listOf(cue(0, 500, "  "), cue(600, 1_500, "\"Go away.\""), cue(1_600, 2_000, "Fine")))
        assertEquals(listOf("\"Go away.\"", "Fine"), groups.map { it.text })
    }

    @Test
    fun `translation is laid back onto the original windows`() {
        val group = SentenceGroup(
            listOf(cue(0, 1_500, "If you had told me last year"), cue(1_600, 3_000, "that I would be standing here,"), cue(3_100, 4_200, "I would not have believed you.")),
        )
        val result = SentenceMerger.redistribute(group, "Если бы ты сказал мне в прошлом году, что я буду стоять здесь, я бы тебе не поверил.")
        assertEquals(group.cues.map { it.startMs to it.endMs }, result.map { it.startMs to it.endMs })
        assertEquals(
            "Если бы ты сказал мне в прошлом году, что я буду стоять здесь, я бы тебе не поверил.",
            result.joinToString(" ") { it.text },
        )
        assertTrue("граница встала на запятой", result[0].text.endsWith(","))
    }

    @Test
    fun `single cue keeps its window, empty translation keeps the original`() {
        val group = SentenceGroup(listOf(cue(10, 20, "Hello.")))
        assertEquals(listOf(cue(10, 20, "Привет.")), SentenceMerger.redistribute(group, "Привет."))
        assertEquals(group.cues, SentenceMerger.redistribute(group, "  "))
    }

    @Test
    fun `text without spaces is split by characters and every piece is kept`() {
        val group = SentenceGroup(listOf(cue(0, 1_000, "Please wait a moment"), cue(1_000, 2_000, "I will be right back.")))
        val result = SentenceMerger.redistribute(group, "少々お待ちください、すぐ戻ります。")
        assertEquals(2, result.size)
        assertEquals("少々お待ちください、すぐ戻ります。", result.joinToString("") { it.text })
    }
}
