package com.example.myapplication.reader.model

/**
 * Общая модель книги для будущей читалки. Все форматы сводятся к ней: экран не должен знать, был это EPUB, FB2 или TXT.
 * Исключение — PDF: это готовые страницы, их не перевёрстывают ([BookDocument.Paged]).
 */

enum class BookFormat(val extension: String) {
    EPUB("epub"), FB2("fb2"), TXT("txt"), PDF("pdf");

    companion object {
        fun fromCode(code: String): BookFormat? = entries.firstOrNull { it.extension.equals(code.trim(), ignoreCase = true) }
    }
}

data class BookMetadata(
    val title: String? = null,
    val authors: List<String> = emptyList(),
    val language: String? = null,
    val description: String? = null,
    val series: String? = null,
    val seriesNumber: String? = null,
    val genres: List<String> = emptyList(),
)

/** Картинка книги. Байты читаются по запросу: у сканов их могут быть сотни. */
class BookImage(val id: String, val mime: String?, private val loader: () -> ByteArray?) {
    fun bytes(): ByteArray? = loader()
}

enum class SpanStyle { ITALIC, BOLD, UNDERLINE, STRIKE, SUPERSCRIPT, SUBSCRIPT, CODE }

/** Диапазон `[start, end)` в [RichText.text]. */
data class TextSpan(val start: Int, val end: Int, val style: SpanStyle)

/** Ссылка внутри текста: сноска ([BookDocument.Reflow.notes]), другое место книги или внешний адрес. */
data class TextLink(val start: Int, val end: Int, val target: LinkTarget)

sealed interface LinkTarget {
    data class Note(val id: String) : LinkTarget
    data class Internal(val position: BookPosition) : LinkTarget
    data class External(val url: String) : LinkTarget
}

data class RichText(
    val text: String,
    val spans: List<TextSpan> = emptyList(),
    val links: List<TextLink> = emptyList(),
)

/** Смысловая роль абзаца: по ней вёрстка выбирает отступы и начертание. */
enum class ParagraphRole { BODY, EPIGRAPH, CITE, VERSE, SIGNATURE, PREFORMATTED }

sealed interface Block {
    /** Сколько «символов чтения» занимает блок: на этом считаются прогресс и позиция. */
    val length: Int

    data class Paragraph(val content: RichText, val role: ParagraphRole = ParagraphRole.BODY) : Block {
        override val length: Int get() = content.text.length
    }

    data class Heading(val content: RichText, val level: Int) : Block {
        override val length: Int get() = content.text.length
    }

    data class Image(val imageId: String, val description: String? = null) : Block {
        override val length: Int get() = 1
    }

    /** Пустая строка или разрыв между строфами. */
    data object Break : Block {
        override val length: Int get() = 1
    }

    data class Table(val rows: List<List<RichText>>) : Block {
        override val length: Int get() = rows.sumOf { row -> row.sumOf { it.text.length } }
    }
}

data class Chapter(val title: String?, val level: Int, val blocks: List<Block>) {
    val length: Int = blocks.sumOf { it.length }
}

/** Место в книге. Для [BookDocument.Paged] `chapter` — номер страницы, `block` и `offset` равны нулю. */
data class BookPosition(val chapter: Int, val block: Int = 0, val offset: Int = 0) : Comparable<BookPosition> {
    override fun compareTo(other: BookPosition): Int =
        compareValuesBy(this, other, BookPosition::chapter, BookPosition::block, BookPosition::offset)

    companion object {
        val START = BookPosition(0)
    }
}

data class TocEntry(val title: String, val level: Int, val position: BookPosition)

sealed interface BookDocument {
    val format: BookFormat
    val metadata: BookMetadata
    val toc: List<TocEntry>

    data class Reflow(
        override val format: BookFormat,
        override val metadata: BookMetadata,
        val chapters: List<Chapter>,
        override val toc: List<TocEntry>,
        val notes: Map<String, List<Block>> = emptyMap(),
        val images: Map<String, BookImage> = emptyMap(),
        val coverId: String? = null,
    ) : BookDocument {
        val cover: BookImage? get() = coverId?.let(images::get)

        /** Длина всего текста в символах чтения. */
        val length: Int = chapters.sumOf { it.length }
    }

    /** Готовые страницы (PDF): рендерит [com.example.myapplication.reader.pdf.PdfPageRenderer]. */
    data class Paged(
        override val metadata: BookMetadata,
        val pageCount: Int,
        override val toc: List<TocEntry>,
    ) : BookDocument {
        override val format: BookFormat get() = BookFormat.PDF
    }
}

/** Книгу нельзя открыть: повреждена, защищена или это вовсе не книга. */
class BookParseException(message: String, cause: Throwable? = null) : Exception(message, cause)
