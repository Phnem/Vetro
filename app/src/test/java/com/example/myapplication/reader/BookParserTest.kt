package com.example.myapplication.reader

import com.example.myapplication.reader.model.Block
import com.example.myapplication.reader.model.BookDocument
import com.example.myapplication.reader.model.BookFormat
import com.example.myapplication.reader.model.BookParseException
import com.example.myapplication.reader.model.BookPosition
import com.example.myapplication.reader.model.LinkTarget
import com.example.myapplication.reader.model.ParagraphRole
import com.example.myapplication.reader.model.SpanStyle
import com.example.myapplication.reader.parse.BookParser
import com.example.myapplication.reader.parse.FormatSniffer
import com.example.myapplication.reader.parse.TextDecoding
import com.example.myapplication.reader.pdf.PdfStructure
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BookParserTest {
    @get:Rule
    val temp = TemporaryFolder()

    // --- кодировки и определение формата ---------------------------------------------------------------------------

    @Test
    fun `russian text is decoded from legacy encodings without a declaration`() {
        val text = "Съешь же ещё этих мягких французских булок, да выпей чаю. Широкая электрификация южных губерний."
        for (name in listOf("windows-1251", "KOI8-R", "UTF-8")) {
            assertEquals(name, text, TextDecoding.decode(text.toByteArray(Charset.forName(name))))
        }
        assertEquals(text, TextDecoding.decode(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + text.toByteArray()))
        assertEquals(text, TextDecoding.decode(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)))
    }

    @Test
    fun `western text stays western`() {
        val text = "The café owner’s naïve daughter read “Les Misérables” all night, and the rest of the week too."
        assertEquals(text, TextDecoding.decode(text.toByteArray(Charset.forName("windows-1252"))))
    }

    @Test
    fun `format is recognised by content, not by name`() {
        val expected = mapOf(
            "gutenberg_yellow_wallpaper.epub" to BookFormat.EPUB,
            "wikisource_three_sisters.epub" to BookFormat.EPUB,
            "handmade_utf8.fb2" to BookFormat.FB2,
            "handmade_cp1251.fb2" to BookFormat.FB2,
            "gutenberg_alice.txt" to BookFormat.TXT,
            "handmade_outline.pdf" to BookFormat.PDF,
        )
        for ((name, format) in expected) {
            val renamed = temp.newFile().apply { writeBytes(fixture(name).readBytes()) }
            assertEquals(name, format, FormatSniffer.sniff(renamed))
        }
    }

    @Test
    fun `an error page is not a book`() {
        val page = temp.newFile().apply { writeText("<!DOCTYPE html><html><body>400 Bad Request</body></html>") }
        assertNull(FormatSniffer.sniff(page))
        assertThrows(BookParseException::class.java) { BookParser.parse(page) }
    }

    @Test
    fun `a broken archive fails with a parse error`() {
        val broken = temp.newFile().apply { writeBytes(fixture("gutenberg_yellow_wallpaper.epub").readBytes().copyOf(700)) }
        assertThrows(BookParseException::class.java) { BookParser.parse(broken) }
    }

    @Test
    fun `hostile nesting is rejected instead of overflowing the stack`() {
        val deep = temp.newFile("deep.fb2").apply {
            writeText(
                "<?xml version=\"1.0\" encoding=\"utf-8\"?><FictionBook><body>" + "<section>".repeat(20_000) + "<p>x</p>" +
                    "</section>".repeat(20_000) + "</body></FictionBook>",
            )
        }
        assertThrows(BookParseException::class.java) { BookParser.parse(deep) }

        // дерево страниц PDF из тысяч вложенных узлов: разбор не падает и не уходит вглубь
        val pdf = StringBuilder("%PDF-1.4\n1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n")
        for (i in 2..20_000) pdf.append("$i 0 obj << /Type /Pages /Kids [${i + 1} 0 R] >> endobj\n")
        pdf.append("20001 0 obj << /Type /Page >> endobj\ntrailer << /Root 1 0 R >>\n")
        assertNull(PdfStructure.read(pdf.toString().toByteArray()))
    }

    // --- FB2 ---------------------------------------------------------------------------------------------------------

    @Test
    fun `fb2 metadata, cover and table of contents`() {
        val book = reflow("handmade_utf8.fb2")
        assertEquals(BookFormat.FB2, book.format)
        assertEquals("Проба пера", book.metadata.title)
        assertEquals(listOf("Антон Павлович Чехов"), book.metadata.authors)
        assertEquals("ru", book.metadata.language)
        assertEquals("Опыты", book.metadata.series)
        assertEquals("2", book.metadata.seriesNumber)
        assertEquals(listOf("prose_classic", "drama"), book.metadata.genres)
        assertEquals("Выдуманный образец для тестов.\nВторой абзац.", book.metadata.description)
        assertNotNull(book.cover?.bytes())
        assertEquals(listOf("Часть первая", "Глава 1. Утро", "Глава 2", "Эпилог"), book.toc.map { it.title })
        assertEquals(listOf(0, 1, 1, 0), book.toc.map { it.level })
        // до первой секции — название книги и эпиграф
        assertEquals(5, book.chapters.size)
        assertNull(book.chapters.first().title)
        assertEquals(ParagraphRole.EPIGRAPH, (book.chapters[0].blocks[1] as Block.Paragraph).role)
    }

    @Test
    fun `fb2 keeps text styles, verse, footnotes and links`() {
        val book = reflow("handmade_utf8.fb2")
        val morning = book.chapters[book.toc[1].position.chapter].blocks
        val first = morning.filterIsInstance<Block.Paragraph>().first().content
        assertEquals("Было раннее утро, и самовар ещё не вскипел[1].", first.text)
        assertEquals("раннее", first.spans.single { it.style == SpanStyle.ITALIC }.let { first.text.substring(it.start, it.end) })
        assertEquals("самовар", first.spans.single { it.style == SpanStyle.BOLD }.let { first.text.substring(it.start, it.end) })
        assertEquals(LinkTarget.Note("n1"), first.links.single().target)
        assertEquals("Самовар — прибор для кипячения воды.", book.notes.getValue("n1").single().plain())

        val verse = morning.filterIsInstance<Block.Paragraph>().filter { it.role == ParagraphRole.VERSE }
        assertEquals(listOf("Раз строка,", "два строка."), verse.map { it.content.text })
        assertEquals("pic.png", morning.filterIsInstance<Block.Image>().single().imageId)
        assertNotNull(book.images.getValue("pic.png").bytes())
        assertEquals(listOf("стакан", "два куска"), morning.filterIsInstance<Block.Table>().single().rows[1].map { it.text })

        val second = book.chapters[book.toc[2].position.chapter].blocks.filterIsInstance<Block.Paragraph>().single().content
        assertEquals(LinkTarget.Internal(book.toc[1].position), second.links[0].target)
        assertEquals(LinkTarget.External("https://vetrostudio.bid"), second.links[1].target)
    }

    @Test
    fun `fb2 in windows-1251 and inside a zip`() {
        val book = reflow("handmade_cp1251.fb2")
        assertEquals("Старая кодировка", book.metadata.title)
        assertEquals(listOf("Аноним"), book.metadata.authors)
        assertEquals(listOf("Ёлка"), book.toc.map { it.title })
        assertTrue(book.plain().contains("мягких французских булок"))

        val zip = temp.newFile("book.fb2.zip")
        ZipOutputStream(zip.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("inner.fb2"))
            out.write(fixture("handmade_cp1251.fb2").readBytes())
            out.closeEntry()
        }
        assertEquals(BookFormat.FB2, FormatSniffer.sniff(zip))
        assertEquals("Старая кодировка", (BookParser.parse(zip) as BookDocument.Reflow).metadata.title)
    }

    // --- EPUB из настоящих источников ----------------------------------------------------------------------------------

    @Test
    fun `gutenberg epub`() {
        val book = reflow("gutenberg_yellow_wallpaper.epub")
        assertEquals("The Yellow Wallpaper", book.metadata.title)
        assertEquals(listOf("Charlotte Perkins Gilman"), book.metadata.authors)
        assertEquals("en", book.metadata.language)
        assertNotNull(book.cover?.bytes())
        assertTrue(book.plain().contains("ancestral halls"))
        // шапка и лицензия Project Gutenberg не попадают ни в текст, ни в оглавление
        assertEquals(listOf("The Yellow Wallpaper"), book.toc.map { it.title })
        assertTrue(!book.plain().contains("Section 1. General Terms of Use"))
        assertValidPositions(book)
    }

    @Test
    fun `standard ebooks epub`() {
        val book = reflow("standardebooks_frankenstein.epub")
        assertEquals("Frankenstein", book.metadata.title)
        assertTrue(book.metadata.authors.single().contains("Shelley"))
        assertNotNull(book.cover?.bytes())
        assertTrue("глав в оглавлении: ${book.toc.size}", book.toc.size >= 24)
        assertTrue(book.plain().contains("You will rejoice to hear"))
        assertValidPositions(book)
    }

    @Test
    fun `wikisource epub with several chapters`() {
        val book = reflow("wikisource_three_sisters.epub")
        assertEquals("ru", book.metadata.language)
        assertEquals("Три сестры", book.metadata.title)
        assertTrue(book.metadata.authors.single(), book.metadata.authors.single().startsWith("Антон Павлович Чехов"))
        val titles = book.toc.joinToString("|") { it.title }.lowercase().replace('ё', 'е')
        for (act in listOf("первое", "второе", "третье", "четвертое")) {
            assertTrue("нет «действие $act» в: $titles", titles.contains(act))
        }
        assertValidPositions(book)
    }

    @Test
    fun `internet archive epub made by character recognition still opens`() {
        val book = reflow("archive_field_book_of_stars.epub")
        assertTrue(book.chapters.isNotEmpty())
        assertTrue(book.plain().length > 500)
        assertValidPositions(book)
    }

    // --- TXT ---------------------------------------------------------------------------------------------------------

    @Test
    fun `gutenberg plain text - header removed, chapters found, contents list ignored`() {
        val book = reflow("gutenberg_alice.txt")
        assertEquals("Alice's Adventures in Wonderland", book.metadata.title)
        assertEquals(listOf("Lewis Carroll"), book.metadata.authors)
        assertEquals(book.toc.joinToString { it.title }, 12, book.toc.size)
        assertTrue(book.toc.first().title, book.toc.first().title.startsWith("CHAPTER I."))
        assertTrue(book.toc.last().title, book.toc.last().title.startsWith("CHAPTER XII."))
        val text = book.plain()
        assertTrue(text.contains("Alice was beginning to get very tired of sitting by her sister on the bank"))
        assertTrue("служебный заголовок остался", !text.contains("START OF THE PROJECT GUTENBERG"))
        assertTrue("лицензия осталась", !text.contains("END OF THE PROJECT GUTENBERG"))
        assertTrue("разметка курсива осталась", !text.contains("_very_"))
        assertValidPositions(book)
    }

    @Test
    fun `internet archive plain text still opens`() {
        assertTrue(reflow("archive_when_my_dreams_come_ocr.txt").plain().length > 500)
    }

    // --- PDF ---------------------------------------------------------------------------------------------------------

    @Test
    fun `pdf page count, title and outline from compressed object streams`() {
        val info = PdfStructure.read(fixture("handmade_outline.pdf"))!!
        assertEquals(3, info.pageCount)
        assertEquals("Книга с оглавлением", info.title)
        assertEquals("Tester", info.author)
        assertEquals(listOf("Глава первая", "Section (a)", "Part two"), info.outline.map { it.title })
        assertEquals(listOf(0, 1, 2), info.outline.map { it.page })
        assertTrue(info.outline[1].level > info.outline[0].level)

        val book = BookParser.parse(fixture("handmade_outline.pdf")) as BookDocument.Paged
        assertEquals(3, book.pageCount)
        assertEquals(BookPosition(2), book.toc.last().position)
    }

    private fun assertValidPositions(book: BookDocument.Reflow) {
        for (entry in book.toc) {
            val chapter = book.chapters.getOrNull(entry.position.chapter)
            assertNotNull("оглавление указывает мимо книги: $entry", chapter?.blocks?.getOrNull(entry.position.block))
        }
        for (block in book.chapters.flatMap { it.blocks }.filterIsInstance<Block.Paragraph>()) {
            val length = block.content.text.length
            for (span in block.content.spans) assertTrue(span.start in 0..span.end && span.end <= length)
            for (link in block.content.links) assertTrue(link.start in 0..link.end && link.end <= length)
        }
    }
}
