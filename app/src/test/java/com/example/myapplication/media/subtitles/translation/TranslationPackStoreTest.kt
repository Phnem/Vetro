package com.example.myapplication.media.subtitles.translation

import com.example.myapplication.media.subtitles.whisper.ModelFailure
import com.example.myapplication.media.subtitles.whisper.ModelState
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class TranslationPackStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var scope: CoroutineScope
    private val served = mutableMapOf<String, ByteArray>()

    /** Сервер без сети: отдаёт [served] по пути, понимает Range. */
    private val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
        val request = chain.request()
        val body = served[request.url.encodedPath]
        if (body == null) {
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(404).message("no").body("".toResponseBody()).build()
        } else {
            val from = Regex("bytes=(\\d+)-").find(request.header("Range").orEmpty())?.groupValues?.get(1)?.toInt()
            val part = if (from != null) body.copyOfRange(from, body.size) else body
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(if (from != null) 206 else 200).message("ok")
                .body(part.toResponseBody("application/octet-stream".toMediaType())).build()
        }
    }).build()

    @Before fun setUp() { scope = CoroutineScope(SupervisorJob() + Dispatchers.IO) }

    @After fun tearDown() { scope.cancel() }

    private fun zip(vararg files: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z -> files.forEach { (name, text) -> z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() } }
        return out.toByteArray()
    }

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun publish(pack: ByteArray, sha: String = sha(pack)) {
        served["/translate/en-de/1.pack"] = pack
        served["/manifest.json"] = """
            {"schema":1,
             "packs":{"en-de":{"url":"translate/en-de/1.pack","bytes":${pack.size},"sha256":"$sha"}},
             "languages":{"de":{"pack":"en-de"},"pl":{"pack":"en-sla","token":">>pol<<"}}}
        """.trimIndent().toByteArray()
    }

    private fun store(dir: File = tmp.newFolder()) = TranslationPackStore(dir, client, scope, "https://models.test", freeBytes = { Long.MAX_VALUE })

    private fun awaitTerminal(store: TranslationPackStore, id: String): ModelState {
        val end = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < end) {
            val s = store.states.value[id]
            if (s is ModelState.Ready || s is ModelState.Failed) return s
            Thread.sleep(20)
        }
        error("pack $id did not finish: ${store.states.value[id]}")
    }

    @Test fun `manifest tells which languages exist and a missing pack is Absent`() = runBlocking {
        publish(zip("meta.json" to "{}"))
        val store = store()
        assertFalse(store.supports("de"))
        assertTrue(store.refreshManifest())
        assertTrue(store.supports("de"))
        assertEquals(">>pol<<", store.refOf("pl")?.token)
        assertNull(store.refOf("fr"))
        assertEquals(ModelState.Absent, store.stateOf("de"))
    }

    @Test fun `download verifies the hash, unpacks and marks the pack ready`() = runBlocking {
        val pack = zip("meta.json" to "{\"d\":1}", "sub/encoder.onnx" to "weights")
        publish(pack)
        val store = store()
        store.refreshManifest()
        store.download("en-de")
        val state = awaitTerminal(store, "en-de")
        assertTrue(state.toString(), state is ModelState.Ready)
        val dir = (state as ModelState.Ready).file
        assertEquals("weights", File(dir, "sub/encoder.onnx").readText())
        assertEquals(sha(pack), File(dir, ".sha256").readText())
        assertEquals(dir, store.readyDir("en-de"))
    }

    @Test fun `a ready pack survives a restart without the network`() = runBlocking {
        val pack = zip("meta.json" to "{}")
        publish(pack)
        val dir = tmp.newFolder()
        store(dir).apply { refreshManifest(); download("en-de"); awaitTerminal(this, "en-de") }
        val again = TranslationPackStore(dir, client, scope, "https://offline.test", freeBytes = { Long.MAX_VALUE })
        assertTrue(again.supports("de"))
        assertTrue(again.stateOf("de") is ModelState.Ready)
    }

    @Test fun `a wrong hash is rejected as corrupted and leaves nothing behind`() = runBlocking {
        publish(zip("meta.json" to "{}"), sha = "0".repeat(64))
        val store = store()
        store.refreshManifest()
        store.download("en-de")
        val state = awaitTerminal(store, "en-de")
        assertEquals(ModelState.Failed(ModelFailure.CORRUPTED), state)
        assertNull(store.readyDir("en-de"))
    }

    @Test fun `menu statuses follow the pack state and skip languages missing from the manifest`() {
        val manifest = ModelManifest(
            packs = mapOf("en-de" to PackRef("a", 1, "x"), "en-sla" to PackRef("b", 1, "y"), "en-fr" to PackRef("c", 1, "z")),
            languages = mapOf("de" to LanguageRef("en-de"), "pl" to LanguageRef("en-sla", ">>pol<<"), "fr" to LanguageRef("en-fr")),
        )
        val statuses = packStatuses(
            manifest,
            mapOf("en-de" to ModelState.Ready(File("d")), "en-sla" to ModelState.Downloading(25, 100), "en-fr" to ModelState.Verifying),
        )
        assertEquals(com.example.myapplication.media.subtitles.PackStatus.Ready, statuses["de"])
        assertEquals(com.example.myapplication.media.subtitles.PackStatus.Loading(0.25f), statuses["pl"])
        assertEquals(com.example.myapplication.media.subtitles.PackStatus.Loading(1f), statuses["fr"])
        assertNull(statuses["ja"])
        assertEquals(com.example.myapplication.media.subtitles.PackStatus.Missing, packStatuses(manifest, emptyMap())["de"])
        assertTrue(packStatuses(null, emptyMap()).isEmpty())
    }

    @Test fun `an archive that climbs out of its folder is refused`() {
        val evil = tmp.newFile("evil.zip").apply { writeBytes(zip("../escaped.txt" to "x")) }
        val target = tmp.newFolder("target")
        assertFalse(TranslationPackStore.unzip(evil, target))
        assertFalse(File(target.parentFile, "escaped.txt").exists())
    }

    @Test fun `a new manifest hash does not throw away a downloaded pack`() = runBlocking {
        val v1 = zip("meta.json" to "{\"v\":1}")
        publish(v1)
        val dir = tmp.newFolder()
        val store = store(dir)
        store.refreshManifest(); store.download("en-de"); awaitTerminal(store, "en-de")
        val v2 = zip("meta.json" to "{\"v\":2}")
        publish(v2)
        store.refreshManifest()
        assertTrue(store.stateOf("de") is ModelState.Ready)
        // И после перезапуска приложения с тем же новым манифестом на диске.
        val again = TranslationPackStore(dir, client, scope, "https://offline.test", freeBytes = { Long.MAX_VALUE })
        assertTrue(again.stateOf("de") is ModelState.Ready)
    }

    @Test fun `an unpacked folder without the finished mark is not ready`() = runBlocking {
        publish(zip("meta.json" to "{}"))
        val dir = tmp.newFolder()
        File(dir, "en-de").mkdirs()
        File(dir, "en-de/encoder.onnx").writeText("half")
        val store = store(dir)
        store.refreshManifest()
        assertEquals(ModelState.Absent, store.stateOf("de"))
    }
}
