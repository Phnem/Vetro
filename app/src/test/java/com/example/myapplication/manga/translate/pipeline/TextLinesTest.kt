package com.example.myapplication.manga.translate.pipeline

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextLinesTest {

    private fun map(width: Int, height: Int, vararg filled: Pair<IntRange, IntRange>, value: Float = 0.9f) =
        FloatArray(width * height).also { m -> filled.forEach { (xs, ys) -> for (y in ys) for (x in xs) m[y * width + x] = value } }

    @Test
    fun a_filled_rectangle_grows_by_its_area_over_its_perimeter() {
        // По центрам пикселей прямоугольник 20x60: площадь 1200, периметр 160, запас 1200 * 1.5 / 160 = 11.25.
        val box = TextLines.boxes(map(100, 120, 40..60 to 30..90), 100, 120).single()
        assertEquals(40 - 11.25f, box.left, 0.01f)
        assertEquals(30 - 11.25f, box.top, 0.01f)
        assertEquals(60 + 11.25f, box.right, 0.01f)
        assertEquals(90 + 11.25f, box.bottom, 0.01f)
    }

    @Test
    fun separate_spots_are_separate_lines_and_boxes_stay_on_the_map() {
        val boxes = TextLines.boxes(map(100, 100, 0..10 to 0..80, 60..70 to 10..90), 100, 100)
        assertEquals(2, boxes.size)
        assertTrue(boxes.all { it.left >= 0f && it.top >= 0f && it.right <= 100f && it.bottom <= 100f })
    }

    @Test
    fun faint_spots_specks_and_an_empty_map_give_no_lines() {
        assertTrue(TextLines.boxes(map(64, 64, 10..30 to 10..50, value = 0.2f), 64, 64).isEmpty())
        assertTrue(TextLines.boxes(map(64, 64, 10..10 to 10..10), 64, 64).isEmpty())
        assertTrue(TextLines.boxes(FloatArray(64 * 64), 64, 64).isEmpty())
    }

    @Test
    fun a_ring_and_a_one_pixel_line_do_not_hang_the_outline() {
        val ring = map(64, 64, 10..50 to 10..50)
        for (y in 20..40) for (x in 20..40) ring[y * 64 + x] = 0f
        assertEquals(1, TextLines.boxes(ring, 64, 64).size)
        assertTrue(TextLines.boxes(map(64, 64, 5..60 to 30..30), 64, 64).isEmpty())
    }

    @Test
    fun columns_are_read_right_to_left_and_pieces_of_a_column_top_to_bottom() {
        val right1 = Box(100f, 0f, 130f, 100f)
        val right2 = Box(102f, 110f, 131f, 200f)
        val left = Box(50f, 0f, 80f, 180f)
        assertEquals(listOf(right1, right2, left), TextLines.inReadingOrder(listOf(left, right2, right1)))
    }

    @Test
    fun horizontal_lines_are_read_top_to_bottom_and_left_to_right() {
        val first = Box(0f, 0f, 90f, 30f)
        val firstTail = Box(100f, 2f, 200f, 31f)
        val second = Box(0f, 45f, 200f, 75f)
        assertEquals(listOf(first, firstTail, second), TextLines.inReadingOrder(listOf(second, firstTail, first)))
    }

    @Test
    fun furigana_is_dropped_beside_a_column_and_above_a_line() {
        val column = Box(50f, 0f, 90f, 200f)
        assertEquals(listOf(column), TextLines.inReadingOrder(listOf(column, Box(92f, 20f, 106f, 70f))))
        val line = Box(0f, 30f, 200f, 70f)
        assertEquals(listOf(line), TextLines.inReadingOrder(listOf(line, Box(20f, 14f, 70f, 28f))))
        // Такая же узкая колонка слева - уже не фуригана, а мелкий текст: его не теряем.
        assertEquals(2, TextLines.inReadingOrder(listOf(column, Box(20f, 20f, 34f, 70f))).size)
    }

    @Test
    fun repeated_classes_collapse_unless_a_blank_separates_them() {
        val vocabulary = MangaOcr.loadVocabulary(listOf("あ", "い\r"))
        val classes = intArrayOf(0, 1, 1, 0, 1, 2, 2, 3, 0)
        val line = MangaOcr.decode(classes, FloatArray(classes.size) { if (it == 1) 0.6f else 1f }, vocabulary)
        assertEquals("ああい ", line.text)
        assertEquals(0.9f, line.confidence, 0.001f)
    }

    @Test
    fun an_unsure_scrap_is_dropped_but_never_the_only_text() {
        fun kept(vararg lines: ReadLine) = MangaOcr.withoutStray(lines.toList()).joinToString("") { it.text }
        val speech = ReadLine("お代は要らな…", 0.99f)
        assertEquals("お代は要らな…", kept(speech, ReadLine("ン", 0.18f)))
        assertEquals("お代は要らな…夏", kept(speech, ReadLine("夏", 0.99f)))
        assertEquals("ドドド", kept(ReadLine("ドドド", 0.4f)))
        assertEquals("ン", kept(ReadLine("ン", 0.18f), ReadLine("", 0f)))
    }
}
