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
import java.util.zip.ZipFile
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser

/**
 * EPUB 2 и 3: порядок чтения — `spine`, главы — по оглавлению (`nav` или `toc.ncx`), без него — по заголовкам.
 * Картинки читаются из архива по запросу, поэтому файл должен жить, пока открыта книга.
 */
internal object EpubParser {
    private const val MAX_PAGE = 16 * 1024 * 1024
    private val CREATOR_ROLE = Regex("""^(?:автор|author)[:\s]+""", RegexOption.IGNORE_CASE)
    private const val MAX_TOTAL = 128L * 1024 * 1024
    private const val MAX_IMAGE = 24 * 1024 * 1024

    fun parse(file: File): BookDocument.Reflow = ZipFile(file).use { zip -> parse(file, zip) }

    private fun parse(file: File, zip: ZipFile): BookDocument.Reflow {
        rejectDrm(zip)
        val opfPath = xml(zip, "META-INF/container.xml")?.all("rootfile")?.firstOrNull()?.attr("full-path")
            ?.takeIf { it.isNotBlank() } ?: throw BookParseException("Это не EPUB: нет container.xml")
        val opf = xml(zip, opfPath) ?: throw BookParseException("Это не EPUB: нет описания книги")
        val base = opfPath.substringBeforeLast('/', "")

        val manifest = LinkedHashMap<String, Item>()
        for (item in opf.all("item")) {
            val href = item.attr("href")
            if (href.isBlank()) continue
            manifest[item.attr("id")] = Item(resolve(base, href), item.attr("media-type"), item.attr("properties").split(' '))
        }
        val spine = opf.all("spine").firstOrNull() ?: throw BookParseException("Это не EPUB: нет порядка чтения")
        val pages = spine.all("itemref")
            .filter { it.attr("linear") != "no" }
            .mapNotNull { manifest[it.attr("idref")] }
            .filter { zip.getEntry(it.path) != null }
        if (pages.isEmpty()) throw BookParseException("В книге нет страниц")

        val images = LinkedHashMap<String, BookImage>()
        for (item in manifest.values) {
            if (item.mediaType.startsWith("image/") && zip.getEntry(item.path) != null) images[item.path] = image(file, item)
        }

        val walker = Walker(images.keys)
        var total = 0L
        for (page in pages) {
            val bytes = entry(zip, page.path, MAX_PAGE) ?: continue
            total += bytes.size
            if (total > MAX_TOTAL) throw BookParseException("Книга слишком велика")
            walker.page(page.path, Jsoup.parse(TextDecoding.decode(bytes), "", Parser.xmlParser()))
        }
        if (walker.blocks.isEmpty()) throw BookParseException("В книге нет текста")

        val blocks = walker.blocks.map { walker.resolveNoteLinks(it) }
        val marks = tocMarks(zip, manifest, spine, walker)
        val assembled = ChapterAssembler.assemble(blocks, marks, walker::anchor)
        return BookDocument.Reflow(
            format = BookFormat.EPUB,
            metadata = metadata(opf),
            chapters = assembled.chapters,
            toc = assembled.toc,
            notes = walker.notes,
            images = images,
            coverId = coverPath(opf, manifest, images),
        )
    }

    private class Item(val path: String, val mediaType: String, val properties: List<String>)

    /** Зашифрованное содержимое читать нечем; обфускация шрифтов не в счёт — шрифты читалке не нужны. */
    private fun rejectDrm(zip: ZipFile) {
        val encryption = xml(zip, "META-INF/encryption.xml") ?: return
        val locked = encryption.all("cipherreference").any { ref ->
            val uri = ref.attr("URI").lowercase()
            !(uri.endsWith(".ttf") || uri.endsWith(".otf") || uri.endsWith(".woff") || uri.endsWith(".woff2"))
        }
        if (locked) throw BookParseException("Книга защищена DRM")
    }

    private fun image(file: File, item: Item): BookImage = BookImage(item.path, item.mediaType) {
        runCatching { ZipFile(file).use { entry(it, item.path, MAX_IMAGE) } }.getOrNull()
    }

    private fun entry(zip: ZipFile, path: String, limit: Int): ByteArray? {
        val entry = zip.getEntry(path) ?: return null
        return zip.getInputStream(entry).use { it.readLimited(limit) }
    }

