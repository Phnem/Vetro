package com.example.myapplication.reader.net

import com.example.myapplication.reader.model.BookFormat

/** Какую из ссылок книги открыть первой. */
object BookFilePicker {

    // VETRO-TAIL[book-file-source]: новая библиотека — её код `src` из API в этот список, место = приоритет.
    /** Выверенные вручную издания — раньше, распознанные сканы — в конце. */
    private val sources = listOf("standardebooks", "gutenberg", "wikisource", "archive")

    private val textFormats = listOf(BookFormat.EPUB, BookFormat.FB2, BookFormat.TXT, BookFormat.PDF)

    // У Internet Archive EPUB и TXT — машинное распознавание с ошибками, а PDF — сама отсканированная книга.
    private val scanFormats = listOf(BookFormat.PDF, BookFormat.EPUB, BookFormat.FB2, BookFormat.TXT)

    /**
     * Лучшие сверху. [languages] — языки читателя по убыванию предпочтения (`ru`, `en`); остальные языки остаются
     * в списке, но ниже. Порядок сервера (тома по порядку) сохраняется внутри равных.
     */
    fun rank(links: List<BookFileLink>, languages: List<String>): List<BookFileLink> {
        val wanted = languages.map { it.lowercase().substringBefore('-') }
        return links.sortedWith(
            compareBy<BookFileLink>(
                { wanted.indexOf(it.language).let { i -> if (i < 0) wanted.size else i } },
                { sources.indexOf(it.source).let { i -> if (i < 0) sources.size else i } },
                { (if (it.source == "archive") scanFormats else textFormats).indexOf(it.format) },
                { it.n },
            ),
        )
    }

    fun best(links: List<BookFileLink>, languages: List<String>): BookFileLink? = rank(links, languages).firstOrNull()
}
