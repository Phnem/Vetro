package com.example.myapplication.reader.parse

import com.example.myapplication.reader.model.BookDocument
import com.example.myapplication.reader.model.BookFormat
import com.example.myapplication.reader.model.BookMetadata
import com.example.myapplication.reader.model.BookParseException
import com.example.myapplication.reader.model.ParagraphRole
import com.example.myapplication.reader.model.SpanStyle
import com.example.myapplication.reader.model.TextSpan
import java.io.File

/**
 * Простой текст. Разметки нет, поэтому всё выводится из строк: абзацы — по пустым строкам (или по строке на абзац),
 * жёсткие переносы склеиваются, главы угадываются по заголовкам. Шапка и лицензия Project Gutenberg отрезаются,
 * название и автор берутся из шапки.
 */
internal object TxtParser {
    private const val MAX_BYTES = 32 * 1024 * 1024

    private val PG_START = Regex("""\*\*\* ?START OF (?:THE|THIS) PROJECT GUTENBERG[^\n]*\n""")
    private val PG_END = Regex("""\*\*\* ?END OF (?:THE|THIS) PROJECT GUTENBERG""")

    private const val NUMBER =
        """(?:\d{1,4}|[IVXLCDM]+|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|thirteen|fourteen|fifteen|""" +
            """sixteen|seventeen|eighteen|nineteen|twenty|first|second|third|перв\p{L}*|втор\p{L}*|трет\p{L}*|четв\p{L}*|""" +
            """пят\p{L}*|шест\p{L}*|седьм\p{L}*|восьм\p{L}*|девят\p{L}*|десят\p{L}*|\p{L}*надцат\p{L}*|двадцат\p{L}*|""" +
            """последн\p{L}*)"""
    private val KEYWORD_HEADING = Regex(
        """^(?:chapter|part|book|volume|act|scene|canto|letter|stave|глава|часть|книга|том|действие|явление|картина|песнь)""" +
            """\s+$NUMBER(?![\p{L}\d]).*""",
        RegexOption.IGNORE_CASE,
    )
    private val NAMED_HEADING = Regex(
        """^(?:prologue|epilogue|preface|introduction|foreword|afterword|пролог|эпилог|предисловие|введение|""" +
            """послесловие|вступление)[.:]?$""",
        RegexOption.IGNORE_CASE,
    )
    /** Само оглавление главой не считается. */
    private val CONTENTS = Regex("""^(?:contents|table of contents|оглавление|содержание)[.:]?$""", RegexOption.IGNORE_CASE)
    private val ROMAN = Regex("""^[IVXLC]{1,7}\.?$""")
    private val BARE_NUMBER = Regex("""^(\d{1,3})\.?$""")
    private val PG_ITALIC = Regex("""_([^_\n]{1,400}?)_""")
    private val SPACES = Regex("[ \t]+")

    fun parse(file: File): BookDocument.Reflow {
        if (file.length() > MAX_BYTES) throw BookParseException("Файл слишком велик")
        return parse(file.readBytes())
    }

    fun parse(bytes: ByteArray): BookDocument.Reflow {
        var text = TextDecoding.decode(bytes).removePrefix("﻿").replace("\r\n", "\n").replace('\r', '\n').replace('\u000C', '\n')
        val gutenberg = PG_START.find(text)
        var metadata = BookMetadata()
        if (gutenberg != null) {
            metadata = gutenbergMetadata(text.substring(0, gutenberg.range.first))
            val end = PG_END.find(text, gutenberg.range.last)?.range?.first ?: text.length
            text = text.substring(gutenberg.range.last + 1, end)
        }

        val groups = group(text.split('\n'))
        if (groups.isEmpty()) throw BookParseException("Файл пуст")
        val headings = findHeadings(groups)

        val blocks = ArrayList<RawBlock>(groups.size)
        val marks = ArrayList<ChapterMark>()
        val topLevel = headings.values.minOfOrNull { it.level } ?: 0
        groups.forEachIndexed { i, lines ->
            val heading = headings[i]
            if (heading != null) {
                marks += ChapterMark(blocks.size, heading.title, heading.level - topLevel)
                blocks += RawBlock.Heading(RawText(heading.title), heading.level - topLevel + 1)
            } else {
                blocks += paragraph(lines, gutenberg != null)
            }
        }
        val assembled = ChapterAssembler.assemble(blocks, marks)
        return BookDocument.Reflow(BookFormat.TXT, metadata, assembled.chapters, assembled.toc)
    }

    private fun gutenbergMetadata(header: String): BookMetadata {
        fun field(name: String) = Regex("""(?m)^$name:\s*(.+)$""").find(header)?.groupValues?.get(1)?.trim()
        val language = when (field("Language")?.lowercase()) {
            "english" -> "en"
            "russian" -> "ru"
            "french" -> "fr"
            "german" -> "de"
            "spanish" -> "es"
            "italian" -> "it"
            else -> null
        }
        return BookMetadata(title = field("Title"), authors = listOfNotNull(field("Author")), language = language)
    }

