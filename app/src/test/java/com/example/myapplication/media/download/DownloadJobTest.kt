package com.example.myapplication.media.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DownloadJobTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun record(id: String = "a1") = DownloadJobRecord(
        jobId = id, animeId = "t1", outDir = "/x/S1", episode = 2,
        url = "https://example.test/v.m3u8", label = "720p", quality = "720p",
    )

    @Test
    fun `download that died with the process stays paused`() {
        assertEquals(DownloadStart.PAUSE_AFTER_CRASH, decideDownloadStart(DownloadJobState.RUNNING, 1))
        // Начатая старой версией, записи нет.
        assertEquals(DownloadStart.PAUSE_AFTER_CRASH, decideDownloadStart(null, 1))
        assertEquals(DownloadStart.RUN, decideDownloadStart(null, 0))
        assertEquals(DownloadStart.STAY_PAUSED, decideDownloadStart(DownloadJobState.PAUSED, 0))
        // Остановленная системой штатно продолжается сама.
        assertEquals(DownloadStart.RUN, decideDownloadStart(DownloadJobState.QUEUED, 3))
    }

    @Test
    fun `download stopped by the daily limit waits for the app to be opened`() {
        val store = DownloadJobStore(folder.newFolder())
        store.save(record().copy(state = DownloadJobState.RUNNING, percent = 40))
        assertFalse(store.waitsForForeground("a1"))

        store.save(store.read("a1")!!.pausedByDailyLimit())

        assertTrue(store.waitsForForeground("a1"))
        assertEquals(DownloadJobState.PAUSED, store.read("a1")?.state)
        assertEquals(40, store.read("a1")?.percent)
        // Фоновый перезапуск от WorkManager такую загрузку не поднимает.
        assertEquals(DownloadStart.STAY_PAUSED, decideDownloadStart(store.read("a1")?.state, 1))
    }

    @Test
    fun `update does not bring back a cancelled download`() {
        val store = DownloadJobStore(folder.newFolder())
        store.save(record())
        store.update("a1") { it.copy(percent = 40) }
        assertEquals(40, store.read("a1")?.percent)

        store.remove("a1")
        assertNull(store.update("a1") { it.copy(percent = 50) })
        assertTrue(store.all().isEmpty())
    }

    @Test
    fun `partial data survives for the same source only`() {
        val out = DownloadPartials.episodeFile(folder.newFolder(), 2)
        DownloadPartials.claim(out, "https://a.test/1")
        val partial = File(out.parentFile, "E002.candidate.part.mp4").apply { writeText("data") }

        DownloadPartials.claim(out, "https://a.test/1")
        assertTrue(partial.exists())
        assertEquals(
            listOf("https://a.test/1", "https://b.test/2"),
            DownloadPartials.resumedFirst(out, listOf("https://b.test/2", "https://a.test/1")) { it },
        )

        DownloadPartials.claim(out, "https://b.test/2")
        assertFalse(partial.exists())
    }
}
