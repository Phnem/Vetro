package com.example.myapplication.audiobooks.narration

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NarrationTest {

    @get:Rule val folder = TemporaryFolder()

    private val english = ("He said that the door was open and they had to go. " +
        "It was the end of a long day, and she would not have stayed with him. ").repeat(6)

    private val russian = ("Он вышел из дома и посмотрел на небо. Было холодно, ветер нёс по улице листья, " +
        "а где-то вдалеке слышались голоса. Это был обычный вечер. ").repeat(4)

    @Test
    fun `russian and english pass, other languages do not`() {
        assertEquals(NarrationLanguage.RU, NarrationText.detectLanguage(russian))
        assertEquals(NarrationLanguage.EN, NarrationText.detectLanguage(english))
        val spanish = "Él salió de la casa y miró el cielo. Hacía frío y el viento llevaba las hojas por la calle. ".repeat(6)
        assertNull(NarrationText.detectLanguage(spanish))
        val ukrainian = "Він вийшов із дому і подивився на небо. Було холодно, вітер ніс вулицею листя. ".repeat(6)
        assertNull(NarrationText.detectLanguage(ukrainian))
        val bulgarian = "Той излезе от къщата и погледна небето. Беше студено, вятърът носеше листата по улицата. ".repeat(6)
        assertNull(NarrationText.detectLanguage(bulgarian))
        assertNull(NarrationText.detectLanguage("Мало текста"))
    }

    @Test
    fun `split keeps every word within the limit`() {
        val paragraphs = listOf("One two three.", "x".repeat(25), "Four, five six seven eight nine ten. Eleven.")
        val chunks = NarrationText.split(paragraphs, 20)
        assertTrue(chunks.all { it.length in 1..20 })
        fun letters(s: String) = s.filterNot { it.isWhitespace() }
        assertEquals(letters(paragraphs.joinToString("")), letters(chunks.joinToString("")))
    }

    @Test
    fun `openrouter answer is raw pcm with its sample rate`() = runBlocking {
        val pcm = ByteArray(2_000) { it.toByte() }
        var url = ""
        var auth: String? = null
        val client = NarrationTtsClient(
            HttpClient(MockEngine { request ->
                url = request.url.toString()
                auth = request.headers["Authorization"]
                respond(pcm, HttpStatusCode.OK, headersOf("x-audio-sample-rate", "24000"))
            }),
        )
        val audio = client.synthesize(NarrationEngine.OPENROUTER, "https://openrouter.ai/api/v1", "key", "vincent", "Hi")
        assertArrayEquals(pcm, audio.pcm)
        assertEquals(24_000, audio.sampleRate)
        assertEquals("https://openrouter.ai/api/v1/audio/speech", url)
        assertEquals("Bearer key", auth)
    }

    @Test
    fun `gemini audio is taken from the model output and unwrapped from wav`() = runBlocking {
        val pcm = byteArrayOf(1, 2, 3, 4)
        val data = Base64.getEncoder().encodeToString(wav(pcm, 24_000))
        val body = """{"steps":[{"type":"model_output","content":[{"type":"audio","data":"$data"}]}]}"""
        var key: String? = null
        val client = NarrationTtsClient(
            HttpClient(MockEngine { request ->
                key = request.headers["x-goog-api-key"]
                respond(body)
            }),
        )
        val audio = client.synthesize(NarrationEngine.GEMINI, "https://example.test/v1beta", "key", "Kore", "Hi")
        assertArrayEquals(pcm, audio.pcm)
        assertEquals(24_000, audio.sampleRate)
        assertEquals("key", key)
    }

    @Test
    fun `provider errors are classified`() {
        val credits = NarrationTtsClient.failure(402, """{"error":{"code":402,"message":"No credits"}}""", null)
        assertEquals(TtsException.Kind.CREDITS, credits.kind)
        assertEquals("No credits", credits.message)
        assertEquals(TtsException.Kind.AUTH, NarrationTtsClient.failure(401, "", null).kind)
        val limited = NarrationTtsClient.failure(429, """{"error":{"details":[{"retryDelay": "31s"}]}}""", null)
        assertEquals(31_000L, limited.retryAfterMs)
        assertTrue(limited.retryable)
    }

    @Test
    fun `a stopped narration continues without paying for finished chunks`() = runBlocking {
        val plan = listOf(
            NarrationChapter("One", listOf("aaaa", "bbbb")),
            NarrationChapter("Two: the end?", listOf("cccc", "dddd")),
        )
        val directory = folder.newFolder("job")
        val encoder = ChapterEncoder { pcm, rate, out -> out.writeText("$rate:" + pcm.joinToString("") { it.readText() }) }
        val asked = mutableListOf<String>()
        var broke = true
        val generator = NarrationGenerator(
            synthesizer = { text ->
                if (broke && text == "dddd") throw TtsException(TtsException.Kind.CREDITS, "empty")
                asked += text
                TtsAudio(text.toByteArray(), 24_000)
            },
            encoder = encoder,
        )

        val failed = runCatching { generator.generate(plan, directory) { _, _ -> } }
        assertEquals(TtsException.Kind.CREDITS, (failed.exceptionOrNull() as TtsException).kind)

        broke = false
        var done = 0
        generator.generate(plan, directory) { chars, _ -> done = chars }

        assertEquals(listOf("aaaa", "bbbb", "cccc", "dddd"), asked)
        assertEquals(16, done)
        val files = NarrationGenerator.bookDirectory(directory).listFiles()!!.sortedBy { it.name }
        assertEquals(listOf("001 One.m4a", "002 Two the end.m4a"), files.map { it.name })
        assertEquals("24000:ccccdddd", files[1].readText())
        assertTrue(File(directory, "chunks").listFiles()!!.isEmpty())
    }

    @Test
    fun `jobs survive a restart and a deleted job stays deleted`() {
        val root = folder.newFolder("narrations")
        val job = NarrationJob(
            workId = "work-1", title = "Book", authors = listOf("Author"), coverUrl = null,
            language = NarrationLanguage.RU, engine = NarrationEngine.OPENROUTER, voice = "vincent",
            profileId = "profile", totalChars = 100,
        )
        val store = NarrationStore(root)
        store.create(job, listOf(NarrationChapter("One", listOf("text"))))
        store.update("work-1") { it.copy(doneChars = 50) }

        val reopened = NarrationStore(root)
        assertEquals(50, reopened.job("work-1")?.doneChars)
        assertEquals("One", reopened.plan("work-1")?.single()?.title)

        reopened.delete("work-1")
        assertNull(reopened.update("work-1") { it.copy(doneChars = 100) })
        assertNull(NarrationStore(root).job("work-1"))
    }

    private fun wav(pcm: ByteArray, rate: Int): ByteArray {
        val out = ByteArrayOutputStream()
        fun ascii(text: String) = out.write(text.toByteArray(Charsets.US_ASCII))
        fun int16(value: Int) {
            out.write(value and 0xFF)
            out.write((value shr 8) and 0xFF)
        }
        fun int32(value: Int) {
            int16(value and 0xFFFF)
            int16(value ushr 16)
        }
        ascii("RIFF"); int32(36 + pcm.size); ascii("WAVE")
        ascii("fmt "); int32(16); int16(1); int16(1); int32(rate); int32(rate * 2); int16(2); int16(16)
        ascii("data"); int32(pcm.size); out.write(pcm)
        return out.toByteArray()
    }
}
