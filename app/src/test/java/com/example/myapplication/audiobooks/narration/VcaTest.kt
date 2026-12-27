package com.example.myapplication.audiobooks.narration

import com.example.myapplication.audiobooks.narration.vca.VcaClient
import com.example.myapplication.audiobooks.narration.vca.VcaException
import com.example.myapplication.audiobooks.narration.vca.VcaHost
import com.example.myapplication.audiobooks.narration.vca.VcaQr
import com.example.myapplication.audiobooks.narration.vca.VcaQrCode
import com.example.myapplication.audiobooks.narration.vca.VcaRoute
import com.example.myapplication.audiobooks.narration.vca.VcaRunner
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VcaTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val tunnel = """{"host_id":"h1","iroh":{"id":"abc"}}"""
    private val host = VcaHost("h1", "PC", "secret", tunnel)
    private val plan = listOf(NarrationChapter("Часть 1", listOf("Раз.")), NarrationChapter("Часть 2", listOf("Два.")))
    private val audio = listOf(byteArrayOf(1, 2, 3), byteArrayOf(4, 5))

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun qr(json: String) =
        "vetromind://pair?v=2&d=" + Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray())

    private fun body(tunnel: String) =
        """{"v":2,"host_id":"h1","host_name":"Мой ПК","fp":"f","token":"one","exp":1,"tunnel":$tunnel}"""

    @Test
    fun `the QR code loses the unencrypted LAN route`() {
        val parsed = VcaQrCode.parse(qr(body("""{"host_id":"h1","lan":["192.168.1.2:8787"],"iroh":{"id":"abc"}}""")))

        assertEquals("Мой ПК", parsed?.hostName)
        assertEquals("one", parsed?.token)
        assertFalse(parsed!!.tunnel.contains("lan"))
        assertTrue(parsed.tunnel.contains("iroh"))
    }

    @Test
    fun `a foreign code or one with only the LAN route is refused`() {
        assertNull(VcaQrCode.parse("https://example.com"))
        assertNull(VcaQrCode.parse("vetromind://pair?v=1&d=e30"))
        assertNull(VcaQrCode.parse(qr(body("""{"host_id":"h1","lan":["192.168.1.2:8787"]}"""))))
    }

    /** Подставной ПК: задание готовится за один опрос. */
    private class Pc(private val audio: List<ByteArray>, private val hashes: List<String>) {
        val requests = mutableListOf<String>()
        var sent = ""
        private var polls = 0

        fun client() = VcaClient(
            HttpClient(
                MockEngine { request ->
                    val path = request.url.encodedPath
                    requests += "${request.method.value} $path ${request.headers[HttpHeaders.Authorization].orEmpty()}"
                    val json = headersOf(HttpHeaders.ContentType, "application/json")
                    when {
                        path == "/api/v1/pairing/complete" -> {
                            sent = request.body.toByteArray().decodeToString()
                            respond("""{"access_token":"secret","client":{}}""", headers = json)
                        }
                        path == "/api/v1/vca/jobs" -> {
                            sent = request.body.toByteArray().decodeToString()
                            respond(job("narrating", ready = 1), HttpStatusCode.Created, json)
                        }
                        path == "/api/v1/vca/jobs/j1" -> {
                            polls++
                            respond(job("done", ready = 2), headers = json)
                        }
                        path.startsWith("/api/v1/vca/jobs/j1/chapters/") ->
                            respond(audio[path.substringAfterLast('/').toInt()])
                        else -> respond("""{"error":"нет такого задания"}""", HttpStatusCode.NotFound, json)
                    }
                },
            ) { install(HttpTimeout) },
            VcaRoute { "http://127.0.0.1:5000" },
        )

        private fun job(stage: String, ready: Int): String {
            val chapters = (0..1).joinToString(",") { index ->
                if (index < ready) """{"title":"","bytes":${audio[index].size},"sha256":"${hashes[index]}"}"""
                else """{"title":"","bytes":0}"""
            }
            return """{"id":"j1","stage":"$stage","total_chars":8,"done_chars":${ready * 4},"eta_seconds":9,"chapters":[$chapters]}"""
        }
    }

    private fun narrationJob() = NarrationJob(
        workId = "work1",
        title = "Книга",
        authors = emptyList(),
        coverUrl = null,
        language = NarrationLanguage.RU,
        engine = NarrationEngine.PC,
        voice = "Qwen3",
        profileId = "",
        totalChars = 8,
    )

    @Test
    fun `pairing asks for narration only`() = runBlocking {
        val pc = Pc(audio, audio.map(::sha256))

        val paired = pc.client().pair(VcaQr("h1", "PC", "one", tunnel), "Phone")

        assertEquals("secret", paired.accessToken)
        assertTrue(pc.sent, pc.sent.contains(""""scopes":["vca"]"""))
    }

    @Test
    fun `the book goes to the PC and every chapter comes back as opus`() = runBlocking {
        val pc = Pc(audio, audio.map(::sha256))
        val store = NarrationStore(folder.newFolder("narrations"))
        store.create(narrationJob(), plan)
        val book = File(store.directory("work1"), "book")
        val progress = mutableListOf<NarrationJob>()

        VcaRunner(pc.client(), store, pollMillis = 1).run(host, store.job("work1")!!, plan, book) { progress += it }

        assertArrayEquals(audio[0], File(book, "001.opus").readBytes())
        assertArrayEquals(audio[1], File(book, "002.opus").readBytes())
        assertEquals("j1", store.job("work1")?.remoteId)
        assertEquals(listOf(4, 8), progress.map { it.doneChars })
        assertTrue(pc.sent.contains(""""language":"ru""""))
        assertTrue(pc.requests.all { it.endsWith("Bearer secret") })
        // Первая глава забрана один раз, хотя опросов было два.
        assertEquals(1, pc.requests.count { it.startsWith("GET /api/v1/vca/jobs/j1/chapters/0") })
    }

    @Test
    fun `a damaged chapter is not kept`() = runBlocking {
        val pc = Pc(audio, listOf("00", "00"))
        val store = NarrationStore(folder.newFolder("narrations"))
        store.create(narrationJob(), plan)
        val book = File(store.directory("work1"), "book")

        val failure = runCatching {
            VcaRunner(pc.client(), store, pollMillis = 1).run(host, store.job("work1")!!, plan, book) {}
        }.exceptionOrNull()

        assertNotNull(failure)
        assertEquals(VcaException.Kind.UNREACHABLE, (failure as VcaException).kind)
        assertTrue(book.list().orEmpty().isEmpty())
    }
}
