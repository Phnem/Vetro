package com.example.myapplication.audiobooks.narration

import android.media.MediaMetadataRetriever
import android.net.Uri
import com.example.myapplication.audiobooks.domain.model.AudioTrack
import com.example.myapplication.audiobooks.domain.model.Chapter
import com.example.myapplication.audiobooks.domain.model.MediaManifest
import com.example.myapplication.audiobooks.domain.model.VariantId
import com.example.myapplication.audiobooks.domain.source.ManifestSource
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Манифест сгенерированной озвучки: файлы глав из папки задания. Отдельный источник, а не «своя папка»:
 * сканер пользовательских папок завёл бы из них вторую книгу.
 */
class NarrationFilesSource(private val store: NarrationStore) : ManifestSource {

    override fun supports(variant: VariantId): Boolean = variant.value.startsWith(PREFIX)

    override suspend fun refresh(variant: VariantId): MediaManifest = withContext(Dispatchers.IO) {
        val workId = variant.value.removePrefix(PREFIX)
        val files = chapterFiles(workId)
        if (files.isEmpty()) throw FileNotFoundException("Narration was removed")
        val titles = store.plan(workId).orEmpty().map { it.title }
        val tracks = ArrayList<AudioTrack>(files.size)
        val chapters = ArrayList<Chapter>(files.size)
        var start: Long? = 0L
        files.forEachIndexed { index, file ->
            val duration = durationMs(file)
            tracks += AudioTrack(
                index = index,
                url = Uri.fromFile(file).toString(),
                mimeType = if (file.extension == "opus") "audio/ogg" else "audio/mp4",
                durationMs = duration,
                sizeBytes = file.length(),
            )
            val from = start
            if (from != null) {
                chapters += Chapter(index, titles.getOrNull(index) ?: file.nameWithoutExtension, from, duration)
            }
            start = if (from != null && duration != null) from + duration else null
        }
        MediaManifest(variant, tracks, chapters, System.currentTimeMillis(), null)
    }

    fun folder(workId: String): File = NarrationGenerator.bookDirectory(store.directory(workId))

    private fun chapterFiles(workId: String): List<File> =
        folder(workId).listFiles { file -> file.isFile && file.name.endsWith(".m4a") }.orEmpty().sortedBy { it.name }

    private fun durationMs(file: File): Long? = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it > 0 }
        } finally {
            retriever.release()
        }
    }.getOrNull()

    companion object {
        const val PREFIX = "tts:"
        fun variantOf(workId: String): VariantId = VariantId(PREFIX + workId)
    }
}