    private fun xml(zip: ZipFile, path: String): Document? =
        entry(zip, path, MAX_PAGE)?.let { Jsoup.parse(TextDecoding.decode(it), "", Parser.xmlParser()) }

    private fun metadata(opf: Document): BookMetadata {
        fun values(name: String) = opf.all("metadata").firstOrNull()?.children()
            ?.filter { it.localName() == name }?.mapNotNull { it.text().trim().ifBlank { null } }.orEmpty()

        val metas = opf.all("meta")
        fun meta(name: String) = metas.firstOrNull { it.attr("name") == name }?.attr("content")?.ifBlank { null }
        val collection = metas.firstOrNull { it.attr("property") == "belongs-to-collection" }
        return BookMetadata(
            title = values("title").firstOrNull(),
            // Викитека иногда пишет роль прямо в имя: «автор Александр Сергеевич Пушкин».
            authors = values("creator").map { it.replaceFirst(CREATOR_ROLE, "") },
            language = values("language").firstOrNull(),
            description = values("description").firstOrNull()?.let { Jsoup.parse(it).text() },
            series = meta("calibre:series") ?: collection?.text()?.trim()?.ifBlank { null },
            seriesNumber = meta("calibre:series_index"),
            genres = values("subject"),
        )
    }

    private fun coverPath(opf: Document, manifest: Map<String, Item>, images: Map<String, BookImage>): String? {
        val declared = manifest.values.firstOrNull { "cover-image" in it.properties }?.path
            ?: opf.all("meta").firstOrNull { it.attr("name") == "cover" }?.attr("content")?.let { manifest[it]?.path }
            ?: manifest.entries.firstOrNull { (id, item) -> item.mediaType.startsWith("image/") && id.contains("cover", true) }?.value?.path
            ?: images.keys.firstOrNull { it.substringAfterLast('/').startsWith("cover", ignoreCase = true) }
        return declared?.takeIf { it in images }
    }

    // --- оглавление ---

    private fun tocMarks(zip: ZipFile, manifest: Map<String, Item>, spine: Element, walker: Walker): List<ChapterMark> {
        val nav = manifest.values.firstOrNull { "nav" in it.properties }
        val fromNav = nav?.let { item -> xml(zip, item.path)?.let { navMarks(it, item.path, walker) } }.orEmpty()
        if (fromNav.isNotEmpty()) return fromNav

        val ncx = manifest[spine.attr("toc")] ?: manifest.values.firstOrNull { it.mediaType == "application/x-dtbncx+xml" }
        return ncx?.let { item -> xml(zip, item.path)?.let { ncxMarks(it, item.path, walker) } }.orEmpty()
    }

    private fun navMarks(doc: Document, path: String, walker: Walker): List<ChapterMark> {
        val navs = doc.all("nav")
        val toc = navs.firstOrNull { "toc" in it.attr("epub:type").split(' ') || it.attr("role") == "doc-toc" }
            ?: navs.firstOrNull() ?: return emptyList()
        val marks = ArrayList<ChapterMark>()
        fun walk(list: Element, level: Int) {
            for (li in list.children().filter { it.localName() == "li" }) {
                val link = li.children().firstOrNull { it.localName() == "a" }
                if (link != null) mark(link.text(), link.attr("href"), path, level, walker)?.let(marks::add)
                li.children().filter { it.localName() == "ol" || it.localName() == "ul" }.forEach { walk(it, level + 1) }
            }
        }
        toc.children().filter { it.localName() == "ol" || it.localName() == "ul" }.forEach { walk(it, 0) }
        return marks
    }

    private fun ncxMarks(doc: Document, path: String, walker: Walker): List<ChapterMark> {
        val marks = ArrayList<ChapterMark>()
        fun walk(point: Element, level: Int) {
            val label = point.children().firstOrNull { it.localName() == "navlabel" }?.text().orEmpty()
            val src = point.children().firstOrNull { it.localName() == "content" }?.attr("src").orEmpty()
            mark(label, src, path, level, walker)?.let(marks::add)
            point.children().filter { it.localName() == "navpoint" }.forEach { walk(it, level + 1) }
        }
        doc.all("navmap").firstOrNull()?.children()?.filter { it.localName() == "navpoint" }?.forEach { walk(it, 0) }
        return marks
    }

