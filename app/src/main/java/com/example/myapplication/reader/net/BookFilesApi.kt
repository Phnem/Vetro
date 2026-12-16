package com.example.myapplication.reader.net

import com.example.myapplication.media.source.await
import com.example.myapplication.reader.model.BookFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** Одна ссылка на текст книги из каталога Vetro. Сами файлы лежат у внешних библиотек. */
data class BookFileLink(
    val vetroId: String,
    /** Номер ссылки внутри книги. */
    val n: Int,
    val format: BookFormat,
    val language: String,
    val url: String,
    /** Страница источника: нужна для атрибуции (у Викитеки лицензия CC BY-SA). */
    val page: String?,
    /** `wikisource`, `gutenberg`, `standardebooks` или `archive`. */
    val source: String,
    val license: String,
    val size: Long?,
    /** Название издания у источника: том, перевод. Отличает друг от друга несколько файлов одной книги. */
    val title: String?,
)

/** `GET /v1/books/{id}/files`: где взять текст книги. */
class BookFilesApi(
    private val http: OkHttpClient,
    private val apiV1: String,
) {
    private val json = Json { ignoreUnknownKeys = true }

    /** Пустой список — файлов у книги нет. null — не удалось узнать (сеть, сбой сервера): стоит спросить позже. */
    suspend fun files(vetroId: String): List<BookFileLink>? = withContext(Dispatchers.IO) {
        try {
            val url = "$apiV1/books/$vetroId/files".toHttpUrlOrNull() ?: return@withContext null
            http.newCall(Request.Builder().url(url).build()).await().use { response ->
                when {
                    response.code == 404 -> emptyList()
                    !response.isSuccessful -> null
                    else -> parse(vetroId, json.parseToJsonElement(response.body.string()).jsonObject)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    internal fun parse(vetroId: String, body: JsonObject): List<BookFileLink>? {
        val files = body["files"]?.jsonArray ?: return null
        return files.mapNotNull { element ->
            val o = element.jsonObject
            fun text(key: String) = o[key]?.jsonPrimitive?.contentOrNull
            // Незнакомый формат от нового сервера — пропускаем ссылку, а не ломаем весь список.
            val format = BookFormat.fromCode(text("fmt") ?: return@mapNotNull null) ?: return@mapNotNull null
            BookFileLink(
                vetroId = vetroId,
                n = o["n"]?.jsonPrimitive?.longOrNull?.toInt() ?: 0,
                format = format,
                language = text("lang") ?: "unknown",
                url = text("url") ?: return@mapNotNull null,
                page = text("page"),
                source = text("src") ?: "",
                license = text("lic") ?: "",
                size = o["size"]?.jsonPrimitive?.longOrNull,
                title = text("t"),
            )
        }
    }
}
