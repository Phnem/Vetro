package com.example.myapplication.media.subtitles.whisper

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Скачивание большого файла с докачкой: пишем в [part], при обрыве продолжаем с места (`Range`).
 * Общее для моделей Whisper и языковых пакетов переводчика. Проверку хеша и переименование делает вызывающий.
 */
internal object ResumableDownload {
    enum class Outcome { DONE, NO_SPACE, NETWORK }

    /** Не чаще пяти обновлений прогресса в секунду: кольцо в меню плавно дотягивается до каждого. */
    private const val REPORT_INTERVAL_NS = 200_000_000L

    /** Запас свободного места поверх самого файла: система не должна остаться без места. */
    const val SPACE_MARGIN = 200L * 1024 * 1024

    /**
     * Докачивает [url] в [part] до [expectedBytes]. [onProgress] получает число уже записанных байт.
     * Отмена корутины оставляет [part] на месте — следующая загрузка продолжит с него.
     */
    suspend fun run(
        client: OkHttpClient,
        url: String,
        part: File,
        expectedBytes: Long,
        freeBytes: (File) -> Long,
        onProgress: (Long) -> Unit,
    ): Outcome = withContext(Dispatchers.IO) {
        part.parentFile?.mkdirs()
        // Хвост длиннее файла — мусор от чужой версии: начинаем заново.
        if (part.length() > expectedBytes) part.delete()
        val have = part.length()
        // Файл докачан, но процесс убили до проверки: сервер на Range за концом ответил бы 416 — сразу к проверке хеша.
        if (have == expectedBytes && have > 0) return@withContext Outcome.DONE
        if (freeBytes(part.parentFile ?: part) < expectedBytes - have + SPACE_MARGIN) return@withContext Outcome.NO_SPACE
        onProgress(have)
        val request = Request.Builder().url(url).apply { if (have > 0) header("Range", "bytes=$have-") }.build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext Outcome.NETWORK
            // Сервер мог проигнорировать Range — тогда пишем с нуля.
            val append = have > 0 && response.code == 206
            val body = response.body ?: return@withContext Outcome.NETWORK
            RandomAccessFile(part, "rw").use { out ->
                if (!append) out.setLength(0)
                out.seek(out.length())
                var written = out.length()
                val buffer = ByteArray(256 * 1024)
                var lastReportAt = System.nanoTime()
                body.byteStream().use { input ->
                    while (currentCoroutineContext().isActive) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        written += n
                        // По времени, а не по объёму: на быстрой сети шаг в 2 МБ давал десятки обновлений в секунду (каждое
                        // пересобирало меню языков и дёргало кольцо), на медленной — молчание по две секунды.
                        val now = System.nanoTime()
                        if (now - lastReportAt >= REPORT_INTERVAL_NS) {
                            lastReportAt = now
                            onProgress(written)
                        }
                    }
                }
                onProgress(written)
            }
        }
        currentCoroutineContext().ensureActive()
        Outcome.DONE
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(1 shl 20).use { input ->
            val buffer = ByteArray(1 shl 20)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
