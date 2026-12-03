package com.example.myapplication.media.subtitles.whisper

import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WhisperSubtitlesTest {

    @Test
    fun `plan starts at the viewer with short chunks that grow, then wraps to the beginning`() {
        val ramp = longArrayOf(10_000, 20_000, 30_000)
        val plan = WhisperSubtitleManager.progressivePlan(durationMs = 250_000, fromMs = 130_000, covered = emptyList(), ramp = ramp)
        assertEquals(
            listOf(
                130_000L until 140_000L, 140_000L until 160_000L, 160_000L until 190_000L,
                190_000L until 250_000L,
                0L until 60_000L, 60_000L until 120_000L, 120_000L until 130_000L,
            ),
            plan,
        )
    }

    @Test
    fun `plan skips what is done and never overlaps it`() {
        val plan = WhisperSubtitleManager.progressivePlan(
            durationMs = 200_000, fromMs = 20_000, covered = listOf(0L until 30_000L, 50_000L until 80_000L),
            ramp = longArrayOf(10_000, 20_000),
        )
        assertEquals(
            listOf(30_000L until 40_000L, 40_000L until 50_000L, 80_000L until 140_000L, 140_000L until 200_000L),
            plan,
        )
        for (a in plan) for (b in plan) if (a !== b) assertTrue(a.last < b.first || b.last < a.first)
    }

    @Test
    fun `everything covered means nothing to do`() {
        assertTrue(WhisperSubtitleManager.progressivePlan(120_000, 0, listOf(0L until 120_000L)).isEmpty())
        assertTrue(WhisperSubtitleManager.progressivePlan(0, 0, emptyList()).isEmpty())
    }

    @Test
    fun `default ramp opens with a short chunk and ends at the usual minute`() {
        val plan = WhisperSubtitleManager.progressivePlan(durationMs = 600_000, fromMs = 0, covered = emptyList())
        val sizes = plan.map { it.last + 1 - it.first }
        assertEquals(8_000L, sizes.first())
        assertTrue(sizes.zipWithNext().take(4).all { (a, b) -> b >= a })
        assertEquals(WhisperSubtitleManager.CHUNK_MS, sizes[WhisperSubtitleManager.RAMP_MS.size])
        assertEquals(600_000L, sizes.sum())
    }

    @Test
    fun `next chunk follows the playhead and outgrows the cost of the previous one`() {
        val m = WhisperSubtitleManager
        // Первый кусок: цены ещё нет, короткий.
        assertEquals(100_000L until 108_000L, m.nextChunk(600_000, 100_000, emptyList(), 0, 0))
        // Прошлый кусок стоил 30 с, а видео ушло на 130 с: берём от 130 с и не короче 45 с (1,5 цены).
        assertEquals(130_000L until 175_000L, m.nextChunk(600_000, 130_000, listOf(100_000L until 108_000L), 1, 30_000))
        // Дешёвые куски на рост не влияют: идёт обычная лесенка.
        assertEquals(108_000L until 120_000L, m.nextChunk(600_000, 100_000, listOf(100_000L until 108_000L), 1, 2_000))
        // Рост ограничен 90 с.
        assertEquals(0L until 90_000L, m.nextChunk(600_000, 0, emptyList(), 2, 120_000))
        // Всё распознано — куска нет.
        assertEquals(null, m.nextChunk(60_000, 0, listOf(0L until 60_000L), 0, 0))
    }

    @Test
    fun `progress knows which places are already recognized`() {
        val progress = WhisperProgress(WhisperStatus.RUNNING, emptyList(), 8_000, 100_000, null, covered = listOf(listOf(70_000L, 78_000L)))
        assertTrue(progress.covers(70_000))
        assertTrue(progress.covers(77_999))
        assertTrue(!progress.covers(78_000))
        assertTrue(!progress.covers(10_000))
    }

    @Test
    fun `covered ranges merge`() {
        assertEquals(
            listOf(listOf(0L, 180_000L), listOf(240_000L, 300_000L)),
            WhisperSubtitleManager.mergeRanges(listOf(listOf(60_000L, 120_000L), listOf(0L, 60_000L), listOf(240_000L, 300_000L), listOf(120_000L, 180_000L))),
        )
    }

    @Test
    fun `device profile picks a lighter model for weaker phones`() {
        val gb = 1024L * 1024 * 1024
        assertEquals(WhisperModel.SMALL, WhisperDeviceProfile.recommended(12 * gb, 8, arm64 = true))
        assertEquals(WhisperModel.BASE, WhisperDeviceProfile.recommended(4 * gb, 8, arm64 = true))
        assertEquals(WhisperModel.TINY, WhisperDeviceProfile.recommended(2 * gb, 8, arm64 = true))
        assertEquals(WhisperModel.TINY, WhisperDeviceProfile.recommended(12 * gb, 8, arm64 = false))
        assertTrue(WhisperDeviceProfile.isTooHeavy(WhisperModel.SMALL, WhisperModel.BASE))
        assertEquals(6, WhisperDeviceProfile.threads(8))
        assertEquals(1, WhisperDeviceProfile.threads(1))
    }

    private class FakeEngine : Recognizer {
        val languages = mutableListOf<String?>()
        var calls = 0
        override val id = "SMALL"
        override val cloud = false
        override suspend fun transcribeWords(pcm: FloatArray, language: String?, threads: Int) = transcribe(pcm, language, threads) {}
        override suspend fun transcribe(pcm: FloatArray, language: String?, threads: Int, onProgress: (Int) -> Unit): Transcription {
            calls++
            languages += language
            // Реплика на 2-й секунде куска и служебная метка, которую надо выбросить.
            return Transcription("ru", listOf(SubtitleCue(2_000, 4_000, "Реплика ${pcm.size}"), SubtitleCue(5_000, 6_000, "[BLANK_AUDIO]")))
        }
    }

    @Test
    fun `manager shifts cues to video time, caches them and never redoes a chunk`() = kotlinx.coroutines.runBlocking {
        val dir = java.nio.file.Files.createTempDirectory("whisper").toFile()
        val engine = FakeEngine()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob())
        val manager = WhisperSubtitleManager(
            extract = { _, range -> FloatArray(((range.last + 1 - range.first) / 1000).toInt()) },
            cache = WhisperSubtitleCache(dir),
            scope = scope,
            threads = 4,
        )
        val request = WhisperRequest(
            key = "anime:1:s1:e2:dub", mediaItem = androidx.media3.common.MediaItem.EMPTY,
            sourceFactory = FakeFactory, durationMs = 150_000, fromMs = 70_000,
            language = WhisperLanguage.AUTO, recognizer = engine,
        )
        manager.start(request)
        val done = kotlinx.coroutines.withTimeout(5_000) {
            manager.progress(request.key).first { it?.status == WhisperStatus.DONE }!!
        }
        // Куски от 70-й секунды: 8, 12, 20, 30, 45 с (до конца), затем начало 0–60 и 60–70.
        assertEquals(listOf(2_000L, 62_000L, 72_000L, 80_000L, 92_000L, 112_000L, 142_000L), done.cues.map { it.startMs })
        assertEquals(150_000L, done.coveredMs)
        assertEquals(listOf(listOf(0L, 150_000L)), done.covered)
        assertEquals(7, engine.calls)
        // Язык определён на первом куске — дальше распознаётся с ним.
        assertEquals(listOf<String?>(null) + List(6) { "ru" }, engine.languages)
        // Повторное открытие: всё из кэша, движок не зовётся.
        assertEquals(WhisperStatus.DONE, manager.cached(request.key, 150_000)?.status)
        manager.start(request)
        kotlinx.coroutines.withTimeout(5_000) { manager.progress(request.key).first { it?.status == WhisperStatus.DONE } }
        assertEquals(7, engine.calls)
        scope.cancel()
    }

    /** Английский от Whisper: фраза разорвана на две реплики, как это делает распознавание по паузам. */
    private class EnglishEngine(private val canTranslate: Boolean = true) : Recognizer {
        override val id = "SMALL"
        override val cloud = false
        override suspend fun transcribeWords(pcm: FloatArray, language: String?, threads: Int) = transcribe(pcm, language, threads) {}
        override suspend fun transcribe(pcm: FloatArray, language: String?, threads: Int, onProgress: (Int) -> Unit) =
            Transcription("ja", listOf(SubtitleCue(1_000, 2_000, "I told you"), SubtitleCue(2_100, 4_000, "not to come here.")))
        override suspend fun transcribeToEnglish(pcm: FloatArray, language: String?, threads: Int) =
            if (canTranslate) transcribe(pcm, language, threads) {} else null
    }

    private fun translationRequest(engine: Recognizer, translation: com.example.myapplication.media.subtitles.translation.PhraseTranslator?) =
        WhisperRequest(
            key = "anime:1:to-de", mediaItem = androidx.media3.common.MediaItem.EMPTY,
            // 8 секунд — ровно первый короткий кусок: движок отдаёт реплики один раз.
            sourceFactory = FakeFactory, durationMs = 8_000, fromMs = 0,
            language = WhisperLanguage.AUTO, recognizer = engine, translation = translation,
        )

    @Test
    fun `translation gets whole sentences and lands back on the original cue windows`() = kotlinx.coroutines.runBlocking {
        val dir = java.nio.file.Files.createTempDirectory("whisper").toFile()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob())
        val manager = WhisperSubtitleManager({ _, _ -> FloatArray(1) }, WhisperSubtitleCache(dir), scope, 4)
        val seen = mutableListOf<String>()
        val request = translationRequest(EnglishEngine()) { text -> seen += text; "Ich habe dir gesagt, du sollst nicht herkommen." }
        manager.start(request)
        val done = kotlinx.coroutines.withTimeout(5_000) { manager.progress(request.key).first { it?.status == WhisperStatus.DONE }!! }
        // Переводчик увидел одно целое предложение, а не две реплики по отдельности.
        assertEquals(listOf("I told you not to come here."), seen)
        assertEquals(listOf(1_000L, 2_100L), done.cues.map { it.startMs })
        assertEquals("Ich habe dir gesagt, du sollst nicht herkommen.", done.cues.joinToString(" ") { it.text })
        scope.cancel()
    }

    @Test
    fun `translation without an on-device translate task fails instead of showing the wrong language`() = kotlinx.coroutines.runBlocking {
        val dir = java.nio.file.Files.createTempDirectory("whisper").toFile()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob())
        val manager = WhisperSubtitleManager({ _, _ -> FloatArray(1) }, WhisperSubtitleCache(dir), scope, 4)
        val request = translationRequest(EnglishEngine(canTranslate = false)) { it }
        manager.start(request)
        val failed = kotlinx.coroutines.withTimeout(5_000) { manager.progress(request.key).first { it?.status == WhisperStatus.FAILED }!! }
        assertTrue(failed.cues.isEmpty())
        scope.cancel()
    }

    @Test
    fun `english needs no translator, Whisper's own cues stay as they are`() = kotlinx.coroutines.runBlocking {
        val dir = java.nio.file.Files.createTempDirectory("whisper").toFile()
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob())
        val manager = WhisperSubtitleManager({ _, _ -> FloatArray(1) }, WhisperSubtitleCache(dir), scope, 4)
        val request = translationRequest(EnglishEngine(), com.example.myapplication.media.subtitles.translation.PhraseTranslator.Identity)
        manager.start(request)
        val done = kotlinx.coroutines.withTimeout(5_000) { manager.progress(request.key).first { it?.status == WhisperStatus.DONE }!! }
        assertEquals(listOf("I told you", "not to come here."), done.cues.map { it.text })
        assertEquals(listOf(1_000L, 2_100L), done.cues.map { it.startMs })
        scope.cancel()
    }

    private object FakeFactory : androidx.media3.exoplayer.source.MediaSource.Factory {
        override fun setDrmSessionManagerProvider(p: androidx.media3.exoplayer.drm.DrmSessionManagerProvider) = this
        override fun setLoadErrorHandlingPolicy(p: androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy) = this
        override fun getSupportedTypes(): IntArray = intArrayOf()
        override fun createMediaSource(mediaItem: androidx.media3.common.MediaItem): androidx.media3.exoplayer.source.MediaSource = error("unused")
    }
}
