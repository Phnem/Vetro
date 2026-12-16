package com.example.myapplication.reader

import com.example.myapplication.reader.model.Block
import com.example.myapplication.reader.model.BookDocument
import com.example.myapplication.reader.model.BookFormat
import com.example.myapplication.reader.model.BookMetadata
import com.example.myapplication.reader.model.BookPosition
import com.example.myapplication.reader.model.Chapter
import com.example.myapplication.reader.model.RichText
import com.example.myapplication.reader.net.BookDownloadException
import com.example.myapplication.reader.net.BookFileLink
import com.example.myapplication.reader.net.BookFilePicker
import com.example.myapplication.reader.net.BookFileStore
import com.example.myapplication.reader.net.BookFilesApi
import com.example.myapplication.reader.position.ReadingPositionStore
import com.example.myapplication.reader.position.ReadingProgress
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BookNetAndPositionTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val server = MockWebServer()
    private val http = OkHttpClient()

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.shutdown()

    private val epub = fixture("gutenberg_yellow_wallpaper.epub").readBytes()

    private fun link(path: String, format: BookFormat = BookFormat.EPUB, source: String = "gutenberg", lang: String = "en", n: Int = 0) =
        BookFileLink("000000001", n, format, lang, server.url(path).toString(), null, source, "Public Domain", null, null)

    private fun file(bytes: ByteArray) = MockResponse().setBody(Buffer().write(bytes))

    // --- каталог -----------------------------------------------------------------------------------------------------

    @Test
    fun `file list is read, unknown formats are skipped`() = runBlocking<Unit> {
        server.enqueue(
            MockResponse().setBody(
                """{"id":"000000005","files":[
                    {"n":0,"fmt":"epub","lang":"ru","url":"https://a/x","page":"https://a/p","src":"wikisource","lic":"CC-BY-SA-4.0","t":"Чайка"},
                    {"n":1,"fmt":"djvu","lang":"ru","url":"https://a/y","src":"archive","lic":"PD-US"},
                    {"n":2,"fmt":"pdf","lang":"en","url":"https://a/z","src":"archive","lic":"PD-US","size":1234}
                ]}""",
            ),
        )
        val api = BookFilesApi(http, server.url("/v1").toString())
        val files = api.files("000000005")!!
        assertEquals(listOf(BookFormat.EPUB, BookFormat.PDF), files.map { it.format })
        assertEquals("Чайка", files[0].title)
        assertEquals(1234L, files[1].size)
        assertNull(files[1].page)
        assertEquals("/v1/books/000000005/files", server.takeRequest().path)
    }

    @Test
    fun `no files and server failure are different answers`() = runBlocking<Unit> {
        val api = BookFilesApi(http, server.url("/v1").toString())
        server.enqueue(MockResponse().setResponseCode(404))
        assertEquals(emptyList<BookFileLink>(), api.files("000000001"))
        server.enqueue(MockResponse().setResponseCode(500))
        assertNull(api.files("000000001"))
        server.enqueue(MockResponse().setBody("not json"))
        assertNull(api.files("000000001"))
    }

    @Test
    fun `the reader language wins, then the source, then the format`() {
        val links = listOf(
            link("/en-se", source = "standardebooks"),
            link("/ru-scan-epub", source = "archive", lang = "ru"),
            link("/ru-scan-pdf", BookFormat.PDF, source = "archive", lang = "ru"),
            link("/ru-ws-fb2", BookFormat.FB2, source = "wikisource", lang = "ru"),
            link("/ru-ws", source = "wikisource", lang = "ru"),
            link("/fr", source = "gutenberg", lang = "fr"),
        )
        val order = BookFilePicker.rank(links, listOf("ru-RU", "en")).map { it.url.substringAfterLast('/') }
        assertEquals(listOf("ru-ws", "ru-ws-fb2", "ru-scan-pdf", "ru-scan-epub", "en-se", "fr"), order)
        assertNull(BookFilePicker.best(emptyList(), listOf("ru")))
    }

    // --- скачивание ----------------------------------------------------------------------------------------------------

    @Test
    fun `a book is downloaded once and then served from the cache`() = runBlocking<Unit> {
        server.enqueue(file(epub))
        val store = BookFileStore(temp.newFolder("books"), http)
        val link = link("/a.epub")
        assertNull(store.cached(link))
        var received = 0L
        val first = store.fetch(link) { done, _ -> received = done }
        assertEquals(epub.size.toLong(), received)
        assertEquals(first, store.fetch(link))
        assertEquals(1, server.requestCount)
        assertEquals("epub", first.extension)
        assertTrue(first.readBytes().contentEquals(epub))
    }

    @Test
    fun `standard ebooks download page is followed`() = runBlocking<Unit> {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/xhtml+xml").setBody(
                """<?xml version="1.0" encoding="utf-8"?><html><head><title>Your Download Has Started!</title>
                <meta http-equiv="refresh" content="0; url=/ebooks/a.epub?download-token=abc&amp;x=1"/></head></html>""",
            ),
        )
        server.enqueue(file(epub))
        BookFileStore(temp.newFolder("books"), http).fetch(link("/ebooks/a.epub", source = "standardebooks"))
        server.takeRequest()
        assertEquals("/ebooks/a.epub?download-token=abc&x=1", server.takeRequest().path)
    }

    @Test
    fun `wrong content, http errors and oversized files leave nothing behind`() {
        val folder = temp.newFolder("books")
        val store = BookFileStore(folder, http, maxFileBytes = 1000)
        server.enqueue(MockResponse().setBody("<html><body>Error</body></html>"))
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(file(epub))
        server.enqueue(MockResponse().setBody("<meta http-equiv=\"refresh\" content=\"0; url=https://elsewhere.example/x.epub\">"))
        for (path in listOf("/html", "/missing", "/huge", "/foreign")) {
            assertThrows(path, BookDownloadException::class.java) { runBlocking { store.fetch(link(path)) } }
        }
        assertEquals(emptyList<String>(), folder.list().orEmpty().toList())
        assertEquals(4, server.requestCount)
    }

    @Test
    fun `old books are evicted when the cache is full`() = runBlocking<Unit> {
        val store = BookFileStore(temp.newFolder("books"), http, cacheLimitBytes = epub.size + epub.size / 2L)
        server.enqueue(file(epub))
        server.enqueue(file(epub))
        val old = store.fetch(link("/old.epub")).also { it.setLastModified(1_000) }
        val new = store.fetch(link("/new.epub"))
        assertTrue(!old.exists() && new.exists())
        assertEquals(epub.size.toLong(), store.sizeBytes())
    }

    // --- позиция чтения ------------------------------------------------------------------------------------------------

    @Test
    fun `progress grows along the book and can be turned back into a position`() {
        val book = reflow("standardebooks_frankenstein.epub")
        val middle = ReadingProgress.at(book, 0.5f)
        assertEquals(0.5f, ReadingProgress.fraction(book, middle), 0.01f)
        assertEquals(0f, ReadingProgress.fraction(book, BookPosition.START), 0f)
        assertEquals(1f, ReadingProgress.fraction(book, ReadingProgress.at(book, 1f)), 0.001f)
    }

    @Test
    fun `saved place survives a regenerated file with shifted paragraphs`() {
        val book = reflow("gutenberg_alice.txt")
        val chapter = book.toc[4].position.chapter
        val block = book.chapters[chapter].blocks.indexOfFirst { it is Block.Paragraph && it.length > 80 }
        val here = BookPosition(chapter, block, 10)
        val saved = ReadingProgress.capture(book, "000000001", "u", here, now = 1)
        assertEquals(here, ReadingProgress.restore(book, saved))

        val extra = Chapter("Предисловие", 0, listOf(Block.Paragraph(RichText("Новое предисловие издателя."))))
        val changed = book.copy(chapters = listOf(extra) + book.chapters)
        assertEquals(here.copy(chapter = chapter + 1), ReadingProgress.restore(changed, saved))

        // Текст переписан целиком: остаётся только доля книги.
        val other = book.copy(chapters = listOf(Chapter(null, 0, List(100) { Block.Paragraph(RichText("x".repeat(50))) })))
        assertEquals(saved.fraction, ReadingProgress.fraction(other, ReadingProgress.restore(other, saved)), 0.01f)
    }

    @Test
    fun `pdf position is a page`() {
        val book = BookDocument.Paged(BookMetadata(), 11, emptyList())
        assertEquals(BookPosition(5), ReadingProgress.at(book, 0.5f))
        val saved = ReadingProgress.capture(book, "1", "u", BookPosition(7), now = 1)
        assertEquals(0.7f, saved.fraction, 0.001f)
        assertEquals(BookPosition(7), ReadingProgress.restore(book, saved))
    }

    @Test
    fun `positions are kept per edition and survive a restart`() {
        val file = temp.newFolder("state").resolve("positions.json")
        val book = reflow("handmade_utf8.fb2")
        val store = ReadingPositionStore(file)
        store.save(ReadingProgress.capture(book, "1", "epub", BookPosition(2, 1, 3), now = 10))
        store.save(ReadingProgress.capture(book, "1", "fb2", BookPosition(3), now = 20))
        store.save(ReadingProgress.capture(book, "2", "epub", BookPosition(1), now = 30))

        val reopened = ReadingPositionStore(file)
        assertEquals(BookPosition(2, 1, 3), reopened.get("1", "epub")?.position)
        assertEquals("fb2", reopened.latest("1")?.fileUrl)
        reopened.forget("1")
        assertNull(ReadingPositionStore(file).latest("1"))
        assertEquals(BookPosition(1), ReadingPositionStore(file).latest("2")?.position)

        file.writeText("{broken")
        assertNull(ReadingPositionStore(file).latest("2"))
    }
}
