package com.example.myapplication.reader.parse

import com.example.myapplication.reader.model.Block
import com.example.myapplication.reader.model.BookPosition
import com.example.myapplication.reader.model.Chapter
import com.example.myapplication.reader.model.LinkTarget
import com.example.myapplication.reader.model.ParagraphRole
import com.example.myapplication.reader.model.TocEntry

/** Блок до разрешения ссылок. */
internal sealed interface RawBlock {
    data class Paragraph(val content: RawText, val role: ParagraphRole = ParagraphRole.BODY) : RawBlock
    data class Heading(val content: RawText, val level: Int) : RawBlock
    data class Image(val imageId: String, val description: String? = null) : RawBlock
    data object Break : RawBlock
    data class Table(val rows: List<List<RawText>>) : RawBlock

    fun toBlock(resolver: (String) -> LinkTarget?): Block = when (this) {
        is Paragraph -> Block.Paragraph(content.resolve(resolver), role)
        is Heading -> Block.Heading(content.resolve(resolver), level)
        is Image -> Block.Image(imageId, description)
        Break -> Block.Break
        is Table -> Block.Table(rows.map { row -> row.map { it.resolve(resolver) } })
    }

    val length: Int
        get() = when (this) {
            is Paragraph -> content.text.length
            is Heading -> content.text.length
            is Table -> rows.sumOf { row -> row.sumOf { it.text.length } }
            else -> 1
        }
}

/** «С блока [block] начинается глава [title]»: даёт оглавление книги или эвристика. */
internal data class ChapterMark(val block: Int, val title: String, val level: Int)

internal data class Assembled(val chapters: List<Chapter>, val toc: List<TocEntry>)

/**
 * Общая нарезка на главы. Разборщики отдают плоский список блоков и отметки начала глав; здесь они становятся главами
 * и оглавлением. Нет отметок — главы ищутся по заголовкам; нет и их — книга из одной главы.
 */
internal object ChapterAssembler {
    const val NOTE_PREFIX = "note:"

    /** Глава длиннее этого делится на части: вёрстке нужны куски, которые можно измерить целиком. */
    private const val MAX_CHAPTER_CHARS = 120_000

    fun assemble(blocks: List<RawBlock>, marks: List<ChapterMark>, anchor: (String) -> Int? = { null }): Assembled {
        val effective = normalize(marks.ifEmpty { marksFromHeadings(blocks) }, blocks.size)

        // Границы глав: начало книги, отметки и принудительные разрезы слишком длинных кусков.
        val starts = sortedSetOf(0)
        effective.forEach { starts += it.block }
        var run = 0
        blocks.forEachIndexed { i, block ->
            if (i in starts) run = 0
            if (run >= MAX_CHAPTER_CHARS) {
                starts += i
                run = 0
            }
            run += block.length
        }

        val bounds = starts.filter { it < blocks.size }
        val chapterOf = IntArray(blocks.size)
        bounds.forEachIndexed { chapter, from ->
            val to = bounds.getOrElse(chapter + 1) { blocks.size }
            for (i in from until to) chapterOf[i] = chapter
        }
        fun position(i: Int): BookPosition {
            if (blocks.isEmpty()) return BookPosition.START
            val index = i.coerceIn(0, blocks.lastIndex)
            return BookPosition(chapterOf[index], index - bounds[chapterOf[index]])
        }
        val linkResolver: (String) -> LinkTarget? = { href ->
            when {
                href.startsWith("http://") || href.startsWith("https://") || href.startsWith("mailto:") -> LinkTarget.External(href)
                href.startsWith(NOTE_PREFIX) -> LinkTarget.Note(href.removePrefix(NOTE_PREFIX))
                else -> anchor(href)?.let { LinkTarget.Internal(position(it)) }
            }
        }

        val byStart = effective.associateBy { it.block }
        var current: ChapterMark? = null
        val chapters = bounds.mapIndexed { chapter, from ->
            val to = bounds.getOrElse(chapter + 1) { blocks.size }
            byStart[from]?.let { current = it }
            // У разрезанной главы продолжение носит то же название; у части до первой отметки названия нет.
            Chapter(current?.title, current?.level ?: 0, blocks.subList(from, to).map { it.toBlock(linkResolver) })
        }
        return Assembled(chapters, effective.map { TocEntry(it.title, it.level, position(it.block)) })
    }

    private fun normalize(marks: List<ChapterMark>, size: Int): List<ChapterMark> = marks
        .filter { it.block in 0 until size && it.title.isNotBlank() }
        .sortedBy { it.block }
        .distinctBy { it.block }

    private fun marksFromHeadings(blocks: List<RawBlock>): List<ChapterMark> {
        val headings = blocks.withIndex().mapNotNull { (i, b) ->
            val heading = b as? RawBlock.Heading ?: return@mapNotNull null
            val title = heading.content.text.replace('\n', ' ').trim()
            // Мусор распознавания сканов («^1», «§») главой не считается: нужна хотя бы одна буква или цифра.
            if (title.none(Char::isLetterOrDigit) || title.length > 200) null else ChapterMark(i, title, heading.level)
        }
        if (headings.isEmpty()) return emptyList()
        val top = headings.minOf { it.level }
        return headings.map { it.copy(level = (it.level - top).coerceIn(0, 4)) }
    }
}
