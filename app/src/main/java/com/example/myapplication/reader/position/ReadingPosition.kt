package com.example.myapplication.reader.position

import com.example.myapplication.reader.model.Block
import com.example.myapplication.reader.model.BookDocument
import com.example.myapplication.reader.model.BookPosition
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Где читатель остановился. Кроме номеров главы и абзаца хранятся кусок текста и доля книги: Викитека пересобирает
 * файл при каждом скачивании, и номера после правок на сайте могут съехать.
 */
data class SavedPosition(
    val bookId: String,
    /** Ссылка, из которой получен файл: у разных изданий места свои. */
    val fileUrl: String,
    val position: BookPosition,
    /** Доля прочитанного, 0..1. */
    val fraction: Float,
    val snippet: String,
    val updatedAt: Long,
)

/** Перевод позиции в долю книги и обратно, и поиск сохранённого места в открытой книге. */
object ReadingProgress {
    private const val SNIPPET = 60

    fun capture(document: BookDocument, bookId: String, fileUrl: String, position: BookPosition, now: Long): SavedPosition {
        val snippet = if (document is BookDocument.Reflow) {
            textAt(document, position)?.let { it.substring(position.offset.coerceIn(0, it.length)).take(SNIPPET) }.orEmpty()
        } else {
            ""
        }
        return SavedPosition(bookId, fileUrl, position, fraction(document, position), snippet, now)
    }

    fun fraction(document: BookDocument, position: BookPosition): Float = when (document) {
        is BookDocument.Paged ->
            if (document.pageCount <= 1) 0f else (position.chapter.toFloat() / (document.pageCount - 1)).coerceIn(0f, 1f)
        is BookDocument.Reflow -> {
            var before = 0L
            for ((index, chapter) in document.chapters.withIndex()) {
                if (index < position.chapter) {
                    before += chapter.length
                    continue
                }
                if (index == position.chapter) {
                    before += chapter.blocks.take(position.block).sumOf { it.length }
                    before += position.offset.coerceIn(0, chapter.blocks.getOrNull(position.block)?.length ?: 0)
                }
                break
            }
            if (document.length == 0) 0f else (before.toFloat() / document.length).coerceIn(0f, 1f)
        }
    }

    /** Место по доле книги: ползунок прокрутки и запасной способ восстановления. */
    fun at(document: BookDocument, fraction: Float): BookPosition {
        val share = fraction.coerceIn(0f, 1f)
        return when (document) {
            is BookDocument.Paged -> BookPosition(Math.round(share * (document.pageCount - 1).coerceAtLeast(0)))
            is BookDocument.Reflow -> {
                var left = Math.round(share * document.length.toDouble())
                for ((c, chapter) in document.chapters.withIndex()) {
                    if (left >= chapter.length && c < document.chapters.lastIndex) {
                        left -= chapter.length
                        continue
                    }
                    for ((b, block) in chapter.blocks.withIndex()) {
                        if (left >= block.length && b < chapter.blocks.lastIndex) {
                            left -= block.length
                            continue
                        }
                        return BookPosition(c, b, left.toInt().coerceIn(0, block.length))
                    }
                    return BookPosition(c)
                }
                BookPosition.START
            }
        }
    }

    /** Открыть там, где остановились: по номерам, затем по куску текста, затем по доле книги. */
    fun restore(document: BookDocument, saved: SavedPosition): BookPosition {
        if (document is BookDocument.Paged) {
            return BookPosition(saved.position.chapter.coerceIn(0, (document.pageCount - 1).coerceAtLeast(0)))
        }
        document as BookDocument.Reflow
        val exact = textAt(document, saved.position)
        if (saved.snippet.isNotEmpty() && exact != null && exact.startsWith(saved.snippet, saved.position.offset)) {
            return saved.position
        }
        if (saved.snippet.length >= 12) {
            var best: BookPosition? = null
            var distance = Float.MAX_VALUE
            document.chapters.forEachIndexed { c, chapter ->
                chapter.blocks.forEachIndexed { b, block ->
                    val offset = block.text()?.indexOf(saved.snippet) ?: -1
                    if (offset >= 0) {
                        val candidate = BookPosition(c, b, offset)
                        val d = abs(fraction(document, candidate) - saved.fraction)
                        if (d < distance) {
                            best = candidate
                            distance = d
                        }
                    }
                }
            }
            best?.let { return it }
        }
        return at(document, saved.fraction)
    }

    private fun textAt(document: BookDocument.Reflow, position: BookPosition): String? =
        document.chapters.getOrNull(position.chapter)?.blocks?.getOrNull(position.block)?.text()

    private fun Block.text(): String? = when (this) {
        is Block.Paragraph -> content.text
        is Block.Heading -> content.text
        else -> null
    }
}

/** Позиции чтения в одном JSON-файле. Вызывать не из главного потока. */
class ReadingPositionStore(private val file: File) {
    private var cache: MutableMap<String, SavedPosition>? = null

    @Synchronized
    fun save(position: SavedPosition) {
        val all = load()
        all[key(position.bookId, position.fileUrl)] = position
        write(all.values)
    }

    @Synchronized
    fun get(bookId: String, fileUrl: String): SavedPosition? = load()[key(bookId, fileUrl)]

    /** Последнее место в книге, в каком бы издании её ни читали. */
    @Synchronized
    fun latest(bookId: String): SavedPosition? = load().values.filter { it.bookId == bookId }.maxByOrNull { it.updatedAt }

    @Synchronized
    fun forget(bookId: String) {
        val all = load()
        if (all.values.removeAll { it.bookId == bookId }) write(all.values)
    }

    private fun key(bookId: String, fileUrl: String) = "$bookId\n$fileUrl"

    private fun load(): MutableMap<String, SavedPosition> = cache ?: read().also { cache = it }

    private fun read(): MutableMap<String, SavedPosition> {
        val out = LinkedHashMap<String, SavedPosition>()
        if (!file.isFile) return out
        // Повреждённый файл не должен мешать читать: начинаем заново.
        val items = runCatching { Json.parseToJsonElement(file.readText()).jsonArray }.getOrNull() ?: JsonArray(emptyList())
        for (element in items) {
            val item = runCatching { parse(element.jsonObject) }.getOrNull() ?: continue
            out[key(item.bookId, item.fileUrl)] = item
        }
        return out
    }

    private fun parse(o: JsonObject): SavedPosition? {
        fun text(name: String) = o[name]?.jsonPrimitive?.contentOrNull
        fun number(name: String) = o[name]?.jsonPrimitive?.intOrNull ?: 0
        return SavedPosition(
            bookId = text("book") ?: return null,
            fileUrl = text("file") ?: return null,
            position = BookPosition(number("chapter"), number("block"), number("offset")),
            fraction = o["fraction"]?.jsonPrimitive?.doubleOrNull?.toFloat() ?: 0f,
            snippet = text("snippet").orEmpty(),
            updatedAt = o["at"]?.jsonPrimitive?.longOrNull ?: 0L,
        )
    }

    private fun write(items: Collection<SavedPosition>) {
        val array = buildJsonArray {
            for (item in items) {
                add(
                    buildJsonObject {
                        put("book", item.bookId)
                        put("file", item.fileUrl)
                        put("chapter", item.position.chapter)
                        put("block", item.position.block)
                        put("offset", item.position.offset)
                        put("fraction", item.fraction)
                        put("snippet", item.snippet)
                        put("at", item.updatedAt)
                    },
                )
            }
        }
        file.parentFile?.mkdirs()
        val temp = File(file.path + ".tmp")
        temp.writeText(array.toString())
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
}
