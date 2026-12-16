package com.example.myapplication.reader.ui

import android.graphics.BitmapFactory
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.example.myapplication.reader.model.Block
import com.example.myapplication.reader.model.BookDocument
import com.example.myapplication.reader.model.BookPosition
import com.example.myapplication.reader.model.Chapter
import com.example.myapplication.reader.model.ParagraphRole
import com.example.myapplication.reader.model.RichText
import com.example.myapplication.reader.model.SpanStyle as BookSpan
import com.example.myapplication.ui.shared.theme.SnProFamily

/** Настройки набора: любая их смена переверстывает книгу. */
data class Typography(
    val fontSize: Int = 17,
    val lineHeight: Float = 1.5f,
    val serif: Boolean = false,
    val justify: Boolean = true,
    val hyphens: Boolean = true,
)

enum class TextKind { BODY, HEADING, EPIGRAPH, CITE, VERSE, SIGNATURE, PREFORMATTED }

/** Кусок ленты книги. [block] — номер блока главы, по нему хранится место чтения. */
sealed interface BookPiece {
    val block: Int

    data class Header(val label: String?, val title: String) : BookPiece {
        override val block: Int get() = 0
    }

    data class Text(override val block: Int, val content: RichText, val kind: TextKind, val raisedCap: Boolean = false) : BookPiece

    data class Picture(override val block: Int, val imageId: String) : BookPiece

    data class Gap(override val block: Int) : BookPiece
}

private val numberedTitle = Regex(
    """^(глава|chapter|часть|part|книга|book)\s+([0-9]+|[ivxlcdm]+)(?![\p{L}\p{N}])[\s.:—–-]*(.*)$""",
    RegexOption.IGNORE_CASE,
)
private val romanOnly = Regex("""^[IVXLC]+\.?$""")

/** «Глава 3. Приезд» → подпись «Глава 3» и название «Приезд»; остальные названия идут одной строкой. */
internal fun chapterHeader(title: String, russian: Boolean): BookPiece.Header {
    val clean = title.trim()
    numberedTitle.find(clean)?.let { match ->
        val (word, number, rest) = match.destructured
        return if (rest.isBlank()) BookPiece.Header(null, clean.trimEnd('.'))
        else BookPiece.Header("$word $number", rest.trim())
    }
    if (romanOnly.matches(clean)) return BookPiece.Header(null, (if (russian) "Глава " else "Chapter ") + clean.trimEnd('.'))
    return BookPiece.Header(null, clean)
}

private fun squash(text: String) = text.filter(Char::isLetterOrDigit).lowercase()

/** Глава → куски ленты: свой заголовок вместо повторяющих его заголовков текста и буквица в первом абзаце. */
internal fun chapterPieces(chapter: Chapter, russian: Boolean): List<BookPiece> {
    val out = mutableListOf<BookPiece>()
    val title = chapter.title?.takeIf { it.isNotBlank() }
    if (title != null) out += chapterHeader(title, russian)
    val wanted = title?.let(::squash).orEmpty()
    var leading = title != null
    var capPending = title != null
    chapter.blocks.forEachIndexed { index, block ->
        if (leading) {
            val repeats = block is Block.Heading && squash(block.content.text).let { it.isEmpty() || wanted.contains(it) || it.contains(wanted) }
            if (repeats || block is Block.Break) return@forEachIndexed
            leading = false
        }
        when (block) {
            is Block.Heading -> out += BookPiece.Text(index, block.content, TextKind.HEADING)
            is Block.Image -> out += BookPiece.Picture(index, block.imageId)
            Block.Break -> out += BookPiece.Gap(index)
            is Block.Table -> block.rows.forEach { row ->
                out += BookPiece.Text(index, RichText(row.joinToString("   ") { it.text }), TextKind.PREFORMATTED)
            }
            is Block.Paragraph -> {
                val text = block.content.text
                if (text.isBlank()) return@forEachIndexed
                val kind = when (block.role) {
                    ParagraphRole.BODY -> TextKind.BODY
                    ParagraphRole.EPIGRAPH -> TextKind.EPIGRAPH
                    ParagraphRole.CITE -> TextKind.CITE
                    ParagraphRole.VERSE -> TextKind.VERSE
                    ParagraphRole.SIGNATURE -> TextKind.SIGNATURE
                    ParagraphRole.PREFORMATTED -> TextKind.PREFORMATTED
                }
                val cap = capPending && kind == TextKind.BODY && text.length > 80 && text.first().isLetter()
                if (kind == TextKind.BODY) capPending = false
                out += BookPiece.Text(index, block.content, kind, cap)
            }
        }
    }
    return out
}

