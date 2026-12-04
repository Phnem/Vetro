package com.example.myapplication.media.subtitles.sync

import com.example.myapplication.media.subtitles.whisper.SubtitleCue
import kotlin.math.abs
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleSyncTest {

    /** Случайные фразы по 1,5–4,5 с с паузами 0,4–3,5 с: как диалог, без периодичности. */
    private fun phrases(totalMs: Long, seed: Int): List<SubtitleCue> {
        val random = Random(seed)
        val cues = ArrayList<SubtitleCue>()
        var t = 5_000L
        while (t < totalMs - 8_000) {
            val length = random.nextLong(1_500, 4_500)
            cues += SubtitleCue(t, t + length, "реплика ${cues.size}")
            t += length + random.nextLong(400, 3_500)
        }
        return cues
    }

    /** Звук по «правде»: шум 0,2 там, где говорят, 0,01 в паузах. */
    private fun pcmOf(truth: List<SubtitleCue>, fromMs: Long, toMs: Long, seed: Int = 7): FloatArray {
        val random = Random(seed + fromMs.toInt())
        val out = FloatArray(((toMs - fromMs) * 16).toInt())
        var cue = 0
        for (ms in 0 until (toMs - fromMs)) {
            val t = fromMs + ms
            while (cue < truth.size && truth[cue].endMs <= t) cue++
            val speaking = cue < truth.size && truth[cue].startMs <= t
            val amplitude = if (speaking) 0.2f else 0.01f
            for (k in 0 until 16) out[(ms * 16 + k).toInt()] = (random.nextFloat() * 2 - 1) * amplitude
        }
        return out
    }

    private fun shifted(cues: List<SubtitleCue>, offsetMs: Long) =
        cues.map { it.copy(startMs = it.startMs + offsetMs, endMs = it.endMs + offsetMs) }

    private fun analyze(subtitles: List<SubtitleCue>, truth: List<SubtitleCue>, durationMs: Long): SyncReport =
        runBlocking {
            SubtitleSyncAnalyzer().analyze(subtitles, durationMs, { from, to -> pcmOf(truth, from, to) })
        }

    // --- корреляция ---

    private fun blocks(bins: Int, seed: Int): FloatArray {
        val random = Random(seed)
        val out = FloatArray(bins)
        var i = 0
        while (i < bins) {
            val on = random.nextBoolean()
            val len = random.nextInt(8, 40)
            for (j in i until minOf(bins, i + len)) out[j] = if (on) 1f else 0f
            i += len
        }
        return out
    }

    @Test
    fun `speech 2,3 s later than cues gives shift +2300`() {
        val pattern = blocks(2_000, 1)
        val random = Random(2)
        val speech = FloatArray(1_000) { (pattern[500 + it] * 0.9f + random.nextFloat() * 0.1f) }
        // Реплики совпадают с речью, сдвинутой на 23 ячейки от места «без сдвига» (ячейка 100).
        val cue = FloatArray(600) { pattern[500 + 123 + it] }
        val estimate = estimateShift(speech, cue, cueStartInSpeech = 100)
        assertNotNull(estimate)
        assertEquals(2_300.0, estimate!!.shiftMs.toDouble(), 100.0)
        assertTrue(estimate.confident)
    }

    @Test
    fun `speech earlier than cues gives a negative shift`() {
        val pattern = blocks(2_000, 3)
        val speech = FloatArray(1_000) { pattern[500 + it] }
        val cue = FloatArray(600) { pattern[500 + 100 - 41 + it] }
        val estimate = estimateShift(speech, cue, cueStartInSpeech = 100)!!
        assertEquals(-4_100.0, estimate.shiftMs.toDouble(), 100.0)
    }

    @Test
    fun `unrelated tracks are rarely confident`() {
        val falsePositives = (0 until 200).count { seed ->
            estimateShift(blocks(1_000, seed), blocks(600, 1_000 + seed), cueStartInSpeech = 100)?.confident == true
        }
        assertTrue("ложных уверенных окон: $falsePositives из 200", falsePositives <= 6)
    }

    @Test
    fun `flat tracks give nothing to compare`() {
        assertNull(estimateShift(FloatArray(1_000), blocks(600, 1), 100))
        assertNull(estimateShift(blocks(1_000, 1), FloatArray(600) { 1f }, 100))
    }

    // --- решение по окнам ---

    private fun window(minute: Int, shiftMs: Long, confident: Boolean = true) =
        WindowShift(minute * 60_000L, shiftMs, confident)

    @Test
    fun `windows agreeing on one number give a constant shift`() {
        val verdict = decideSync(listOf(window(5, 2_300), window(25, 2_250), window(45, 2_400), window(65, 2_320), window(85, 2_280)))
        verdict as SyncVerdict.NeedsFix
        assertFalse(verdict.drift)
        assertEquals(2_300.0, verdict.correction.offsetMs.toDouble(), 100.0)
        assertEquals(1.0, verdict.correction.scale, 0.0)
    }

    @Test
    fun `small spread around zero is in sync`() {
        assertEquals(SyncVerdict.InSync, decideSync(listOf(window(5, 120), window(25, -80), window(45, 200), window(65, 40))))
    }

    @Test
    fun `shift growing with time is a drift with a scale`() {
        // 23,976 против 25 к/с: расхождение растёт на 4,27% от времени.
        val windows = listOf(10, 30, 50, 70, 90).map { window(it, (it * 60_000L * 0.0427).toLong()) }
        val verdict = decideSync(windows) as SyncVerdict.NeedsFix
        assertTrue(verdict.drift)
        assertEquals(1.0427, verdict.correction.scale, 0.002)
        assertEquals(0.0, verdict.correction.offsetMs.toDouble(), 400.0)
    }

    @Test
    fun `one outlier does not break a constant shift`() {
        val verdict = decideSync(listOf(window(5, 3_000), window(25, 3_050), window(45, 40_000), window(65, 2_950), window(85, 3_020)))
        verdict as SyncVerdict.NeedsFix
        assertFalse(verdict.drift)
        assertEquals(3_000.0, verdict.correction.offsetMs.toDouble(), 100.0)
    }

    @Test
    fun `too few confident windows or chaos means unknown`() {
        assertEquals(SyncVerdict.Unknown, decideSync(listOf(window(5, 2_000), window(25, 2_000))))
        assertEquals(SyncVerdict.Unknown, decideSync(listOf(window(5, 2_000), window(25, 2_000), window(45, 2_000, confident = false))))
        assertEquals(SyncVerdict.Unknown, decideSync(listOf(window(5, -9_000), window(25, 14_000), window(45, 2_000), window(65, -30_000), window(85, 22_000))))
    }

    // --- SRT ---

    @Test
    fun `srt with BOM, CRLF, multiline and dots in time parses`() {
        val text = "﻿1\r\n00:00:01,500 --> 00:00:03,000\r\nпервая\r\nвторая строка\r\n\r\n2\r\n01:02:03.4 --> 01:02:05.25\r\nтретья\r\n"
        val cues = parseSubtitleCues(text)
        assertEquals(2, cues.size)
        assertEquals(SubtitleCue(1_500, 3_000, "первая\nвторая строка"), cues[0])
        assertEquals(3_723_400L, cues[1].startMs)
        assertEquals(3_725_250L, cues[1].endMs)
    }

    @Test
    fun `correction writes shifted srt and drops cues pushed before zero`() {
        val cues = listOf(SubtitleCue(500, 1_500, "уйдёт"), SubtitleCue(10_000, 12_000, "останется"))
        val srt = SyncCorrection(offsetMs = -2_000).applyTo(cues)
        val back = parseSubtitleCues(srt)
        assertEquals(listOf(SubtitleCue(8_000, 10_000, "останется")), back)
    }

    @Test
    fun `scale correction stretches both ends of a cue`() {
        val srt = SyncCorrection(offsetMs = 0, scale = 1.0427).applyTo(listOf(SubtitleCue(60_000, 62_000, "x")))
        val cue = parseSubtitleCues(srt).single()
        assertEquals(62_562L, cue.startMs)
        assertEquals(64_647L, cue.endMs)
    }

    // --- вся цепочка на синтетическом звуке ---

    @Test
    fun `plan picks ascending windows inside the film`() {
        val starts = planSyncWindows(phrases(2_400_000, 5), 2_400_000)
        assertTrue(starts.size >= 4)
        assertEquals(starts.sorted(), starts)
        assertTrue(starts.all { it >= 0 && it + CUE_WINDOW_MS <= 2_400_000 })
        assertTrue(planSyncWindows(emptyList(), 2_400_000).isEmpty())
        assertTrue(planSyncWindows(phrases(60_000, 5), 60_000).isEmpty())
    }

    @Test
    fun `subtitles that are early by 2,3 s are found and fixed`() {
        val truth = phrases(2_400_000, 21)
        val report = analyze(shifted(truth, -2_300), truth, 2_400_000)
        val verdict = report.verdict as SyncVerdict.NeedsFix
        assertFalse(verdict.drift)
        assertEquals(2_300.0, verdict.correction.offsetMs.toDouble(), 250.0)
    }

    @Test
    fun `subtitles that are late by 6 s give a negative offset`() {
        val truth = phrases(2_400_000, 22)
        val verdict = analyze(shifted(truth, 6_000), truth, 2_400_000).verdict as SyncVerdict.NeedsFix
        assertEquals(-6_000.0, verdict.correction.offsetMs.toDouble(), 250.0)
    }

    @Test
    fun `matching subtitles are reported in sync`() {
        val truth = phrases(2_400_000, 23)
        assertEquals(SyncVerdict.InSync, analyze(truth, truth, 2_400_000).verdict)
    }

    @Test
    fun `fps mismatch over a long film is a drift that the correction undoes`() {
        val duration = 6_000_000L
        val truth = phrases(duration, 24)
        // Субтитры под 25 к/с на видео 23,976: время реплик короче в 0,959 раза.
        val subtitles = truth.map { it.copy(startMs = Math.round(it.startMs * 0.959), endMs = Math.round(it.endMs * 0.959)) }
        val report = analyze(subtitles, truth, duration)
        val verdict = report.verdict as? SyncVerdict.NeedsFix ?: throw AssertionError("вердикт: $report")
        assertTrue(verdict.drift)
        for (i in listOf(3, 40, 120, truth.lastIndex)) {
            assertTrue(abs(verdict.correction.map(subtitles[i].startMs) - truth[i].startMs) < 600)
        }
    }

    @Test
    fun `silence is unknown, not a wrong verdict`() {
        val truth = phrases(2_400_000, 25)
        val report = runBlocking {
            SubtitleSyncAnalyzer().analyze(truth, 2_400_000, { from, to -> FloatArray(((to - from) * 16).toInt()) })
        }
        assertEquals(SyncVerdict.Unknown, report.verdict)
    }

    @Test
    fun `audio read failures in some windows do not break the check`() {
        val truth = phrases(2_400_000, 26)
        var calls = 0
        val report = runBlocking {
            SubtitleSyncAnalyzer().analyze(shifted(truth, -1_800), 2_400_000, { from, to ->
                if (calls++ == 1) error("диск") else pcmOf(truth, from, to)
            })
        }
        assertTrue(report.verdict is SyncVerdict.NeedsFix)
    }
}
