package com.example.myapplication.media

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StorageCleanupTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun File.withData(): File = apply {
        parentFile?.mkdirs()
        writeText("data")
    }

    @Test
    fun `old streamed torrents are removed while sources stay`() {
        val files = temp.newFolder("files")
        val cache = temp.newFolder("cache")
        val legacy = File(files, "video/torrents/abc/episode.mkv").withData()
        val source = File(files, "video/torrents/.meta/abc.src").withData()
        val streamed = File(StorageCleanup.streamCacheDir(cache), "def/movie.mkv").withData()

        StorageCleanup.retireStreams(files, cache)

        assertFalse(legacy.exists())
        assertFalse(streamed.exists())
        assertTrue(source.exists())

        StorageCleanup.emptyTrash(cache)
        assertTrue(cache.walkTopDown().none { it.isFile })
    }

    @Test
    fun `leftovers without a download are removed and episodes stay`() {
        val movies = temp.newFolder("movies")
        val orphan = File(movies, "Vetro/Show/Season_1")
        val live = File(movies, "Vetro/Show/Season_2")
        val episode = File(orphan, "E001.mp4").withData()
        val torrent = File(orphan, ".torrent_1234abcd/pack/E002.mkv").withData()
        val part = File(orphan, "E002.candidate.part.mp4").withData()
        val oldTorrent = File(live, ".torrent_1234abcd/pack/E001.mkv").withData()
        val paused = File(live, "E003.candidate.part.mp4").withData()

        StorageCleanup.removeStaleDownloads(movies, setOf(live.absolutePath), Long.MAX_VALUE)

        assertTrue(episode.exists())
        assertFalse(torrent.exists())
        assertFalse(part.exists())
        assertFalse(oldTorrent.exists())
        assertTrue(paused.exists())
    }

    @Test
    fun `internal torrent data is kept only while its download exists`() {
        val noBackup = temp.newFolder("no_backup")
        val movies = temp.newFolder("movies")
        val live = File(movies, "Vetro/Show/Season_2")
        val gone = File(movies, "Vetro/Show/Season_1")
        val kept = File(StorageCleanup.torrentDownloadDir(noBackup, live), ".torrent_1/E001.mkv").withData()
        val orphan = File(StorageCleanup.torrentDownloadDir(noBackup, gone), ".torrent_2/E001.mkv").withData()

        StorageCleanup.removeOrphanedTorrentDownloads(noBackup, setOf(live.absolutePath), Long.MAX_VALUE)

        assertTrue(kept.exists())
        assertFalse(orphan.exists())
    }

    @Test
    fun `files created after the launch are left alone`() {
        val movies = temp.newFolder("movies")
        val fresh = File(movies, "Vetro/Show/Season_1/E003.candidate.mp4").withData()

        StorageCleanup.removeStaleDownloads(movies, emptySet(), fresh.lastModified() - 1)

        assertTrue(fresh.exists())
    }
}
