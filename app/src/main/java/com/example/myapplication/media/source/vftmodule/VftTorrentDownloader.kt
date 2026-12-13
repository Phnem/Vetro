package com.example.myapplication.media.source.vftmodule

import android.util.Log
import kotlinx.coroutines.delay
import org.libtorrent4j.Sha1Hash
import org.libtorrent4j.TorrentHandle
import java.io.File
import java.io.IOException

/**
 * Скачивание видео из торрента как в обычном клиенте (qBittorrent и т. п.): раздача уходит в
 * библиотечный движок, нужный файл качается целиком, а по готовности ложится туда, где приложение
 * ищет скачанные серии. Локальный HTTP-стример для этого не нужен: он отдаёт байты плееру по
 * порядку и для загрузки на диск не годится (первый кусок мог не приходить, пока остальное качалось).
 *
 * Один торрент-пак может качаться сразу под несколько серий: раздача снимается из сессии, только
 * когда не осталось ни одной активной серии из неё.
 */
class VftTorrentDownloader(private val engine: VftTorrentEngine) {

    /** hash → индексы файлов, которые сейчас кто-то качает. */
    private val active = HashMap<String, MutableSet<Int>>()

    /**
     * Качает серию/фильм [ref] и кладёт файл в [destination]. [checkCancelled] бросает исключение
     * отмены, [onProgress] получает проценты 0..99. [keepPartial] — оставить скачанное на диске
     * при остановке (пауза), чтобы продолжить с того же места.
     */
    suspend fun download(
        ref: VftLocalStreamServer.StreamRef,
        destination: File,
        checkCancelled: () -> Unit,
        onProgress: (Int) -> Unit,
        keepPartial: () -> Boolean = { false },
    ) {
        val info = engine.fetchMetadataByHash(ref.infoHash)
        val files = engine.listFiles(info)
        val videos = files.filter { it.isVideo }
        val target = ref.fileIndex?.let { index -> files.firstOrNull { it.index == index } }
            ?: engine.findTargetFile(files, ref.season, ref.episode)
            ?: throw IOException("В раздаче нет видеофайла")
        // В паке из многих серий «самый большой файл» — это не та серия: лучше честная ошибка.
        if (ref.episode != null && videos.size > 1 && target.episode != ref.episode) {
            throw IOException("В раздаче не нашлась серия ${ref.episode}")
        }

        val hashKey = ref.infoHash.lowercase()
        val hash = info.infoHash()
        val workDir = destination.parentFile?.let { File(it, ".torrent_${hashKey.take(8)}") }
        val handle = synchronized(active) {
            active.getOrPut(hashKey) { mutableSetOf() }.add(target.index)
            engine.startDownload(info, target.index, workDir)
        }
        Log.i(
            TAG,
            "Torrent download started: ${target.name} (${target.sizeBytes} bytes) hash=${hashKey.take(8)}",
        )

        var finished = false
        try {
            val total = target.sizeBytes.coerceAtLeast(1L)
            var lastDone = -1L
            var lastMovedAt = System.currentTimeMillis()
            var lastPercent = -1
            while (true) {
                checkCancelled()
                // Снятую раздачу трогать нельзя: обращение к мёртвому handle роняет процесс.
                if (!handle.isValid) throw IOException("Раздача остановлена")
                val done = engine.fileBytesDone(handle, target.index)
                if (done >= target.sizeBytes) break
                val percent = ((done * 100L) / total).toInt().coerceIn(0, 99)
                if (percent != lastPercent) {
                    lastPercent = percent
                    onProgress(percent)
                }
                val now = System.currentTimeMillis()
                if (done > lastDone) {
                    lastDone = done
                    lastMovedAt = now
                } else if (now - lastMovedAt > STALL_MS) {
                    throw IOException(
                        "Раздача не качается: нет раздающих (${engine.peerCount(handle)} пиров)"
                    )
                }
                delay(POLL_MS)
            }
            engine.flush(handle)
            val source = engine.fileOnDisk(handle, target.index)
            val saveDir = File(handle.savePath())
            val last = releaseSlot(hashKey, target.index)
            finished = true
            if (last) {
                // Никто больше не качает из этой раздачи: снимаем её и забираем файл переименованием.
                engine.release(hash, deleteFiles = false)
                engine.awaitReleased(hash)
                moveInto(source, destination, target.sizeBytes)
                saveDir.deleteRecursively()
            } else {
                // Раздачу ещё качают под другие серии: файл из неё не вынимаем, берём копию.
                source.copyTo(destination, overwrite = true)
                if (destination.length() != target.sizeBytes) {
                    throw IOException("Файл скопирован не полностью")
                }
            }
        } catch (error: Throwable) {
            if (!finished) abandon(hashKey, hash, handle, target.index, keepPartial())
            throw error
        }
    }

    /** Убирает файл из списка активных; true, если из этой раздачи больше ничего не качается. */
    private fun releaseSlot(hashKey: String, fileIndex: Int): Boolean = synchronized(active) {
        active[hashKey]?.remove(fileIndex)
        val empty = active[hashKey]?.isEmpty() ?: true
        if (empty) active.remove(hashKey)
        empty
    }

    /** Серия не докачана: её файл больше не нужен, а раздача — только если её никто не качает. */
    private fun abandon(
        hashKey: String,
        hash: Sha1Hash,
        handle: TorrentHandle,
        fileIndex: Int,
        keep: Boolean,
    ): Unit = synchronized(active) {
        // Под тем же замком, что и запуск: иначе раздачу сняли бы из-под только что начатой серии.
        val saveDir = runCatching { File(handle.savePath()) }.getOrNull()
        if (releaseSlot(hashKey, fileIndex)) {
            engine.release(hash, deleteFiles = !keep)
            runCatching {
                engine.awaitReleased(hash)
                if (!keep) saveDir?.deleteRecursively()
            }
        } else {
            engine.stopFile(handle, fileIndex)
        }
    }

    private fun moveInto(source: File, destination: File, expectedSize: Long) {
        if (!source.isFile || source.length() != expectedSize) {
            throw IOException("Файл раздачи не найден на диске")
        }
        destination.parentFile?.mkdirs()
        if (destination.exists()) destination.delete()
        if (!source.renameTo(destination)) {
            source.copyTo(destination, overwrite = true)
            source.delete()
        }
        if (destination.length() != expectedSize) {
            throw IOException("Файл перенесён не полностью")
        }
    }

    private companion object {
        const val TAG = "VftTorrentDownloader"
        const val POLL_MS = 1_000L

        /** Сколько раздача может не прибавлять ни байта, прежде чем это ошибка, а не ожидание пиров. */
        const val STALL_MS = 3 * 60_000L
    }
}