    /** Строки → абзацы. Если пустых строк почти нет, каждая строка — абзац (так набраны многие русские TXT). */
    private fun group(lines: List<String>): List<List<String>> {
        val blank = lines.count { it.isBlank() }
        if (blank * 40 < lines.size) return lines.filter { it.isNotBlank() }.map { listOf(it) }
        val groups = ArrayList<List<String>>()
        var current = ArrayList<String>()
        for (line in lines) {
            if (line.isBlank()) {
                if (current.isNotEmpty()) groups.add(current)
                current = ArrayList()
            } else {
                current.add(line)
            }
        }
        if (current.isNotEmpty()) groups.add(current)
        return groups
    }

    private class Heading(val title: String, val level: Int)

    private fun findHeadings(groups: List<List<String>>): Map<Int, Heading> {
        val found = LinkedHashMap<Int, Heading>()
        val capitals = LinkedHashMap<Int, Heading>()
        var expectedNumber = 1
        groups.forEachIndexed { i, lines ->
            if (lines.size > 2) return@forEachIndexed
            val first = lines[0].trim()
            val second = lines.getOrNull(1)?.trim()
            val joined = when {
                second == null -> first
                first.length > 40 -> return@forEachIndexed
                first.endsWith('.') || first.endsWith(':') -> "$first $second"
                else -> "$first. $second"
            }
            val title = joined.replace(SPACES, " ")
            if (title.length > 90 || CONTENTS.matches(first)) return@forEachIndexed

            val number = BARE_NUMBER.find(title)?.groupValues?.get(1)?.toInt()
            when {
                KEYWORD_HEADING.matches(first) -> found[i] = Heading(title, keywordLevel(first))
                NAMED_HEADING.matches(first) -> found[i] = Heading(title, 1)
                second == null && ROMAN.matches(title) -> found[i] = Heading(title, 2)
                // Одинокие числа — это и номера глав, и номера страниц после распознавания: берём только идущие подряд.
                number != null && number == expectedNumber -> {
                    found[i] = Heading(title, 2)
                    expectedNumber++
                }
                second == null && isCapitals(title) -> capitals[i] = Heading(title, 1)
            }
        }
        // Строки прописными — слабый признак: только когда других нет и их немного.
        val headings = when {
            found.isNotEmpty() -> found
            capitals.size * 8 < groups.size -> capitals
            else -> emptyMap()
        }
        return dropContentsList(headings)
    }

    private fun keywordLevel(line: String): Int = when (line.substringBefore(' ').lowercase()) {
        "part", "book", "volume", "часть", "книга", "том" -> 0
        "scene", "явление", "картина" -> 2
        else -> 1
    }

    private fun isCapitals(title: String): Boolean {
        val letters = title.filter(Char::isLetter)
        return letters.length >= 4 && letters.all(Char::isUpperCase) && !title.endsWith(',') && !title.endsWith(';')
    }

    /** Три и больше «заголовка» подряд без текста между ними — это оглавление в начале книги, а не главы. */
    private fun dropContentsList(headings: Map<Int, Heading>): Map<Int, Heading> {
        val drop = HashSet<Int>()
        val run = ArrayList<Int>()
        for (i in headings.keys.sorted()) {
            if (run.isNotEmpty() && i != run.last() + 1) {
                if (run.size >= 3) drop.addAll(run)
                run.clear()
            }
            run.add(i)
        }
        if (run.size >= 3) drop.addAll(run)
        return headings.filterKeys { it !in drop }
    }

    private fun paragraph(lines: List<String>, gutenberg: Boolean): RawBlock.Paragraph {
        // Стихи: все строки короткие или все с отступом — переносы сохраняются.
        val verse = lines.size >= 2 && (lines.all { it.startsWith("  ") } || lines.all { it.trim().length <= 52 })
        val joined = if (verse) lines.joinToString("\n") { it.trim() } else reflow(lines)
        val role = if (verse) ParagraphRole.VERSE else ParagraphRole.BODY
        return RawBlock.Paragraph(if (gutenberg) italics(joined) else RawText(joined), role)
    }

    /** Склеивает жёстко перенесённые строки; слово, разорванное дефисом, собирается обратно. */
    private fun reflow(lines: List<String>): String {
        val out = StringBuilder()
        for (line in lines) {
            val piece = line.trim().replace(SPACES, " ")
            val hyphenated = out.length >= 2 && out.last() == '-' && out[out.length - 2].isLetter() &&
                piece.firstOrNull()?.isLowerCase() == true
            if (hyphenated) out.setLength(out.length - 1) else if (out.isNotEmpty()) out.append(' ')
            out.append(piece)
        }
        return out.toString()
    }

    /** Курсив в текстах Project Gutenberg размечен подчёркиваниями. */
    private fun italics(text: String): RawText {
        if ('_' !in text) return RawText(text)
        val out = StringBuilder()
        val spans = ArrayList<TextSpan>()
        var from = 0
        for (match in PG_ITALIC.findAll(text)) {
            out.append(text, from, match.range.first)
            val start = out.length
            out.append(match.groupValues[1])
            spans += TextSpan(start, out.length, SpanStyle.ITALIC)
            from = match.range.last + 1
        }
        out.append(text, from, text.length)
        return RawText(out.toString(), spans)
    }
}
