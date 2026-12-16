package com.example.myapplication.reader

import com.example.myapplication.reader.model.Block
import com.example.myapplication.reader.model.BookDocument
import com.example.myapplication.reader.parse.BookParser
import java.io.File

/**
 * Образцы лежат в `src/test/resources/reader/`. Настоящие файлы взяты из источников каталога и обрезаны
 * (шрифты и картинки заменены заглушками, в главах оставлены первые абзацы); `handmade_*` написаны для тестов.
 */
internal fun fixture(name: String): File =
    File(checkNotNull(ReaderFixturesMarker::class.java.classLoader?.getResource("reader/$name")) { "нет образца $name" }.toURI())

private class ReaderFixturesMarker

internal fun reflow(name: String): BookDocument.Reflow = BookParser.parse(fixture(name)) as BookDocument.Reflow

internal fun Block.plain(): String = when (this) {
    is Block.Paragraph -> content.text
    is Block.Heading -> content.text
    else -> ""
}

internal fun BookDocument.Reflow.plain(): String = chapters.flatMap { it.blocks }.joinToString("\n") { it.plain() }
