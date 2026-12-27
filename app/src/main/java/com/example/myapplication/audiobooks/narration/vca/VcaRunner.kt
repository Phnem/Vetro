package com.example.myapplication.audiobooks.narration.vca

import com.example.myapplication.audiobooks.narration.NarrationChapter
import com.example.myapplication.audiobooks.narration.NarrationJob
import com.example.myapplication.audiobooks.narration.NarrationStore
import com.example.myapplication.utils.runSuspendCatching
import java.io.File
import java.util.Locale
import kotlinx.coroutines.delay

/**
 * Озвучка на ПК: отдаёт книгу, следит за ходом и забирает главы по мере готовности. Всё повторяемо:
 * после обрыва продолжает с того задания и с тех глав, на которых остановились.
 */
class VcaRunner(
    private val client: VcaClient,
    private val store: NarrationStore,
    private val pollMillis: Long = 5_000,
) {
    suspend fun run(
        host: VcaHost,
        job: NarrationJob,
        plan: List<NarrationChapter>,
        bookDirectory: File,
        onProgress: (NarrationJob) -> Unit,
    ) {
        val known = job.remoteId?.let { id ->
            try {
                client.job(host, id)
            } catch (e: VcaException) {
                if (e.kind != VcaException.Kind.GONE) throw e
                null
            }
        }
        // Неудавшееся задание отправляется заново — это и есть «Продолжить».
        var remote = known?.takeUnless { it.stage == STAGE_FAILED }
            // Названия обрезаются: ПК не принимает длиннее 1000 байт.
            ?: client.create(
                host,
                VcaBook(
                    job.workId,
                    job.title.take(MAX_TITLE),
                    job.language.name.lowercase(Locale.ROOT),
                    plan.map { it.copy(title = it.title.take(MAX_TITLE)) },
                ),
            )
        val id = remote.id
        store.update(job.workId) { it.copy(remoteId = id) } ?: return
        check(bookDirectory.isDirectory || bookDirectory.mkdirs()) { "Cannot create the book directory" }

        while (true) {
            if (remote.chapters.size != plan.size) throw VcaException(VcaException.Kind.REJECTED, "chapter count differs")
            remote.chapters.forEachIndexed { index, chapter ->
                val file = File(bookDirectory, String.format(Locale.US, "%03d.opus", index + 1))
                if (chapter.bytes > 0 && !file.isFile) client.download(host, id, index, file, chapter.sha256)
            }
            val current = remote
            val updated = store.update(job.workId) {
                it.copy(
                    doneChars = current.doneChars.toInt().coerceIn(0, it.totalChars),
                    etaSeconds = current.etaSeconds,
                    stage = current.stage,
                    downloadPercent = current.downloadTotal.takeIf { total -> total > 0 }
                        ?.let { total -> (current.downloadDone * 100 / total).toInt() },
                )
            } ?: return
            onProgress(updated)
            if (current.stage == STAGE_FAILED) throw VcaException(VcaException.Kind.FAILED, current.error)
            if (current.stage == STAGE_DONE && current.chapters.all { it.bytes > 0 }) return
            delay(pollMillis)
            remote = client.job(host, id)
        }
    }

    /** Убрать книгу с ПК. Не достучались — останется там, пока не уберут из окна Vetro Mind. */
    suspend fun discard(host: VcaHost, remoteId: String) {
        runSuspendCatching { client.delete(host, remoteId) }
    }

    private companion object {
        const val MAX_TITLE = 300
        const val STAGE_DONE = "done"
        const val STAGE_FAILED = "failed"
    }
}
