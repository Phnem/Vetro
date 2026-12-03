package com.example.myapplication.media.subtitles.whisper

import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** «Один раз скачал и забыл»: готовая модель переживает перезапуск, смену версии и не удаляется сама. */
class WhisperModelStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var scope: CoroutineScope

    @Before fun setUp() { scope = CoroutineScope(SupervisorJob() + Dispatchers.IO) }

    @After fun tearDown() { scope.cancel() }

    private fun store(dir: File) = WhisperModelStore(dir, OkHttpClient(), scope, freeBytes = { Long.MAX_VALUE })

    /** Файл нужного размера без записи сотен мегабайт (разреженный). */
    private fun file(dir: File, name: String, size: Long): File =
        File(dir, name).also { RandomAccessFile(it, "rw").use { f -> f.setLength(size) } }

    @Test fun `a downloaded model is ready after the app restarts`() {
        val dir = tmp.newFolder()
        file(dir, WhisperModel.TINY.fileName, WhisperModel.TINY.sizeBytes)
        val again = store(dir)
        assertTrue(again.states.value[WhisperModel.TINY] is ModelState.Ready)
        assertEquals(File(dir, WhisperModel.TINY.fileName), again.readyFile(WhisperModel.TINY))
        assertTrue(File(dir, WhisperModel.TINY.fileName).exists())
    }

    @Test fun `an older Q5_1 file stays and counts as the downloaded model`() {
        val dir = tmp.newFolder()
        val old = file(dir, WhisperModel.BASE.legacyFileName, 60_000_000)
        val store = store(dir)
        assertEquals(old, store.readyFile(WhisperModel.BASE))
        assertTrue("scan must not delete a working model", old.exists())
        assertEquals(WhisperModel.BASE, store.anyReady(WhisperModel.SMALL)?.first)
    }

    @Test fun `a model of the wrong size is absent but is not deleted`() {
        val dir = tmp.newFolder()
        val odd = file(dir, WhisperModel.TINY.fileName, WhisperModel.TINY.sizeBytes - 1)
        val store = store(dir)
        assertEquals(ModelState.Absent, store.states.value[WhisperModel.TINY])
        assertTrue(odd.exists())
    }

    @Test fun `only the unfinished tails of the old version are cleaned`() {
        val dir = tmp.newFolder()
        val tail = file(dir, WhisperModel.SMALL.legacyFileName + ".part", 1_000)
        store(dir)
        assertFalse(tail.exists())
    }

    @Test fun `deleting a model removes the old file too`() {
        val dir = tmp.newFolder()
        file(dir, WhisperModel.TINY.fileName, WhisperModel.TINY.sizeBytes)
        val old = file(dir, WhisperModel.TINY.legacyFileName, 10_000_000)
        val store = store(dir)
        store.delete(WhisperModel.TINY)
        assertFalse(old.exists())
        assertFalse(File(dir, WhisperModel.TINY.fileName).exists())
        assertEquals(ModelState.Absent, store.states.value[WhisperModel.TINY])
    }
}