/** Свёрстанная глава: только числа и куски, сами раскладки текста пересоздаются при рисовании. */
class ChapterLayout(
    val chapter: Int,
    val pieces: List<BookPiece>,
    val flow: List<FlowPiece>,
    /** Смещение начала каждой строки куска в тексте блока. */
    private val lineStarts: List<IntArray>,
    pages: List<List<PageSlice>>,
) {
    val pages: List<List<PageSlice>> = pages.ifEmpty { listOf(emptyList()) }

    fun position(piece: Int, line: Int): BookPosition {
        val item = pieces.getOrNull(piece) ?: return BookPosition(chapter)
        val offset = lineStarts[piece].getOrElse(line) { 0 }
        return BookPosition(chapter, item.block, offset)
    }

    fun pagePosition(page: Int): BookPosition =
        pages.getOrNull(page)?.firstOrNull()?.let { position(it.piece, it.fromLine) } ?: BookPosition(chapter)

    /** Страница, на которой лежит место: последняя, начинающаяся не позже него. */
    fun pageOf(position: BookPosition): Int {
        var found = 0
        for (i in pages.indices) {
            if (pagePosition(i) <= position) found = i else break
        }
        return found
    }

    /** Кусок и строка места — для прокрутки ленты. */
    fun lineOf(position: BookPosition): Pair<Int, Int> {
        var found = 0 to 0
        for (i in pieces.indices) {
            for (l in lineStarts[i].indices) {
                if (position(i, l) <= position) found = i to l else return found
            }
        }
        return found
    }
}

/**
 * Набор страницы заданной ширины. Один экземпляр — один поток: фоновой вёрстке и рисованию нужны свои.
 */
