package com.example.myapplication.media.subtitles

import com.example.myapplication.media.subtitles.sync.SyncCorrection
import com.example.myapplication.media.subtitles.sync.SyncState
import com.example.myapplication.media.subtitles.sync.SyncVerdict
import com.example.myapplication.media.subtitles.sync.syncKeyOf
import com.example.myapplication.media.subtitles.whisper.ModelState
import com.example.myapplication.media.subtitles.whisper.WhisperLanguage
import com.example.myapplication.media.subtitles.whisper.WhisperModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleSyncMenuTest {
    private val base = OpenSubtitlesUi(configured = true, offers = emptyList(), searching = false)
    private val whisper = WhisperUi(
        true, WhisperModel.SMALL, ModelState.Absent, WhisperModel.SMALL, WhisperLanguage.AUTO, null,
        showing = false, durationKnown = true,
    )

    private fun sync(state: SyncState?) = subtitleMenu(SubtitlePage.SYNC, emptyList(), base.copy(sync = state), whisper, ru = true)
    private fun fix(offsetMs: Long, scale: Double = 1.0, drift: Boolean = false) =
        SyncState.Done(setOf(1), SyncVerdict.NeedsFix(SyncCorrection(offsetMs, scale), drift))

    @Test
    fun `the root shows synchronization only when a state is passed`() {
        val hidden = subtitleMenu(SubtitlePage.ROOT, emptyList(), base, whisper, ru = true).map { it.label }
        assertTrue("Синхронизация" !in hidden)
        val shown = subtitleMenu(SubtitlePage.ROOT, emptyList(), base.copy(sync = SyncState.Idle), whisper, ru = true)
        val row = shown.single { it.label == "Синхронизация" }
        assertEquals("page:SYNC", row.action)
        assertTrue(row.keepsMenuOpen)
    }

    @Test
    fun `the open page rides up as a parent with the id of its root row`() {
        val parent = subtitleParents(SubtitlePage.SYNC, 0, ru = true).single()
        val root = subtitleMenu(SubtitlePage.ROOT, emptyList(), base.copy(sync = SyncState.Idle), whisper, ru = true)
        assertEquals(root.single { it.label == "Синхронизация" }.id, parent.id)
        assertEquals("page:ROOT", parent.action)
    }

    @Test
    fun `idle offers a check, a running check offers cancel`() {
        assertEquals(listOf("sync:check"), sync(SyncState.Idle).mapNotNull { it.action }.filter { it.startsWith("sync:") })
        val running = sync(SyncState.Checking(setOf(1), 40))
        assertTrue(running.any { it.label == "Проверяем… 40%" })
        assertEquals(listOf("sync:cancel"), running.mapNotNull { it.action }.filter { it.startsWith("sync:") })
    }

    @Test
    fun `a constant shift says early or late and offers a fix that closes the menu`() {
        val early = sync(fix(2_300))
        assertTrue(early.any { it.label == "Субтитры спешат на 2,3 с" })
        val apply = early.single { it.action == "sync:apply" }
        assertTrue(!apply.keepsMenuOpen)
        assertTrue(sync(fix(-6_000)).any { it.label == "Субтитры отстают на 6,0 с" })
    }

    @Test
    fun `a drift names the frame rate mismatch`() {
        val text = syncVerdictText(SyncVerdict.NeedsFix(SyncCorrection(0, 1.0427), drift = true), ru = true)
        assertTrue(text, "4,3%" in text)
        assertEquals(
            "The subtitles are 2.3 s early",
            syncVerdictText(SyncVerdict.NeedsFix(SyncCorrection(2_300), drift = false), ru = false),
        )
    }

    @Test
    fun `in sync, unknown and failed all allow checking again, applied allows a revert`() {
        for (state in listOf(SyncState.Done(setOf(1), SyncVerdict.InSync), SyncState.Done(setOf(1), SyncVerdict.Unknown), SyncState.Failed(setOf(1)))) {
            assertTrue(state.toString(), sync(state).any { it.action == "sync:check" })
            assertTrue(state.toString(), sync(state).none { it.action == "sync:apply" })
        }
        val applied = sync(SyncState.Applied(setOf(1, 2), "opensubtitles:1"))
        assertTrue(!applied.single { it.action == "sync:revert" }.keepsMenuOpen)
    }

    @Test
    fun `actions decode`() {
        assertEquals(SubtitleMenuAction.SyncCheck, SubtitleMenuAction.decode("sync:check"))
        assertEquals(SubtitleMenuAction.SyncCancel, SubtitleMenuAction.decode("sync:cancel"))
        assertEquals(SubtitleMenuAction.SyncApply, SubtitleMenuAction.decode("sync:apply"))
        assertEquals(SubtitleMenuAction.SyncRevert, SubtitleMenuAction.decode("sync:revert"))
        assertEquals(SubtitleMenuAction.Open(SubtitlePage.SYNC), SubtitleMenuAction.decode("page:SYNC"))
    }

    @Test
    fun `track keys come from the digits after the prefix`() {
        assertEquals(12345L, syncKeyOf("opensubtitles:12345"))
        assertEquals(50_000_012_345L, syncKeyOf("opensubtitles:50000012345"))
        assertNull(syncKeyOf("embedded:3"))
        assertNull(syncKeyOf(null))
    }
}
