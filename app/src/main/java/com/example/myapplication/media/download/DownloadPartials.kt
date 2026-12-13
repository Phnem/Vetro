package com.example.myapplication.media.download

import java.io.File
import java.security.MessageDigest

/** Недокачанные файлы серии: пауза их бережёт, отмена и ошибка стирают. */
object DownloadPartials {

    fun episodeFile(outDir: File, episode: Int) = File(outDir, "E${episode.toString().padStart(3, '0')}.mp4")

    fun candidate(outFile: File) = sibling(outFile, ".candidate.mp4")

    /**
     * Отдаёт недокачанное источнику [url]. Куски от другого источника склеивать нельзя, поэтому
     * они выбрасываются.
     */
    fun claim(outFile: File, url: String) {
        val marker = sibling(outFile, MARKER)
        val identity = identityOf(url)
        if (runCatching { marker.readText() }.getOrNull() == identity) return
        delete(outFile)
        outFile.parentFile?.mkdirs()
        marker.writeText(identity)
    }

    /** Источник, чьи куски лежат на диске, — его пробуют первым. */
    fun <T> resumedFirst(outFile: File, candidates: List<T>, url: (T) -> String): List<T> {
        val owner = runCatching { sibling(outFile, MARKER).readText() }.getOrNull() ?: return candidates
        return candidates.sortedByDescending { identityOf(url(it)) == owner }
    }

    fun delete(outFile: File) {
        SUFFIXES.forEach { suffix -> runCatching { sibling(outFile, suffix).delete() } }
    }

    private fun sibling(outFile: File, suffix: String) =
        File(outFile.parentFile, outFile.nameWithoutExtension + suffix)

    private fun identityOf(url: String): String =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            .joinToString("") { "%02x".format(it) }

    private const val MARKER = ".candidate.source"

    private val SUFFIXES = listOf(
        ".candidate.mp4",
        ".candidate.part.mp4",
        ".candidate.transport.ts",
        ".candidate.transport.part.mp4",
        ".candidate.transport.part.idx",
        MARKER,
    )
}