class Typesetter(
    private val measurer: TextMeasurer,
    val density: Density,
    val width: Int,
    val pageHeight: Int,
    val typography: Typography,
    private val language: String?,
    private val russian: Boolean,
) {
    private val fontPx = with(density) { typography.fontSize.sp.toPx() }
    private val indentPx = with(density) { 24.dp.roundToPx() }

    val paragraphGap: Float = fontPx * 0.75f
    private val headerGap = with(density) { 6.dp.toPx() }
    private val headerTop = with(density) { 8.dp.toPx() }
    private val headerBottom = with(density) { 22.dp.toPx() }
    private val capOvershoot = fontPx * (CAP_SCALE - 1f) * 0.55f

    fun indent(kind: TextKind): Int = when (kind) {
        TextKind.EPIGRAPH, TextKind.CITE, TextKind.VERSE -> indentPx
        else -> 0
    }

    private val family = if (typography.serif) FontFamily.Serif else SnProFamily
    private val locales = language?.takeIf { it.isNotBlank() }?.let { LocaleList(it) }

    private fun style(kind: TextKind): TextStyle {
        val justified = typography.justify && (kind == TextKind.BODY || kind == TextKind.CITE)
        return TextStyle(
            fontFamily = if (kind == TextKind.PREFORMATTED) FontFamily.Monospace else family,
            fontSize = if (kind == TextKind.HEADING) (typography.fontSize * 1.12f).sp else typography.fontSize.sp,
            lineHeight = typography.lineHeight.em,
            fontWeight = if (kind == TextKind.HEADING) FontWeight.Bold else FontWeight.Normal,
            fontStyle = if (kind == TextKind.EPIGRAPH || kind == TextKind.SIGNATURE) FontStyle.Italic else FontStyle.Normal,
            textAlign = when {
                kind == TextKind.HEADING -> TextAlign.Center
                kind == TextKind.SIGNATURE -> TextAlign.End
                justified -> TextAlign.Justify
                else -> TextAlign.Start
            },
            hyphens = if (typography.hyphens && (kind == TextKind.BODY || kind == TextKind.CITE)) Hyphens.Auto else Hyphens.None,
            lineBreak = LineBreak.Paragraph,
            localeList = locales,
        )
    }

    private fun annotated(piece: BookPiece.Text): AnnotatedString = buildAnnotatedString {
        val text = piece.content.text
        append(text)
        piece.content.spans.forEach { span ->
            val from = span.start.coerceIn(0, text.length)
            val to = span.end.coerceIn(from, text.length)
            if (from == to) return@forEach
            addStyle(
                when (span.style) {
                    BookSpan.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
                    BookSpan.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
                    BookSpan.UNDERLINE -> SpanStyle(textDecoration = TextDecoration.Underline)
                    BookSpan.STRIKE -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                    BookSpan.SUPERSCRIPT -> SpanStyle(fontSize = 0.7.em, baselineShift = BaselineShift.Superscript)
                    BookSpan.SUBSCRIPT -> SpanStyle(fontSize = 0.7.em, baselineShift = BaselineShift.Subscript)
                    BookSpan.CODE -> SpanStyle(fontFamily = FontFamily.Monospace)
                },
                from,
                to,
            )
        }
        if (piece.raisedCap) {
            addStyle(SpanStyle(fontFamily = FontFamily.Serif, fontSize = (typography.fontSize * CAP_SCALE).sp), 0, 1)
        }
    }

    fun text(piece: BookPiece.Text): TextLayoutResult = measurer.measure(
        text = annotated(piece),
        style = style(piece.kind),
        constraints = Constraints.fixedWidth((width - indent(piece.kind)).coerceAtLeast(1)),
    )

    private fun label(text: String): TextLayoutResult = measurer.measure(
        text = AnnotatedString(text),
        style = TextStyle(fontFamily = family, fontSize = 13.sp, textAlign = TextAlign.Center),
        constraints = Constraints.fixedWidth(width.coerceAtLeast(1)),
    )

    private fun title(text: String): TextLayoutResult = measurer.measure(
        text = AnnotatedString(text),
        style = TextStyle(
            fontFamily = family,
            fontSize = (typography.fontSize * 1.3f).sp,
            lineHeight = 1.25.em,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            localeList = locales,
        ),
        constraints = Constraints.fixedWidth(width.coerceAtLeast(1)),
    )

    /** Части заголовка главы сверху вниз с их положением и общая высота. */
    fun header(piece: BookPiece.Header): Pair<List<Pair<TextLayoutResult, Float>>, Float> {
        val parts = mutableListOf<Pair<TextLayoutResult, Float>>()
        var y = headerTop
        piece.label?.let {
            val layout = label(it)
            parts += layout to y
            y += layout.size.height + headerGap
        }
        val layout = title(piece.title)
        parts += layout to y
        y += layout.size.height + headerBottom
        return parts to y
    }

    /** Высота картинки под ширину страницы; 0 — байты не картинка. */
    private fun pictureHeight(document: BookDocument.Reflow, imageId: String): Float {
        val bytes = document.images[imageId]?.bytes() ?: return 0f
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return 0f
        return minOf(width.toFloat() * bounds.outHeight / bounds.outWidth, pageHeight * 0.75f)
    }

    fun chapter(document: BookDocument.Reflow, index: Int): ChapterLayout {
        val pieces = chapterPieces(document.chapters[index], russian)
        val flow = ArrayList<FlowPiece>(pieces.size)
        val starts = ArrayList<IntArray>(pieces.size)
        var previous: BookPiece? = null
        for (piece in pieces) {
            val space = if (previous == null || previous is BookPiece.Header) 0f else paragraphGap
            when (piece) {
                is BookPiece.Header -> {
                    flow += FlowPiece(0f, floatArrayOf(header(piece).second), keepWithNext = true)
                    starts += intArrayOf(0)
                }
                is BookPiece.Text -> {
                    val layout = text(piece)
                    flow += FlowPiece(
                        spaceBefore = space,
                        lineBottoms = FloatArray(layout.lineCount) { layout.getLineBottom(it) },
                        extraTop = if (piece.raisedCap) capOvershoot else 0f,
                        keepWithNext = piece.kind == TextKind.HEADING,
                    )
                    starts += IntArray(layout.lineCount) { layout.getLineStart(it) }
                }
                is BookPiece.Picture -> {
                    val height = pictureHeight(document, piece.imageId)
                    flow += FlowPiece(space, if (height > 0f) floatArrayOf(height) else floatArrayOf())
                    starts += intArrayOf(0)
                }
                is BookPiece.Gap -> {
                    flow += FlowPiece(space, floatArrayOf(paragraphGap))
                    starts += intArrayOf(0)
                }
            }
            previous = piece
        }
        return ChapterLayout(index, pieces, flow, starts, paginate(flow, pageHeight.toFloat()))
    }

    private companion object {
        const val CAP_SCALE = 2.4f
    }
}
