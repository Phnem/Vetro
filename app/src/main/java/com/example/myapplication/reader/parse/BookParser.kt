package com.example.myapplication.reader.parse

import com.example.myapplication.reader.model.BookDocument
import com.example.myapplication.reader.model.BookFormat
import com.example.myapplication.reader.model.BookMetadata
import com.example.myapplication.reader.model.BookParseException
import com.example.myapplication.reader.model.BookPosition
import com.example.myapplication.reader.model.TocEntry
import com.example.myapplication.reader.pdf.PdfStructure
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Единая точка входа движка: файл книги → [BookDocument]. Формат определяется по содержимому. */
object BookParser {
    suspend fun open(file: File): BookDocument = withContext(Dispatchers.IO) { parse(file) }

    /** Блокирующий разбор: не вызывать на главном потоке. Любой сбой — [BookParseException]. */
    fun parse(file: File): BookDocument {
        try {
            return when (FormatSniffer.sniff(file)) {
                BookFormat.EPUB -> EpubParser.parse(file)
                BookFormat.FB2 -> Fb2Parser.parse(file)
                BookFormat.TXT -> TxtParser.parse(file)
                BookFormat.PDF -> pdf(file)
                null -> throw BookParseException("Это не файл книги")
            }
        } catch (e: BookParseException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw BookParseException("Не удалось открыть книгу", e)
        } catch (e: StackOverflowError) {
            // Файл из сети не должен ронять приложение, даже если какой-то обход остался без предела.
            throw BookParseException("Не удалось открыть книгу", e)
        }
    }

    /** Если структуру прочитать нельзя, `pageCount` = 0: число страниц даст рендерер. */
    private fun pdf(file: File): BookDocument.Paged {
        val info = PdfStructure.read(file)
        return BookDocument.Paged(
            metadata = BookMetadata(title = info?.title, authors = listOfNotNull(info?.author)),
            pageCount = info?.pageCount ?: 0,
            toc = info?.outline.orEmpty().map { TocEntry(it.title, it.level, BookPosition(it.page)) },
        )
    }
}