    private fun mark(title: String, href: String, from: String, level: Int, walker: Walker): ChapterMark? {
        if (href.isBlank() || title.isBlank()) return null
        val block = walker.anchor(resolve(from.substringBeforeLast('/', ""), href, from)) ?: return null
        return ChapterMark(block, title.trim(), level.coerceAtMost(4))
    }

    // --- страницы ---

    private class Walker(private val imagePaths: Set<String>) {
        val blocks = ArrayList<RawBlock>()
        val notes = LinkedHashMap<String, List<Block>>()
        private val anchors = HashMap<String, Int>()
        private val removed = HashSet<String>()
        private val builder = RichTextBuilder()
        private var path = ""
        private var pendingRole = ParagraphRole.BODY

        /** Адрес вида `путь` или `путь#якорь` → номер блока. Неизвестный якорь ведёт в начало страницы. */
        fun anchor(href: String): Int? =
            if (href in removed) null else (anchors[href] ?: anchors[href.substringBefore('#')])?.takeIf { it < blocks.size }

        fun page(path: String, doc: Document) {
            this.path = path
            anchors.putIfAbsent(path, blocks.size)
            val body = doc.all("body").firstOrNull() ?: return
            children(body, ParagraphRole.BODY)
            flush()
        }

        /** Ссылка на собранную сноску становится сноской; прочие остаются переходами по якорю. */
        fun resolveNoteLinks(block: RawBlock): RawBlock {
            fun text(t: RawText) = if (t.links.isEmpty()) {
                t
            } else {
                t.copy(
                    links = t.links.map { link ->
                        if (link.href in notes) link.copy(href = ChapterAssembler.NOTE_PREFIX + link.href) else link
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

        private fun flush() {
            builder.take()?.let { blocks += RawBlock.Paragraph(it, pendingRole) }
        }

        private fun children(element: Element, role: ParagraphRole) {
            for (node in element.childNodes()) node(node, role)
        }

        private fun node(node: Node, role: ParagraphRole) {
            if (node is TextNode) {
                pendingRole = role
                builder.append(node.wholeText)
                return
            }
            if (node !is Element) return
            val tag = node.localName()
            if (tag in SKIPPED || node.hasAttr("hidden")) return
            val id = node.attr("id")
            // Служебные шапка и лицензия Project Gutenberg — не часть книги (из TXT они вырезаются так же).
            // Пункты оглавления, ведущие внутрь них, пропадают вместе с ними.
            if (id == "pg-header" || id == "pg-footer" || node.hasClass("pg-boilerplate")) {
                node.getAllElements().forEach { if (it.id().isNotBlank()) removed.add("$path#${it.id()}") }
                return
            }
            val types = node.attr("epub:type").split(' ')
            val itemRole = node.attr("role")

            // Примечание уходит в отдельный список и открывается по ссылке, а не читается в потоке.
            if (id.isNotBlank() && (types.any { it in NOTE_TYPES } || itemRole == "doc-footnote" || itemRole == "doc-endnote")) {
                flush()
                note(node, id)
                return
            }

            val block = tag in BLOCK_TAGS
            if (block) flush()
            if (id.isNotBlank()) anchors.putIfAbsent("$path#$id", blocks.size)

            val nextRole = when {
                "epigraph" in types -> ParagraphRole.EPIGRAPH
                "z3998:poem" in types || "z3998:verse" in types || "z3998:song" in types || node.hasClass("poem") -> ParagraphRole.VERSE
                tag == "blockquote" -> ParagraphRole.CITE
                tag == "pre" -> ParagraphRole.PREFORMATTED
                else -> role
            }
            when (tag) {
                "h1", "h2", "h3", "h4", "h5", "h6" -> {
                    children(node, nextRole)
                    builder.take()?.let { blocks += RawBlock.Heading(it, tag[1].digitToInt()) }
                }
                "br" -> builder.newLine()
                "hr" -> blocks += RawBlock.Break
                "img", "image" -> imageBlock(node)
                "table" -> table(node)
                "pre" -> {
                    builder.preserve = true
                    children(node, nextRole)
                    pendingRole = nextRole
                    flush()
                    builder.preserve = false
                }
                "a" -> {
                    val href = node.attr("href")
                    val target = when {
                        href.isBlank() -> null
                        "://" in href || href.startsWith("mailto:") -> href
                        else -> resolve(path.substringBeforeLast('/', ""), href, path)
                    }
                    if (target != null) builder.openLink(target)
                    children(node, nextRole)
                    if (target != null) builder.closeLink()
                }
                else -> {
                    val style = STYLES[tag]
                    style?.let(builder::open)
                    children(node, nextRole)
                    style?.let(builder::close)
                    if (block) {
                        pendingRole = nextRole
                        flush()
                    }
                }
            }
        }

        private fun note(element: Element, id: String) {
            val from = blocks.size
            children(element, ParagraphRole.BODY)
            flush()
            val own = blocks.subList(from, blocks.size)
            notes["$path#$id"] = own.map { block -> block.toBlock { null } }
            own.clear()
        }

        private fun imageBlock(element: Element) {
            val src = element.attr("src").ifBlank {
                element.attributes().firstOrNull { it.key.substringAfter(':') == "href" }?.value.orEmpty()
            }
            if (src.isBlank() || "://" in src || src.startsWith("data:")) return
            val target = resolve(path.substringBeforeLast('/', ""), src)
            if (target !in imagePaths) return
            flush()
            blocks += RawBlock.Image(target, element.attr("alt").ifBlank { null })
        }

        private fun table(element: Element) {
            val rows = element.all("tr").map { row ->
                row.children().filter { it.localName() == "td" || it.localName() == "th" }.map { cell ->
                    val own = RichTextBuilder()
                    own.append(cell.wholeText())
                    own.take() ?: RawText("")
                }
            }.filter { row -> row.any { it.text.isNotEmpty() } }
            if (rows.isNotEmpty()) blocks += RawBlock.Table(rows)
        }

        private companion object {
            val SKIPPED = setOf("script", "style", "head", "template", "rp", "rt")
            val NOTE_TYPES = setOf("footnote", "endnote", "rearnote", "note")
            val BLOCK_TAGS = setOf(
                "p", "div", "section", "article", "aside", "blockquote", "body", "nav", "header", "footer", "main",
                "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "li", "dl", "dt", "dd", "figure", "figcaption",
                "table", "pre", "hr", "address", "center",
            )
            val STYLES = mapOf(
                "em" to SpanStyle.ITALIC, "i" to SpanStyle.ITALIC, "cite" to SpanStyle.ITALIC,
                "b" to SpanStyle.BOLD, "strong" to SpanStyle.BOLD,
                "u" to SpanStyle.UNDERLINE, "s" to SpanStyle.STRIKE, "del" to SpanStyle.STRIKE, "strike" to SpanStyle.STRIKE,
                "sup" to SpanStyle.SUPERSCRIPT, "sub" to SpanStyle.SUBSCRIPT, "code" to SpanStyle.CODE, "tt" to SpanStyle.CODE,
            )
        }
    }

    private fun Element.localName(): String = tagName().substringAfter(':').lowercase()

    /** Все потомки с локальным именем [name], с любым префиксом пространства имён. */
    private fun Element.all(name: String): List<Element> = allElements.filter { it !== this && it.localName() == name }

    /** Путь внутри архива: от папки [base], с разбором `..` и %-кодирования. Якорь сохраняется. */
    private fun resolve(base: String, href: String, self: String = ""): String {
        val path = href.substringBefore('#')
        val fragment = href.substringAfter('#', "")
        val joined = when {
            path.isEmpty() -> self
            base.isEmpty() -> percentDecode(path)
            else -> "$base/${percentDecode(path)}"
        }
        val parts = ArrayList<String>()
        for (part in joined.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> parts.removeLastOrNull()
                else -> parts += part
            }
        }
        val result = parts.joinToString("/")
        return if (fragment.isEmpty()) result else "$result#$fragment"
    }

    private fun percentDecode(value: String): String =
        if ('%' !in value) value else runCatching { java.net.URLDecoder.decode(value.replace("+", "%2B"), "UTF-8") }.getOrDefault(value)
}
