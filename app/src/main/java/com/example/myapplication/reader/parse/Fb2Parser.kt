package com.example.myapplication.reader.parse

import com.example.myapplication.reader.model.Block
import com.example.myapplication.reader.model.BookDocument
import com.example.myapplication.reader.model.BookFormat
import com.example.myapplication.reader.model.BookImage
import com.example.myapplication.reader.model.BookMetadata
import com.example.myapplication.reader.model.BookParseException
import com.example.myapplication.reader.model.ParagraphRole
import com.example.myapplication.reader.model.SpanStyle
import java.io.File
import java.util.Base64
import java.util.zip.ZipFile
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser

/** FictionBook 2 (.fb2 и .fb2.zip): секции → главы, тело `notes` → сноски, `binary` → картинки. */
internal object Fb2Parser {
    private const val MAX_BYTES = 64 * 1024 * 1024

    fun parse(file: File): BookDocument.Reflow = parse(readBytes(file))

    fun parse(bytes: ByteArray): BookDocument.Reflow {
        val doc = Jsoup.parse(TextDecoding.decode(bytes), "", Parser.xmlParser())
        val root = doc.children().firstOrNull { it.localName() == "fictionbook" }
            ?: throw BookParseException("Это не FictionBook")

        val images = LinkedHashMap<String, BookImage>()
        for (binary in root.kids("binary")) {
            val id = binary.attr("id")
            if (id.isBlank()) continue
            val base64 = binary.wholeText()
            images[id] = BookImage(id, binary.attr("content-type").ifBlank { null }) {
                runCatching { Base64.getMimeDecoder().decode(base64.trim()) }.getOrNull()
            }
        }

        val titleInfo = root.kid("description")?.kid("title-info")
        val coverId = titleInfo?.kid("coverpage")?.kid("image")?.imageId()?.takeIf { it in images }

        val main = Walker()
        val notes = LinkedHashMap<String, List<Block>>()
        for (body in root.kids("body")) {
            val name = body.attr("name").lowercase()
            if (name == "notes" || name == "comments") {
                for (section in body.kids("section")) collectNotes(section, notes)
            } else {
                main.body(body)
            }
        }
        if (main.blocks.isEmpty()) throw BookParseException("В файле нет текста книги")

        // Ссылки `#n1` на тело сносок становятся сносками, остальные — переходами внутри книги.
        val blocks = main.blocks.map { rewriteNoteLinks(it, notes.keys) }
        val assembled = ChapterAssembler.assemble(blocks, main.marks, main.anchors::get)
        return BookDocument.Reflow(
            format = BookFormat.FB2,
            metadata = metadata(titleInfo),
            chapters = assembled.chapters,
            toc = assembled.toc,
            notes = notes,
            images = images,
            coverId = coverId,
        )
    }

    private fun readBytes(file: File): ByteArray {
        val head = file.inputStream().use { input -> ByteArray(2).also { input.read(it) } }
        if (head[0] != 'P'.code.toByte() || head[1] != 'K'.code.toByte()) {
            if (file.length() > MAX_BYTES) throw BookParseException("Файл слишком велик")
            return file.readBytes()
        }
        ZipFile(file).use { zip ->
            val entry = zip.entries().asSequence().firstOrNull { it.name.endsWith(".fb2", ignoreCase = true) }
                ?: throw BookParseException("В архиве нет файла .fb2")
            return zip.getInputStream(entry).use { it.readLimited(MAX_BYTES) }
        }
    }

    private fun metadata(info: Element?): BookMetadata {
        if (info == null) return BookMetadata()
        val authors = info.kids("author").mapNotNull { author ->
            listOf("first-name", "middle-name", "last-name")
                .mapNotNull { author.kid(it)?.text()?.trim()?.ifBlank { null } }
                .joinToString(" ")
                .ifBlank { author.kid("nickname")?.text()?.trim().orEmpty() }
                .ifBlank { null }
        }
        val sequence = info.kid("sequence")
        return BookMetadata(
            title = info.kid("book-title")?.text()?.trim()?.ifBlank { null },
            authors = authors,
            language = info.kid("lang")?.text()?.trim()?.ifBlank { null },
            description = info.kid("annotation")?.let { annotation ->
                annotation.children().joinToString("\n") { it.text() }.trim().ifBlank { annotation.text().trim() }.ifBlank { null }
            },
            series = sequence?.attr("name")?.ifBlank { null },
            seriesNumber = sequence?.attr("number")?.ifBlank { null },
            genres = info.kids("genre").map { it.text().trim() }.filter { it.isNotEmpty() },
        )
    }

    private fun collectNotes(section: Element, into: MutableMap<String, List<Block>>) {
        val id = section.attr("id")
        if (id.isNotBlank()) {
            val walker = Walker()
            // Заголовок сноски — только её номер; в тексте сноски он не нужен.
            for (child in section.children()) {
                val name = child.localName()
                if (name != "title" && name != "section") walker.block(child, ParagraphRole.BODY, 1)
            }
            into[id] = walker.blocks.map { it.toBlock { null } }
        }
        for (nested in section.kids("section")) collectNotes(nested, into)
    }

