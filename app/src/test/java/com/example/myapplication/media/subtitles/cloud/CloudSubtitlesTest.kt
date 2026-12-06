package com.example.myapplication.media.subtitles.cloud

import com.example.myapplication.media.source.VetroSubtitleTrack
import com.example.myapplication.media.subtitles.CloudUi
import com.example.myapplication.media.subtitles.OpenSubtitlesUi
import com.example.myapplication.media.subtitles.SubtitleLoad
import com.example.myapplication.media.subtitles.SubtitleMenuAction
import com.example.myapplication.media.subtitles.SubtitleOffer
import com.example.myapplication.media.subtitles.SubtitlePage
import com.example.myapplication.media.subtitles.SubtitleSource
import com.example.myapplication.media.subtitles.WhisperUi
import com.example.myapplication.media.subtitles.activeSubtitleSource
import com.example.myapplication.media.subtitles.cloudSource
import com.example.myapplication.media.subtitles.subtitleMenu
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CloudSubtitlesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val doneOk = """{"t":"done","src":"en","target":"ru","skill_version":"1","model":"gemma-4","fallback_used":[],"failed":[],"quality":{"checked":2,"failed":0}}"""
    private val meta = """{"t":"meta","src":"en","target":"ru","cues":2,"batches":1,"skill":"1"}"""

    @Test
    fun `status maps every server answer`() {
        assertEquals(CloudStatus.Disabled, CloudProtocol.status(200, """{"enabled":false}"""))
        assertEquals(CloudStatus.NotEntitled, CloudProtocol.status(200, """{"enabled":true,"entitled":false}"""))
        assertEquals(
            CloudStatus.Entitled("pro", 3, 60),
            CloudProtocol.status(200, """{"enabled":true,"entitled":true,"plan":"pro","expires_at":1,"used":3,"limit":60}"""),
        )
        assertEquals(CloudStatus.Unavailable, CloudProtocol.status(401, """{"error":"missing_key"}"""))
        assertEquals(CloudStatus.Unavailable, CloudProtocol.status(200, "не json"))
    }

    @Test
    fun `failures map to reasons the user can act on`() {
        assertEquals(CloudFailure.SUBSCRIPTION_REQUIRED, CloudProtocol.failure(402, """{"error":"subscription_required"}""").reason)
        val quota = CloudProtocol.failure(429, """{"error":"quota_exceeded","used":60,"limit":60}""")
        assertEquals(CloudFailure.QUOTA_EXCEEDED, quota.reason)
        assertEquals(60 to 60, quota.used to quota.limit)
        assertEquals(CloudFailure.RATE_LIMITED, CloudProtocol.failure(429, """{"error":"rate_limited"}""").reason)
        assertEquals(CloudFailure.TOO_LARGE, CloudProtocol.failure(413, "{}").reason)
        assertEquals(CloudFailure.NO_CUES, CloudProtocol.failure(422, "{}").reason)
        assertEquals(CloudFailure.DISABLED, CloudProtocol.failure(503, """{"error":"subs_disabled"}""").reason)
        assertEquals(CloudFailure.DISABLED, CloudProtocol.failure(401, "{}").reason)
        assertEquals(CloudFailure.SERVER, CloudProtocol.failure(500, "oops").reason)
    }

    @Test
    fun `a finished stream collects cues in time order`() {
        val result = CloudProtocol.stream(
            sequenceOf(
                meta,
                """{"t":"batch","cues":[{"i":3,"a":9000,"b":11000,"x":"Третья"},{"i":4,"a":12000,"b":13000,"x":"Четвёртая"}]}""",
                """{"t":"batch","cues":[{"i":1,"a":1000,"b":3000,"x":"Первая"}]}""",
                "",
                doneOk,
            ),
        ) as CloudTranslation.Done
        assertEquals(listOf("Первая", "Третья", "Четвёртая"), result.cues.map { it.text })
        assertEquals(0, result.failed)
        assertEquals("en", result.src)
    }

    @Test
    fun `failed ids are counted and a cut stream is a network failure`() {
        val withFailures = CloudProtocol.stream(
            sequenceOf(meta, """{"t":"batch","cues":[{"i":1,"a":0,"b":1,"x":"a"}]}""", """{"t":"done","src":"en","failed":[2,5]}"""),
        ) as CloudTranslation.Done
        assertEquals(2, withFailures.failed)

        val cut = CloudProtocol.stream(sequenceOf(meta, """{"t":"batch","cues":[{"i":1,"a":0,"b":1,"x":"a"}]}"""))
        assertEquals(CloudFailure.NETWORK, (cut as CloudTranslation.Failure).reason)
        assertEquals(CloudFailure.SERVER, (CloudProtocol.stream(sequenceOf(meta, """{"t":"error","error":"internal"}""")) as CloudTranslation.Failure).reason)
        assertTrue(CloudProtocol.stream(sequenceOf(meta, """{"t":"same_language"}""")) is CloudTranslation.SameLanguage)
    }

    @Test
    fun `single answer is same language or a server failure`() {
        assertEquals(CloudTranslation.SameLanguage("ru"), CloudProtocol.single("""{"same_language":true,"src":"ru"}"""))
        assertTrue(CloudProtocol.single("{}") is CloudTranslation.Failure)
    }

    @Test
    fun `srt encoding numbers cues and pads time`() {
        val srt = CloudSrt.encode(listOf(CloudCue(1_500, 3_000, "Hi"), CloudCue(3_723_004, 3_725_000, "A\nB")))
        assertEquals("1\n00:00:01,500 --> 00:00:03,000\nHi\n\n2\n01:02:03,004 --> 01:02:05,000\nA\nB\n\n", srt)
    }

    @Test
    fun `track key is stable per file and language and marks cloud tracks`() {
        val ru = cloudTrackKey(123, "ru")
        assertEquals(ru, cloudTrackKey(123, "ru"))
        assertTrue(ru != cloudTrackKey(123, "en"))
        assertTrue(ru != cloudTrackKey(124, "ru"))
        assertTrue(isCloudTrackKey(ru))
        assertFalse("файлы OpenSubtitles не пересекаются с облачными", isCloudTrackKey(99_999_999L))
    }

    @Test
    fun `decode keeps utf8, falls back to the language single-byte charset`() {
        assertEquals("Привет", CloudSubtitleService.decode("Привет".toByteArray(Charsets.UTF_8), "ru"))
        assertEquals("Привет", CloudSubtitleService.decode(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "Привет".toByteArray(Charsets.UTF_8), "ru"))
        assertEquals("Привет", CloudSubtitleService.decode("Привет".toByteArray(charset("windows-1251")), "ru"))
        assertEquals("café", CloudSubtitleService.decode("café".toByteArray(charset("windows-1252")), "fr"))
    }

    private class FakeApi(var next: CloudTranslation) : CloudSubtitleApi {
        val requests = mutableListOf<CloudRequest>()
        override suspend fun status() = CloudStatus.Entitled("pro", 0, 60)
        override suspend fun translate(request: CloudRequest): CloudTranslation {
            requests += request
            return next
        }
        override suspend fun sources(query: WyzieQuery): List<WyzieOffer> = emptyList()
        var file: CloudFile = CloudFile.Failed(CloudTranslation.Failure(CloudFailure.SERVER))
        var fileCalls = 0
        override suspend fun file(ref: String): CloudFile {
            fileCalls++
            return file
        }
    }

    private fun sourceTrack(text: String = "1\n00:00:01,000 --> 00:00:02,000\nHello\n\n"): VetroSubtitleTrack {
        val file = tmp.newFile().apply { writeText(text) }
        return VetroSubtitleTrack(url = file.toURI().toString(), lang = "en", id = "opensubtitles:42")
    }

    private val offer = SubtitleOffer(fileId = 42, language = "en", release = null, hearingImpaired = false)
    private val done = CloudTranslation.Done(listOf(CloudCue(1_000, 2_000, "Привет")), failed = 0, src = "en")

    @Test
    fun `a translated episode is written once and reused`() = runBlocking {
        val api = FakeApi(done)
        var loads = 0
        val service = CloudSubtitleService(api, { loads++; SubtitleLoad.Loaded(sourceTrack()) }, tmp.newFolder("out"))

        val first = service.translate(offer, "ru", CloudMeta(title = "Show"), fromMs = 5_000, ru = true) as CloudResult.Loaded
        assertEquals("opensubtitles:${cloudTrackKey(42, "ru")}", first.track.id)
        assertEquals("ИИ · Русский", first.track.label)
        assertEquals("application/x-subrip", first.track.mimeType)
        assertEquals("ru", api.requests.single().target)
        assertEquals("en", api.requests.single().providerLanguage)
        assertEquals(5_000L, api.requests.single().fromMs)
        assertTrue(api.requests.single().srt!!.contains("Hello"))
        assertNull(api.requests.single().sourceRef)
        assertEquals(CloudSrt.encode(done.cues), File(java.net.URI(first.track.url)).readText())

        val second = service.translate(offer, "ru", CloudMeta(), 0, ru = true)
        assertTrue(second is CloudResult.Loaded)
        assertEquals("повторно не запрашиваем ни файл, ни облако", 1, loads)
        assertEquals(1, api.requests.size)
    }

    @Test
    fun `a partly translated file is kept apart so the next try asks again`() = runBlocking {
        val api = FakeApi(done.copy(failed = 2))
        val service = CloudSubtitleService(api, { SubtitleLoad.Loaded(sourceTrack()) }, tmp.newFolder("out"))
        val first = service.translate(offer, "ru", CloudMeta(), 0, ru = false) as CloudResult.Loaded
        assertTrue(first.track.url.contains("partial"))
        assertEquals("AI · Russian", first.track.label)
        service.translate(offer, "ru", CloudMeta(), 0, ru = false)
        assertEquals(2, api.requests.size)
    }

    @Test
    fun `source and cloud failures are passed on without writing files`() = runBlocking {
        val dir = tmp.newFolder("out")
        val noSource = CloudSubtitleService(FakeApi(done), { SubtitleLoad.QuotaExhausted }, dir)
        assertEquals(CloudResult.SourceFailed(SubtitleLoad.QuotaExhausted), noSource.translate(offer, "ru", CloudMeta(), 0, true))

        val denied = CloudTranslation.Failure(CloudFailure.SUBSCRIPTION_REQUIRED)
        val noRights = CloudSubtitleService(FakeApi(denied), { SubtitleLoad.Loaded(sourceTrack()) }, dir)
        assertEquals(CloudResult.Cloud(denied), noRights.translate(offer, "ru", CloudMeta(), 0, true))

        val same = CloudSubtitleService(FakeApi(CloudTranslation.SameLanguage("ru")), { SubtitleLoad.Loaded(sourceTrack()) }, dir)
        assertEquals(CloudResult.SameLanguage, same.translate(offer, "ru", CloudMeta(), 0, true))
        assertEquals(0, dir.listFiles().orEmpty().size)
    }

    // ---- меню ----

    private val whisper = WhisperUi(entitled = true, durationKnown = true)
    private fun os(offers: List<SubtitleOffer> = listOf(offer), cloud: CloudUi? = CloudUi(), configured: Boolean = true, searching: Boolean = false) =
        OpenSubtitlesUi(configured = configured, offers = offers, searching = searching, cloud = cloud)

    @Test
    fun `the search row is there with or without a subscription`() {
        fun root(ui: OpenSubtitlesUi) = subtitleMenu(SubtitlePage.ROOT, emptyList(), ui, whisper, ru = true).map { it.label }
        assertEquals(listOf("Выкл", "Поиск субтитров", "Генерация субтитров", "OpenSubtitles"), root(os()))
        assertEquals(listOf("Выкл", "Поиск субтитров", "Генерация субтитров", "OpenSubtitles"), root(os(cloud = null)))
    }

    @Test
    fun `translation rows are keyed to the cloud track of the source file`() {
        val page = subtitleMenu(SubtitlePage.SEARCH, emptyList(), os(), whisper, ru = true)
        val russian = page.first { it.id == "ai:ru" }
        assertEquals("search:ru", russian.action)
        assertEquals(cloudTrackKey(42, "ru").toString(), russian.externalKey)
        assertFalse("выбор языка закрывает меню", russian.keepsMenuOpen)
        assertEquals(SubtitleMenuAction.SearchLanguage("ru"), SubtitleMenuAction.decode(russian.action))
        assertNotNull(page.firstOrNull { it.id == "ai:ja" })
    }

    private val wyzieEn = WyzieOffer(ref = "ref-en", language = "en", release = "WEB", hearingImpaired = false)
    private val wyzieJa = WyzieOffer(ref = "ref-ja", language = "ja", release = null, hearingImpaired = false)

    @Test
    fun `source file prefers English and the server file over OpenSubtitles`() {
        val ru = offer.copy(fileId = 7, language = "ru")
        assertEquals(CloudSource.OpenSubtitles(offer), cloudSource(listOf(ru, offer), emptyList()))
        assertEquals(CloudSource.OpenSubtitles(ru), cloudSource(listOf(ru), emptyList()))
        assertEquals(CloudSource.Wyzie(wyzieEn), cloudSource(listOf(offer), listOf(wyzieJa, wyzieEn)))
        assertEquals(CloudSource.Wyzie(wyzieJa), cloudSource(emptyList(), listOf(wyzieJa)))
        assertNull(cloudSource(emptyList(), emptyList()))
    }

    @Test
    fun `server file keys do not collide with OpenSubtitles files and are stable`() {
        val key = CloudSource.Wyzie(wyzieEn).key
        assertEquals(key, CloudSource.Wyzie(wyzieEn.copy()).key)
        assertTrue(key >= 2_000_000_000L)
        assertTrue(CloudSource.Wyzie(wyzieJa).key != key)
        assertTrue(isCloudTrackKey(cloudTrackKey(key, "ru")))
    }

    @Test
    fun `sources parse the server list and skip broken rows`() {
        val body = """{"items":[{"ref":"abc","lang":"en","release":"WEB","hi":true,"src":"charlie","n":5},{"lang":"ru"},{"ref":"d","lang":"ja","release":""}]}"""
        assertEquals(
            listOf(WyzieOffer("abc", "en", "WEB", true), WyzieOffer("d", "ja", null, false)),
            CloudProtocol.sources(200, body),
        )
        assertEquals(emptyList<WyzieOffer>(), CloudProtocol.sources(402, body))
        assertEquals(emptyList<WyzieOffer>(), CloudProtocol.sources(200, "не json"))
        assertEquals(CloudStatus.Entitled("pro", 0, 60, sources = true), CloudProtocol.status(200, """{"enabled":true,"entitled":true,"plan":"pro","used":0,"limit":60,"sources":true}"""))
    }

    @Test
    fun `a server file is translated by reference without downloading it on the phone`() = runBlocking {
        val api = FakeApi(done)
        var loads = 0
        val service = CloudSubtitleService(api, { loads++; SubtitleLoad.Failed }, tmp.newFolder("out"))
        val result = service.translate(CloudSource.Wyzie(wyzieEn), "ru", CloudMeta(), fromMs = 0, ru = true) as CloudResult.Loaded
        val request = api.requests.single()
        assertNull(request.srt)
        assertEquals("ref-en", request.sourceRef)
        assertEquals("en", request.providerLanguage)
        assertEquals(0, loads)
        assertEquals("opensubtitles:${cloudTrackKey(CloudSource.Wyzie(wyzieEn).key, "ru")}", result.track.id)
        service.translate(CloudSource.Wyzie(wyzieEn), "ru", CloudMeta(), 0, ru = true)
        assertEquals("повторный запуск берёт готовый файл", 1, api.requests.size)
    }

    @Test
    fun `search works with server files alone, without an OpenSubtitles account`() {
        val ui = os(offers = emptyList(), configured = false, cloud = CloudUi(wyzie = listOf(wyzieEn), sourcesEnabled = true))
        val page = subtitleMenu(SubtitlePage.SEARCH, emptyList(), ui, whisper, ru = true)
        assertEquals(cloudTrackKey(CloudSource.Wyzie(wyzieEn).key, "ru").toString(), page.first { it.id == "ai:ru" }.externalKey)
        assertEquals(CloudSource.Wyzie(wyzieEn).key.toString(), page.first { it.id == "sr:en" }.externalKey)
    }

    @Test
    fun `a cloud track marks its own source, not OpenSubtitles`() {
        assertEquals(SubtitleSource.SEARCH, activeSubtitleSource(emptyList(), os(cloud = CloudUi(searchActive = true)).copy(active = false), whisper))
        assertEquals(SubtitleSource.GENERATED, activeSubtitleSource(emptyList(), os(cloud = CloudUi(generatedActive = true)).copy(active = false), whisper))
        assertEquals(SubtitleSource.OPENSUBTITLES, activeSubtitleSource(emptyList(), os().copy(active = true), whisper))
    }

    @Test
    fun `track keys tell apart server files, translated files and translated generations`() {
        val wyzie = CloudSource.Wyzie(wyzieEn).key
        assertTrue(isWyzieFileKey(wyzie))
        assertFalse(isCloudTrackKey(wyzie))
        val translated = cloudTrackKey(wyzie, "ru")
        assertTrue(isCloudTrackKey(translated))
        assertFalse(isGeneratedTrackKey(translated))
        assertFalse(isWyzieFileKey(translated))
        val generated = CloudSource.Generated("whisper|1|s1|e1", "ja", "x").key
        assertFalse(isWyzieFileKey(generated))
        val generatedTrack = cloudTrackKey(generated, "ru")
        assertTrue(isCloudTrackKey(generatedTrack))
        assertTrue(isGeneratedTrackKey(generatedTrack))
        assertEquals("ключ стабилен", generated, CloudSource.Generated("whisper|1|s1|e1", "", "y").key)
        assertTrue(generated != CloudSource.Generated("whisper|1|s1|e2", "ja", "x").key)
    }

    @Test
    fun `a generated transcript is translated from its own text, with an unknown speech language left to the server`() = runBlocking {
        val api = FakeApi(done)
        val service = CloudSubtitleService(api, { SubtitleLoad.Failed }, tmp.newFolder("out"))
        val srt = "1\n00:00:01,000 --> 00:00:02,000\nHello\n\n"
        val result = service.translate(CloudSource.Generated("k1", "en", srt), "ru", CloudMeta(), 0, true) as CloudResult.Loaded
        val request = api.requests.single()
        assertEquals(srt, request.srt)
        assertNull(request.sourceRef)
        assertEquals("en", request.providerLanguage)
        assertTrue(isGeneratedTrackKey(result.track.id!!.removePrefix("opensubtitles:").toLong()))
        service.translate(CloudSource.Generated("k2", "", srt), "ru", CloudMeta(), 0, true)
        assertNull(api.requests.last().providerLanguage)
    }

    @Test
    fun `a server file is loaded as is, cached on disk and keeps its own language`() = runBlocking {
        val api = FakeApi(done).apply { file = CloudFile.Text("1\n00:00:01,000 --> 00:00:02,000\nHello\n\n") }
        val service = CloudSubtitleService(api, { SubtitleLoad.Failed }, tmp.newFolder("out"))
        val loaded = service.loadWyzie(wyzieEn, ru = true) as CloudResult.Loaded
        assertEquals("opensubtitles:${CloudSource.Wyzie(wyzieEn).key}", loaded.track.id)
        assertEquals("en", loaded.track.lang)
        assertEquals("Английский", loaded.track.label)
        assertEquals("application/x-subrip", loaded.track.mimeType)
        assertEquals(0, api.requests.size)
        service.loadWyzie(wyzieEn, ru = true)
        assertEquals("повторно файл не запрашивается", 1, api.fileCalls)

        api.file = CloudFile.Text("\uFEFFWEBVTT\n\n00:01.000 --> 00:02.000\nHi\n")
        val vtt = service.loadWyzie(wyzieJa, ru = false) as CloudResult.Loaded
        assertEquals("text/vtt", vtt.track.mimeType)
        assertEquals("Japanese", vtt.track.label)
    }

    @Test
    fun `a server file that cannot be fetched is a cloud failure, nothing is cached`() = runBlocking {
        val api = FakeApi(done)
        val dir = tmp.newFolder("out")
        val service = CloudSubtitleService(api, { SubtitleLoad.Failed }, dir)
        api.file = CloudFile.Failed(CloudTranslation.Failure(CloudFailure.SUBSCRIPTION_REQUIRED))
        assertEquals(CloudResult.Cloud(CloudTranslation.Failure(CloudFailure.SUBSCRIPTION_REQUIRED)), service.loadWyzie(wyzieEn, true))
        assertEquals(0, dir.listFiles().orEmpty().size)
    }
}
