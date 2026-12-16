package com.example.myapplication.reader.ui

/**
 * Разбиение ленты на страницы. Только числа: высоты и нижние края строк, — поэтому проверяется обычными тестами,
 * а измерением текста занимается [Typesetter].
 */
class FlowPiece(
    /** Отступ от предыдущего куска; в начале страницы не ставится. */
    val spaceBefore: Float,
    /** Нижние края строк от верха куска. Неделимый кусок (картинка, заголовок главы) — одна «строка». */
    val lineBottoms: FloatArray,
    /** Выступ над первой строкой (буквица). */
    val extraTop: Float = 0f,
    /** Не оставлять кусок внизу страницы без начала следующего. */
    val keepWithNext: Boolean = false,
)

/** Строки `[fromLine, toLine)` куска [piece] на странице. */
data class PageSlice(val piece: Int, val fromLine: Int, val toLine: Int)

fun paginate(pieces: List<FlowPiece>, pageHeight: Float): List<List<PageSlice>> {
    val pages = mutableListOf<List<PageSlice>>()
    var page = mutableListOf<PageSlice>()
    var y = 0f
    fun flush() {
        if (page.isNotEmpty()) pages += page
        page = mutableListOf()
        y = 0f
    }

    pieces.forEachIndexed { index, piece ->
        val lines = piece.lineBottoms.size
        if (lines == 0) return@forEachIndexed
        val next = pieces.getOrNull(index + 1)
        if (piece.keepWithNext && page.isNotEmpty() && next != null && next.lineBottoms.isNotEmpty()) {
            val need = piece.spaceBefore + piece.extraTop + piece.lineBottoms.last() +
                next.spaceBefore + next.extraTop + next.lineBottoms[minOf(1, next.lineBottoms.lastIndex)]
            if (y + need > pageHeight) flush()
        }
        var from = 0
        while (from < lines) {
            val top = if (from == 0) 0f else piece.lineBottoms[from - 1]
            val lead = if (from == 0 && page.isNotEmpty()) piece.spaceBefore else 0f
            val over = if (from == 0) piece.extraTop else 0f
            val available = pageHeight - y - lead - over
            var to = from
            while (to < lines && piece.lineBottoms[to] - top <= available) to++
            if (to < lines) {
                // Висячие строки: по обе стороны разрыва абзаца — не меньше двух.
                if (lines - to == 1 && to - from > 1) to--
                if (from == 0 && to - from == 1 && page.isNotEmpty()) to = from
            }
            if (to == from) {
                if (page.isNotEmpty()) {
                    flush()
                    continue
                }
                to = from + 1 // не помещается даже на пустой странице
            }
            page.add(PageSlice(index, from, to))
            y += lead + over + piece.lineBottoms[to - 1] - top
            from = to
            if (from < lines) flush()
        }
    }
    flush()
    return pages
}

/**
 * Номера страниц книги по числу страниц в главах. Пока глава не свёрстана, в [counts] стоит оценка.
 */
class PageMap(private val counts: IntArray) {
    private val before = IntArray(counts.size + 1).also { sums ->
        for (i in counts.indices) sums[i + 1] = sums[i] + counts[i].coerceAtLeast(1)
    }

    val total: Int get() = before.last()

    fun global(chapter: Int, page: Int): Int {
        if (counts.isEmpty()) return 0
        val c = chapter.coerceIn(0, counts.lastIndex)
        return before[c] + page.coerceIn(0, counts[c].coerceAtLeast(1) - 1)
    }

    /** Глава и страница в ней по номеру страницы книги. */
    fun locate(global: Int): Pair<Int, Int> {
        if (counts.isEmpty()) return 0 to 0
        val target = global.coerceIn(0, total - 1)
        var chapter = 0
        while (chapter < counts.lastIndex && before[chapter + 1] <= target) chapter++
        return chapter to target - before[chapter]
    }
}
