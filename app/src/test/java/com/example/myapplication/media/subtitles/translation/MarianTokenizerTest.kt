package com.example.myapplication.media.subtitles.translation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarianTokenizerTest {
    /** Игрушечный словарь: «▁wor»+«ld» (−3,5 вместе) против цельного «▁world» (−4,0), языковой токен и служебные id. */
    private val json = """
        {"source": [["▁hello", -3.0], ["▁world", -4.0], ["▁wor", -2.0], ["ld", -1.5], ["▁", -2.0], ["h", -9.0], ["!", -3.5], ["▁hi", -3.0]],
         "target": [],
         "vocab": {"</s>": 0, "<unk>": 1, "<pad>": 2, "▁hello": 3, "▁world": 4, "▁wor": 5, "ld": 6, "▁": 7, "h": 8, "!": 9, "▁hi": 10, ">>pol<<": 11, "▁cześć": 12, "▁świat": 13}}
    """.trimIndent()
    private val meta = MarianMeta(pad = 2, eos = 0, unk = 1, decoderStart = 2)
    private val tokenizer = MarianTokenizer.parse(json, meta)

    @Test
    fun `viterbi picks the chain with the best total score`() {
        assertEquals(listOf(3, 5, 6, 0), tokenizer.encode("hello world").toList())
        assertEquals(listOf(10, 0), tokenizer.encode("hi").toList())
    }

    @Test
    fun `text is trimmed, spaces collapse and NFKC folds compatibility forms`() {
        assertEquals(tokenizer.encode("hello world").toList(), tokenizer.encode("  hello \n  world ").toList())
        // «ｈｅｌｌｏ» (полноширинные) после NFKC — обычное «hello».
        assertEquals(listOf(3, 0), tokenizer.encode("ｈｅｌｌｏ").toList())
    }

    @Test
    fun `target language token goes first and is not segmented`() {
        assertEquals(listOf(11, 3, 0), tokenizer.encode(">>pol<< hello").toList())
        assertEquals(listOf(11, 3, 0), tokenizer.encode("  >>pol<<hello").toList())
    }

    @Test
    fun `a character outside the table becomes unk and the rest is still split`() {
        val ids = tokenizer.encode("hello ж")
        assertEquals(3, ids.first())
        assertTrue("неизвестный символ — <unk>", 1 in ids.toList())
        assertEquals(0, ids.last())
    }

    @Test
    fun `decode drops service and language tokens and turns the underscore mark into spaces`() {
        assertEquals("cześć świat", tokenizer.decode(listOf(12, 13, 0)))
        assertEquals("cześć", tokenizer.decode(listOf(11, 2, 12, 1, 0)))
        assertEquals("", tokenizer.decode(emptyList()))
    }

    @Test
    fun `empty text is only the end token`() {
        assertEquals(listOf(0), tokenizer.encode("   ").toList())
    }
}