    private fun rewriteNoteLinks(block: RawBlock, notes: Set<String>): RawBlock {
        fun text(t: RawText) = if (t.links.isEmpty()) {
            t
        } else {
            t.copy(
                links = t.links.map { link ->
                    val id = link.href.removePrefix("#")
                    if (link.href.startsWith("#") && id in notes) link.copy(href = ChapterAssembler.NOTE_PREFIX + id) else link
                },
            )
        }
        return when (block) {
            is RawBlock.Paragraph -> block.copy(content = text(block.content))
            is RawBlock.Heading -> block.copy(content = text(block.content))
            is RawBlock.Table -> block.copy(rows = block.rows.map { row -> row.map(::text) })
            else -> block
        }
    }

    private class Walker {
        val blocks = ArrayList<RawBlock>()
        val marks = ArrayList<ChapterMark>()
        val anchors = HashMap<String, Int>()

        fun body(body: Element) {
            for (child in body.children()) {
                if (child.localName() == "section") section(child, 0) else block(child, ParagraphRole.BODY, 1)
            }
        }

        private fun section(section: Element, depth: Int) {
            anchor(section)
            val title = section.kid("title")
            if (title != null) {
                val text = title.children().filter { it.localName() == "p" }.map { it.text().trim() }
                    .filter { it.isNotEmpty() }
                    .reduceOrNull { acc, part -> acc.trimEnd('.') + ". " + part }
                    ?: title.text().trim()
                if (text.isNotBlank()) marks += ChapterMark(blocks.size, text, depth.coerceAtMost(4))
            }
            for (child in section.children()) {
                if (child.localName() == "section") section(child, depth + 1) else block(child, ParagraphRole.BODY, depth + 1)
            }
        }

        fun block(element: Element, role: ParagraphRole, level: Int) {
            anchor(element)
            when (element.localName()) {
                "title" -> for (p in element.children()) heading(p, level.coerceIn(1, 6))
                "subtitle" -> heading(element, (level + 1).coerceIn(2, 6))
                "p" -> paragraph(element, role)
                "v" -> paragraph(element, ParagraphRole.VERSE)
                "text-author", "date" -> paragraph(element, ParagraphRole.SIGNATURE)
                "empty-line" -> blocks += RawBlock.Break
                "image" -> element.imageId()?.let { blocks += RawBlock.Image(it, element.attr("alt").ifBlank { null }) }
                "epigraph" -> element.children().forEach { block(it, ParagraphRole.EPIGRAPH, level) }
                "cite", "annotation" -> element.children().forEach { block(it, ParagraphRole.CITE, level) }
                "poem" -> element.children().forEach { child ->
                    block(child, if (child.localName() == "epigraph") ParagraphRole.EPIGRAPH else ParagraphRole.VERSE, level)
                }
                "stanza" -> {
                    val previous = blocks.lastOrNull()
                    if (previous is RawBlock.Paragraph && previous.role == ParagraphRole.VERSE) blocks += RawBlock.Break
                    element.children().forEach { block(it, ParagraphRole.VERSE, level) }
                }
                "table" -> table(element)
                "section" -> section(element, level)
                else -> if (element.childrenSize() > 0) element.children().forEach { block(it, role, level) } else paragraph(element, role)
            }
        }

        private fun heading(element: Element, level: Int) {
            anchor(element)
            val builder = RichTextBuilder()
            inline(element, builder)
            builder.take()?.let { blocks += RawBlock.Heading(it, level) }
        }

        private fun paragraph(element: Element, role: ParagraphRole) {
            val builder = RichTextBuilder()
            inline(element, builder)
            builder.take()?.let { blocks += RawBlock.Paragraph(it, role) }
        }

        private fun table(table: Element) {
            val rows = table.kids("tr").map { row ->
                row.children().map { cell -> RichTextBuilder().also { inline(cell, it) }.take() ?: RawText("") }
            }.filter { it.isNotEmpty() }
            if (rows.isNotEmpty()) blocks += RawBlock.Table(rows)
        }

        private fun inline(node: Node, builder: RichTextBuilder) {
            for (child in node.childNodes()) {
                if (child is TextNode) {
                    builder.append(child.wholeText)
                } else if (child is Element) {
                    anchor(child)
                    val style = when (child.localName()) {
                        "emphasis" -> SpanStyle.ITALIC
                        "strong" -> SpanStyle.BOLD
                        "strikethrough" -> SpanStyle.STRIKE
                        "sup" -> SpanStyle.SUPERSCRIPT
                        "sub" -> SpanStyle.SUBSCRIPT
                        "code" -> SpanStyle.CODE
                        else -> null
                    }
                    val href = if (child.localName() == "a") child.hrefAttr() else null
                    style?.let(builder::open)
                    if (href != null) builder.openLink(href)
                    inline(child, builder)
                    if (href != null) builder.closeLink()
                    style?.let(builder::close)
                }
            }
        }

        private fun anchor(element: Element) {
            val id = element.attr("id")
            if (id.isNotBlank()) anchors.putIfAbsent("#$id", blocks.size)
        }
    }

    private fun Element.localName(): String = tagName().substringAfter(':').lowercase()

    private fun Element.kids(name: String): List<Element> = children().filter { it.localName() == name }

    private fun Element.kid(name: String): Element? = children().firstOrNull { it.localName() == name }

    /** Ссылка пишется с любым префиксом пространства имён XLink: `l:href`, `xlink:href`, `href`. */
    private fun Element.hrefAttr(): String? =
        attributes().firstOrNull { it.key.substringAfter(':').equals("href", ignoreCase = true) }?.value?.ifBlank { null }

    private fun Element.imageId(): String? = hrefAttr()?.removePrefix("#")
}
