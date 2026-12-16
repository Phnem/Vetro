package com.example.myapplication.reader

import com.example.myapplication.reader.model.Block
import com.example.myapplication.reader.model.Chapter
import com.example.myapplication.reader.model.RichText
import com.example.myapplication.reader.ui.BookPiece
import com.example.myapplication.reader.ui.FlowPiece
import com.example.myapplication.reader.ui.PageMap
import com.example.myapplication.reader.ui.PageSlice
import com.example.myapplication.reader.ui.chapterHeader
import com.example.myapplication.reader.ui.chapterPieces
import com.example.myapplication.reader.ui.paginate
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaginationTest {
    private fun lines(count: Int, space: Float = 0f, keep: Boolean = false) =
        FlowPiece(space, FloatArray(count) { (it + 1) * 10f }, keepWithNext = keep)

    @Test
    fun `paragraph is split between pages by whole lines`() {
        val pages = paginate(listOf(lines(3), lines(10, space = 5f)), pageHeight = 100f)
        assertEquals(listOf(PageSlice(0, 0, 3), PageSlice(1, 0, 6)), pages[0])
        assertEquals(listOf(PageSlice(1, 6, 10)), pages[1])
    }

    @Test
    fun `no single line is left on either side of a break`() {
        // 9 строк занимают 90 из 100: от следующего абзаца вошла бы одна строка — он уходит целиком.
        assertEquals(listOf(PageSlice(1, 0, 4)), paginate(listOf(lines(9), lines(4)), 100f)[1])
        // 11 строк: последняя не должна оказаться на странице одна.
        assertEquals(listOf(PageSlice(0, 9, 11)), paginate(listOf(lines(11)), 100f)[1])
    }

    @Test
    fun `heading moves to the next page together with the text`() {
        val pages = paginate(listOf(lines(8), lines(1, keep = true), lines(5)), 100f)
        assertEquals(listOf(PageSlice(0, 0, 8)), pages[0])
        assertEquals(PageSlice(1, 0, 1), pages[1].first())
    }

    @Test
    fun `a piece taller than the page gets a page of its own`() {
        val tall = FlowPiece(0f, floatArrayOf(500f))
        assertEquals(3, paginate(listOf(lines(2), tall, lines(2)), 100f).size)
    }

    @Test
    fun `every line appears exactly once and in order`() {
        val random = Random(7)
        repeat(200) {
            val pieces = List(1 + random.nextInt(20)) {
                lines(1 + random.nextInt(25), space = random.nextInt(8).toFloat(), keep = random.nextInt(6) == 0)
            }
            val placed = paginate(pieces, 40f + random.nextInt(200)).flatten()
                .flatMap { slice -> (slice.fromLine until slice.toLine).map { slice.piece to it } }
            val expected = pieces.flatMapIndexed { i, piece -> piece.lineBottoms.indices.map { i to it } }
            assertEquals(expected, placed)
        }
    }

    @Test
    fun `page numbers go both ways`() {
        val map = PageMap(intArrayOf(3, 0, 5))
        assertEquals(9, map.total) // пустая глава всё равно занимает страницу
        for (global in 0 until map.total) {
            val (chapter, page) = map.locate(global)
            assertEquals(global, map.global(chapter, page))
        }
        assertEquals(2 to 4, map.locate(100))
    }

    @Test
    fun `numbered title is split into label and name`() {
        assertEquals(BookPiece.Header("Глава 3", "Приезд"), chapterHeader("Глава 3. Приезд", russian = true))
        assertEquals(BookPiece.Header("CHAPTER IV", "The Arrival"), chapterHeader("CHAPTER IV — The Arrival", russian = false))
        assertEquals(BookPiece.Header(null, "Chapter 1"), chapterHeader("Chapter 1.", russian = false))
        assertEquals(BookPiece.Header(null, "Глава II"), chapterHeader("II", russian = true))
        assertEquals(BookPiece.Header(null, "Part civil"), chapterHeader("Part civil", russian = false))
    }

    @Test
    fun `headings repeating the title are not drawn twice`() {
        val body = RichText("Ветер гулял по пустым улицам города, и ни одно окно не светилось в этот поздний час. Было тихо.")
        val chapter = Chapter(
            "Глава 1. Ночь",
            0,
            listOf(Block.Heading(RichText("Глава 1"), 1), Block.Heading(RichText("Ночь"), 1), Block.Paragraph(body)),
        )
        val pieces = chapterPieces(chapter, russian = true)
        assertEquals(2, pieces.size)
        val text = pieces[1] as BookPiece.Text
        assertEquals(2, text.block) // номера блоков сохраняются: по ним запоминается место
        assertTrue(text.raisedCap)
    }
}
