package com.example.myapplication.media

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplication.audiobooks.torrent.TorrentEngine
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import org.libtorrent4j.TorrentStatus

/**
 * Состояние раздачи переживает её снятие: после повторного запуска скачанное не перепроверяется.
 * Видно это по испорченному файлу того же размера — перепроверка заметила бы подмену, а с
 * записанным состоянием движок верит тому, что уже проверил.
 *
 * На телефоне с выключенным экраном прошивка может заморозить тестовый процесс на минуты (MIUI
 * Greeze делает это периодически) — прогон стоит, пока экран не разбудят и приложение не выведут
 * вперёд. Поэтому ожидания считаются попытками, а не по часам: после разморозки они продолжаются.
 */
@RunWith(AndroidJUnit4::class)
class TorrentResumeDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(context.cacheDir, "torrent-resume-test")

    @After
    fun cleanUp() {
        root.deleteRecursively()
    }

    @Test
    fun resumeDataSparesTheRecheck() {
        assumeTrue(TorrentEngine.isSupported)
        root.deleteRecursively()
        val source = File(root, "source/episode.bin").apply { parentFile!!.mkdirs() }
        source.writeBytes(Random(1).nextBytes(SIZE))
        val info = TorrentInfo(torrentFor(source))
        val hash = info.infoHash().toHex()
        val dir = File(root, "download").apply { mkdirs() }
        val file = source.copyTo(File(dir, "episode.bin"))
        val engine = TorrentEngine(File(root, "engine"))

        fun stop(handle: TorrentHandle) {
            engine.release(handle.infoHash(), deleteFiles = false)
            engine.awaitReleased(info.infoHash())
        }

        val first = engine.ensureDownload(info, 0, dir)
        assertEquals(SIZE.toLong(), waitForBytes(engine, first))
        engine.saveResumeData(first, waitMs = 5_000)
        val resume = File(dir, "$hash.resume")
        assertTrue("состояние не записано", resume.length() > 0)
        stop(first)

        val written = file.lastModified()
        file.writeBytes(ByteArray(SIZE))
        file.setLastModified(written)

        val second = engine.ensureDownload(info, 0, dir)
        assertEquals("состояние не подхвачено", SIZE.toLong(), waitForBytes(engine, second))
        stop(second)

        // Контроль: без записанного состояния тот же испорченный файл перепроверяется и не засчитан.
        assertTrue(resume.delete())
        val third = engine.ensureDownload(info, 0, dir)
        waitForCheck(third)
        assertEquals("подмена не замечена", 0L, engine.fileBytesDone(third, 0))
        stop(third)
    }

    /**
     * Файл `.torrent` одним файлом, собранный вручную: сборщик libtorrent4j (TorrentBuilder) на
     * устройстве роняет процесс в своих потоках, а приложение торренты не создаёт.
     */
    private fun torrentFor(file: File): ByteArray {
        val content = file.readBytes()
        val sha1 = MessageDigest.getInstance("SHA-1")
        val pieces = ByteArrayOutputStream()
        for (start in content.indices step PIECE) {
            sha1.update(content, start, minOf(PIECE, content.size - start))
            pieces.write(sha1.digest())
        }
        val hashes = pieces.toByteArray()
        return ByteArrayOutputStream().apply {
            write("d4:infod6:lengthi${content.size}e4:name${file.name.length}:${file.name}".toByteArray())
            write("12:piece lengthi${PIECE}e6:pieces${hashes.size}:".toByteArray())
            write(hashes)
            write("ee".toByteArray())
        }.toByteArray()
    }

    private fun waitForBytes(engine: TorrentEngine, handle: TorrentHandle): Long {
        var done = 0L
        repeat(ATTEMPTS) {
            done = engine.fileBytesDone(handle, 0)
            if (done >= SIZE) return done
            Thread.sleep(STEP_MS)
        }
        return done
    }

    private fun waitForCheck(handle: TorrentHandle) {
        repeat(ATTEMPTS) {
            if (handle.status().state() == TorrentStatus.State.DOWNLOADING) return
            Thread.sleep(STEP_MS)
        }
        fail("проверка файла не закончилась")
    }

    private companion object {
        const val SIZE = 4 * 1024 * 1024
        const val PIECE = 64 * 1024
        const val ATTEMPTS = 40
        const val STEP_MS = 200L
    }
}
