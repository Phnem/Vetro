package com.example.myapplication.reader.parse

import com.example.myapplication.reader.model.LinkTarget
import com.example.myapplication.reader.model.RichText
import com.example.myapplication.reader.model.SpanStyle
import com.example.myapplication.reader.model.TextLink
import com.example.myapplication.reader.model.TextSpan

/** Ссылка до разрешения: адрес из файла, который станет [LinkTarget], когда все блоки и якоря известны. */
internal data class RawLink(val start: Int, val end: Int, val href: String)

internal data class RawText(val text: String, val spans: List<TextSpan> = emptyList(), val links: List<RawLink> = emptyList()) {
    fun resolve(resolver: (String) -> LinkTarget?): RichText =
        RichText(text, spans, links.mapNotNull { link -> resolver(link.href)?.let { TextLink(link.start, link.end, it) } })
}

/**
 * Собирает текст абзаца из кусков разметки: пробельные серии схлопываются в один пробел (кроме `preserve`),
 * стили и ссылки задаются вложенными парами open/close и переживают разрыв абзаца.
 */
internal class RichTextBuilder(var preserve: Boolean = false) {
    private val text = StringBuilder()
    private val spans = ArrayList<TextSpan>()
    private val links = ArrayList<RawLink>()
    private val openStyles = ArrayList<Pair<SpanStyle, Int>>()
    private val openLinks = ArrayList<Pair<String, Int>>()

    fun append(raw: String) {
        for (c in raw) {
            when {
                c == '­' -> Unit // мягкий перенос мешает поиску и восстановлению позиции
                preserve -> if (c != '\r') text.append(c)
                c == ' ' -> text.append(c) // неразрывный пробел — часть набора, не схлопывается
                c.isWhitespace() -> if (text.isNotEmpty() && text.last() != ' ' && text.last() != '\n') text.append(' ')
                else -> text.append(c)
            }
        }
    }

    fun newLine() {
        trimTrailingSpaces()
        if (text.isNotEmpty()) text.append('\n')
    }

    fun open(style: SpanStyle) {
        openStyles += style to text.length
    }

    fun close(style: SpanStyle) {
        val i = openStyles.indexOfLast { it.first == style }
        if (i < 0) return
        val start = openStyles.removeAt(i).second.coerceAtMost(text.length)
        if (text.length > start) spans += TextSpan(start, text.length, style)
    }

    fun openLink(href: String) {
        openLinks += href to text.length
    }

    fun closeLink() {
        val (href, start) = openLinks.removeLastOrNull() ?: return
        if (text.length > start) links += RawLink(start.coerceAtMost(text.length), text.length, href)
    }

    /** Забирает накопленный абзац (null — пустой) и начинает следующий с теми же открытыми стилями. */
    fun take(): RawText? {
        for ((style, start) in openStyles) if (text.length > start) spans += TextSpan(start, text.length, style)
        for ((href, start) in openLinks) if (text.length > start) links += RawLink(start, text.length, href)

        var from = 0
        var to = text.length
        while (from < to && isTrimmable(text[from])) from++
        while (to > from && isTrimmable(text[to - 1])) to--
        val result = if (text.substring(from, to).isBlank()) {
            null
        } else {
            RawText(
                text.substring(from, to),
                spans.mapNotNull { span -> clamp(span.start, span.end, from, to)?.let { (s, e) -> TextSpan(s, e, span.style) } }
                    .sortedWith(compareBy({ it.start }, { it.end }, { it.style })),
                links.mapNotNull { link -> clamp(link.start, link.end, from, to)?.let { (s, e) -> RawLink(s, e, link.href) } }
                    .sortedBy { it.start },
            )
        }
        text.setLength(0)
        spans.clear()
        links.clear()
        for (i in openStyles.indices) openStyles[i] = openStyles[i].first to 0
        for (i in openLinks.indices) openLinks[i] = openLinks[i].first to 0
        return result
    }

    private fun isTrimmable(c: Char) = if (preserve) c == '\n' else c == ' ' || c == '\n' || c == ' '

    private fun trimTrailingSpaces() {
        while (text.isNotEmpty() && text.last() == ' ') text.setLength(text.length - 1)
    }

    private fun clamp(start: Int, end: Int, from: Int, to: Int): Pair<Int, Int>? {
        val s = start.coerceIn(from, to) - from
        val e = end.coerceIn(from, to) - from
        return if (e > s) s to e else null
    }
}
