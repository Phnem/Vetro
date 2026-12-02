package com.example.myapplication.media.subtitles.translation

import com.example.myapplication.media.subtitles.whisper.SubtitleCue

/** Реплики Whisper, склеенные в одно предложение: переводчику уходит [text], а не обрубки. */
data class SentenceGroup(val cues: List<SubtitleCue>) {
    val text: String = cues.joinToString(" ") { it.text.trim() }.replace(WHITESPACE, " ").trim()

    private companion object {
        val WHITESPACE = Regex("\\s+")
    }
}

/**
 * Whisper режет речь по паузам и по окну, а не по смыслу: реплика может обрываться на середине фразы.
 * Переводить такие обрубки по одному нельзя — теряется контекст (род, порядок слов, местоимения).
 * [group] собирает реплики в целые предложения, [redistribute] после перевода раскладывает текст
 * обратно по исходным временным окнам, поэтому тайминги субтитров не меняются.
 */
object SentenceMerger {
    const val MAX_CHARS = 320
    const val MAX_GAP_MS = 1_500L
    const val MAX_SPAN_MS = 20_000L

    private val SENTENCE_END = Regex("""[.!?…。！？]["'”’»)\]]*$""")
    private val SOFT_END = Regex("""[,;:、，；：]["'”’»)\]]*$""")
    private val WHITESPACE = Regex("\\s+")

    fun group(
        cues: List<SubtitleCue>,
        maxChars: Int = MAX_CHARS,
        maxGapMs: Long = MAX_GAP_MS,
        maxSpanMs: Long = MAX_SPAN_MS,
    ): List<SentenceGroup> {
        val result = mutableListOf<SentenceGroup>()
        var current = mutableListOf<SubtitleCue>()
        var chars = 0
        for (cue in cues) {
            val text = cue.text.trim()
            if (text.isEmpty()) continue
            if (current.isNotEmpty()) {
                val gap = cue.startMs - current.last().endMs
                val span = cue.endMs - current.first().startMs
                // Длинная пауза или потолок размера закрывают предложение, даже если точки нет.
                if (gap > maxGapMs || span > maxSpanMs || chars + text.length + 1 > maxChars) {
                    result += SentenceGroup(current)
                    current = mutableListOf()
                    chars = 0
                }
            }
            current += cue
            chars += text.length + 1
            if (SENTENCE_END.containsMatchIn(text)) {
                result += SentenceGroup(current)
                current = mutableListOf()
                chars = 0
            }
        }
        if (current.isNotEmpty()) result += SentenceGroup(current)
        return result
    }

    /**
     * Раскладывает [translated] по окнам реплик группы пропорционально длине исходных реплик.
     * Границу двигаем к ближайшей запятой или точке (±2 слова), чтобы не рвать оборот посередине.
     * Реплики без текста отбрасываются; окна остаются исходными.
     */
    fun redistribute(group: SentenceGroup, translated: String): List<SubtitleCue> {
        val text = translated.trim()
        if (text.isEmpty()) return group.cues
        if (group.cues.size == 1) return listOf(group.cues[0].copy(text = text))

        val spaced = text.any { it.isWhitespace() }
        val tokens: List<String> = if (spaced) text.split(WHITESPACE) else text.codePointStrings()
        val glue = if (spaced) " " else ""

        val weights = group.cues.map { it.text.trim().length.coerceAtLeast(1) }
        val total = weights.sum().toDouble()
        val bounds = IntArray(group.cues.size + 1)
        var acc = 0
        for (i in 0 until group.cues.size - 1) {
            acc += weights[i]
            val target = Math.round(tokens.size * acc / total).toInt()
            bounds[i + 1] = snap(tokens, target, bounds[i])
        }
        bounds[group.cues.size] = tokens.size

        val out = mutableListOf<SubtitleCue>()
        for (i in group.cues.indices) {
            val piece = tokens.subList(bounds[i], bounds[i + 1].coerceAtLeast(bounds[i])).joinToString(glue)
            if (piece.isNotBlank()) out += group.cues[i].copy(text = piece)
        }
        return out
    }

    /** Ближайший к [target] конец оборота в пределах двух слов, не раньше [min]. */
    private fun snap(tokens: List<String>, target: Int, min: Int): Int {
        val clamped = target.coerceIn(min, tokens.size)
        for (delta in 0..2) {
            for (candidate in intArrayOf(clamped + delta, clamped - delta)) {
                if (candidate in (min + 1) until tokens.size) {
                    val last = tokens[candidate - 1]
                    if (SOFT_END.containsMatchIn(last) || SENTENCE_END.containsMatchIn(last)) return candidate
                }
            }
        }
        return clamped
    }

    private fun String.codePointStrings(): List<String> {
        val list = ArrayList<String>(length)
        var i = 0
        while (i < length) {
            val cp = codePointAt(i)
            list += String(Character.toChars(cp))
            i += Character.charCount(cp)
        }
        return list
    }
}
