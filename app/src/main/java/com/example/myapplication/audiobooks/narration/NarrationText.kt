package com.example.myapplication.audiobooks.narration

import com.example.myapplication.reader.model.Block
import com.example.myapplication.reader.model.BookDocument
import com.example.myapplication.reader.model.RichText
import com.example.myapplication.reader.model.SpanStyle
import kotlinx.serialization.Serializable

/** Языки, на которых озвучиваем. */
enum class NarrationLanguage { RU, EN }

/** Глава, нарезанная на куски по размеру одного запроса к синтезу. */
@Serializable
data class NarrationChapter(val title: String, val chunks: List<String>) {
    val chars: Int get() = chunks.sumOf { it.length }
}

/** Текст книги → то, что можно отдавать синтезу: проверка языка, чистка, нарезка. */
object NarrationText {

    /** Русский или английский; любой другой язык (и слишком короткий текст) — null. */
    fun detectLanguage(sample: String): NarrationLanguage? {
        var cyrillic = 0
        var latin = 0
        var accented = 0
        var foreignCyrillic = 0
        var russianMarkers = 0
        for (raw in sample) {
            val c = raw.lowercaseChar()
            when {
                c in 'а'..'я' || c == 'ё' -> {
                    cyrillic++
                    if (c == 'ы' || c == 'э') russianMarkers++
                }
                c in FOREIGN_CYRILLIC -> {
                    cyrillic++
                    foreignCyrillic++
                }
                c in 'a'..'z' -> latin++
                c.isLetter() && c.code in 0x00C0..0x024F -> {
                    latin++
                    accented++
                }
                c.isLetter() -> latin++
            }
        }
        val letters = cyrillic + latin
        if (letters < MIN_LETTERS) return null
        return if (cyrillic > latin) {
            // Украинский, белорусский, сербский выдают свои буквы; болгарский — почти полное отсутствие «ы» и «э».
            val russian = foreignCyrillic < cyrillic * 0.005 && russianMarkers > cyrillic * 0.008
            if (russian) NarrationLanguage.RU else null
        } else {
            // Испанский, французский, немецкий отсеиваются по служебным словам.
            val words = sample.lowercase().split(NON_WORD).filter { it.isNotEmpty() }
            val english = words.count { it in ENGLISH_WORDS }
            if (accented < latin * 0.02 && english >= words.size * 0.10) NarrationLanguage.EN else null
        }
    }

    /** Кусок из середины книги: титульные листы и выходные данные для языка не показательны. */
    fun sample(chapters: List<NarrationChapter>, limit: Int = 6_000): String {
        val chunks = chapters.flatMap { it.chunks }
        if (chunks.isEmpty()) return ""
        val start = chunks.size / 3
        val out = StringBuilder()
        for (i in chunks.indices) {
            if (out.length >= limit) break
            out.append(chunks[(start + i) % chunks.size]).append(' ')
        }
        return out.toString().take(limit)
    }

    /**
     * Главы документа, нарезанные по [maxChars]. Пустые главы выпадают; если глав больше [maxChapters]
     * (плеер держит не больше 200 файлов), соседние склеиваются.
     */
    fun chapters(
        document: BookDocument.Reflow,
        maxChars: Int,
        maxChapters: Int = MAX_CHAPTERS,
        fallbackTitle: (Int) -> String,
    ): List<NarrationChapter> {
        val titled = ArrayList<Pair<String?, List<String>>>()
        for (chapter in document.chapters) {
            val paragraphs = chapter.blocks.flatMap(::paragraphs).filter { line -> line.any(Char::isLetterOrDigit) }
            if (paragraphs.isNotEmpty()) titled += chapter.title to paragraphs
        }
        if (titled.isEmpty()) return emptyList()
        val perGroup = (titled.size + maxChapters - 1) / maxChapters
        return titled.chunked(perGroup).mapIndexed { index, group ->
            NarrationChapter(
                title = group.first().first?.trim()?.takeIf { it.isNotEmpty() } ?: fallbackTitle(index + 1),
                chunks = split(group.flatMap { it.second }, maxChars),
            )
        }
    }

    private fun paragraphs(block: Block): List<String> = when (block) {
        is Block.Paragraph -> listOf(clean(block.content))
        is Block.Heading -> listOf(clean(block.content))
        is Block.Table -> block.rows.map { row -> row.joinToString(". ") { clean(it) } }
        is Block.Image, Block.Break -> emptyList()
    }

    /** Текст без номеров сносок и мягких переносов: вслух они не читаются. */
    fun clean(text: RichText): String {
        val out = StringBuilder(text.text)
        text.spans
            .filter { it.style == SpanStyle.SUPERSCRIPT && it.start >= 0 && it.end <= text.text.length && it.start < it.end }
            .filter { span -> text.text.substring(span.start, span.end).none { it.isLetter() } }
            .sortedByDescending { it.start }
            .forEach { out.delete(it.start, it.end.coerceAtMost(out.length)) }
        return out.toString()
            .replace("\u00AD", "")
            .replace(FOOTNOTE, "")
            .replace(SPACES, " ")
            .trim()
    }

    /** Склеивает абзацы в куски не длиннее [maxChars]; длинные абзацы режутся по предложениям. */
    fun split(paragraphs: List<String>, maxChars: Int): List<String> {
        require(maxChars > 0)
        val chunks = ArrayList<String>()
        val current = StringBuilder()
        fun flush() {
            if (current.isNotEmpty()) {
                chunks += current.toString()
                current.setLength(0)
            }
        }
        fun add(piece: String, separator: String) {
            if (current.isNotEmpty() && current.length + separator.length + piece.length > maxChars) flush()
            if (current.isNotEmpty()) current.append(separator)
            current.append(piece)
        }
        for (paragraph in paragraphs) {
            if (paragraph.length <= maxChars) {
                add(paragraph, "\n")
                continue
            }
            var separator = "\n"
            for (sentence in paragraph.split(SENTENCE_END)) {
                var rest = sentence
                while (rest.length > maxChars) {
                    val window = rest.substring(0, maxChars)
                    val cut = window.lastIndexOfAny(charArrayOf(',', ';', ':')).takeIf { it > maxChars / 2 }?.plus(1)
                        ?: window.lastIndexOf(' ').takeIf { it > 0 }
                        ?: maxChars
                    add(rest.substring(0, cut).trim(), separator)
                    separator = " "
                    rest = rest.substring(cut).trim()
                }
                if (rest.isNotEmpty()) add(rest, separator)
                separator = " "
            }
        }
        flush()
        return chunks
    }

    const val MAX_CHAPTERS = 190
    private const val MIN_LETTERS = 200
    private const val FOREIGN_CYRILLIC = "іїєґўђјљњћџѓќѕ"
    private val NON_WORD = Regex("[^\\p{L}']+")
    private val ENGLISH_WORDS = setOf(
        "the", "and", "of", "to", "was", "with", "had", "you", "said", "that", "his", "her", "they", "what",
        "have", "this", "would", "from", "it", "he", "she",
    )
    // Обе скобки экранированы: ICU на Android не прощает литеральную «}» или «]» без обратной черты.
    private val FOOTNOTE = Regex("\\[\\d{1,4}\\]|\\{\\d{1,4}\\}")
    private val SPACES = Regex("\\s+")
    private val SENTENCE_END = Regex("(?<=[.!?…])\\s+")
}
