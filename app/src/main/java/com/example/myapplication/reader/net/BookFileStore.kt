package com.example.myapplication.reader.net

import com.example.myapplication.media.source.await
import com.example.myapplication.reader.parse.FormatSniffer
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

class BookDownloadException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Скачивание файла книги по ссылке и дисковый кэш.
 *
 * [client] должен быть обычным клиентом без авторизации: ссылки ведут на чужие сайты, токен приложения им не нужен.
 * В кэш попадает только файл, который действительно оказался книгой заявленного формата.
 */
class BookFileStore(
    private val directory: File,
    client: OkHttpClient,
    private val maxFileBytes: Long = 150L * 1024 * 1024,
    private val cacheLimitBytes: Long = 500L * 1024 * 1024,
) {
    // Викитека собирает книгу на лету и на больших томах молчит дольше обычного таймаута.
    private val http = client.newBuilder().readTimeout(90, TimeUnit.SECONDS).build()
    private val locks = ConcurrentHashMap<String, Mutex>()

    /** Уже скачанный файл или null. */
    fun cached(link: BookFileLink): File? = target(link).takeIf { it.isFile && it.length() > 0 }

    /** Файл из кэша или из сети. [onProgress] — получено байт и всего (null, если сервер не сказал). */
    suspend fun fetch(link: BookFileLink, onProgress: (received: Long, total: Long?) -> Unit = { _, _ -> }): File =
        withContext(Dispatchers.IO) {
            locks.getOrPut(link.url) { Mutex() }.withLock {
                cached(link)?.let { return@withLock it.apply { setLastModified(System.currentTimeMillis()) } }
                directory.mkdirs()
                val part = File(directory, target(link).name + ".part")
                try {
                    val url = link.url.toHttpUrlOrNull() ?: throw BookDownloadException("Неверная ссылка на книгу")
                    download(url, part, onProgress)
                    // Standard Ebooks вместо файла отдаёт страницу «скачивание началось» с переходом на сам файл.
                    refreshTarget(part, url)?.let { download(it, part, onProgress) }
                    if (FormatSniffer.sniff(part) != link.format) {
                        throw BookDownloadException("По ссылке пришёл не ${link.format.extension.uppercase()}-файл")
                    }
                    val file = target(link)
                    Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    evict(keep = file)
                    file
                } catch (e: BookDownloadException) {
                    throw e
                } catch (e: IOException) {
                    throw BookDownloadException("Не удалось скачать книгу", e)
                } finally {
                    part.delete()
                }
            }
        }

    fun remove(link: BookFileLink) {
        target(link).delete()
    }

    fun sizeBytes(): Long = directory.listFiles()?.sumOf { it.length() } ?: 0L

    fun clear() {
        directory.listFiles()?.forEach { it.delete() }
    }

    private fun target(link: BookFileLink): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(link.url.toByteArray())
            .take(16).joinToString("") { "%02x".format(it) }
        return File(directory, "$hash.${link.format.extension}")
    }

    private suspend fun download(url: HttpUrl, into: File, onProgress: (Long, Long?) -> Unit) = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        http.newCall(request).await().use { response ->
            if (!response.isSuccessful) throw BookDownloadException("Источник ответил ${response.code}")
            val total = response.body.contentLength().takeIf { it > 0 }
            if (total != null && total > maxFileBytes) throw BookDownloadException("Файл слишком большой")
            var received = 0L
            response.body.byteStream().use { input ->
                into.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        received += read
                        if (received > maxFileBytes) throw BookDownloadException("Файл слишком большой")
                        output.write(buffer, 0, read)
                        onProgress(received, total)
                    }
                }
            }
            if (received == 0L) throw BookDownloadException("Источник прислал пустой файл")
        }
    }

    /** Адрес из `<meta http-equiv="refresh">`, если скачалась такая страница. Переход только в пределах того же сайта. */
    private fun refreshTarget(file: File, from: HttpUrl): HttpUrl? {
        if (file.length() > MAX_REFRESH_PAGE) return null
        val head = file.readText()
        if (!head.trimStart().startsWith("<")) return null
        val value = REFRESH.find(head)?.groupValues?.get(1) ?: return null
        val next = from.resolve(value.replace("&amp;", "&")) ?: return null
        return next.takeIf { it.host == from.host && it.scheme == from.scheme }
    }

    private fun evict(keep: File) {
        val files = directory.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") } ?: return
        var total = files.sumOf { it.length() }
        for (file in files.sortedBy { it.lastModified() }) {
            if (total <= cacheLimitBytes) return
            if (file == keep) continue
            val length = file.length()
            if (file.delete()) total -= length
        }
    }

    private companion object {
        const val USER_AGENT = "Vetro/1.0 (Android; book reader; +https://vetrostudio.bid)"
        const val MAX_REFRESH_PAGE = 128L * 1024
        val REFRESH = Regex(
            """<meta[^>]+http-equiv=["']refresh["'][^>]+content=["']\s*\d+\s*;\s*url=([^"']+)["']""",
            RegexOption.IGNORE_CASE,
        )
    }
}
