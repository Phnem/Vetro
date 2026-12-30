package com.example.myapplication.manga.translate.pipeline

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Строки (колонки) текста внутри одной реплики: из карты вероятностей детектора строк в рамки, и из
 * рамок - в порядок чтения. Чистые вычисления, без моделей и без OpenCV.
 */
object TextLines {
    private const val PIXEL_THRESHOLD = 0.15f
    private const val MIN_LINE_SCORE = 0.25f

    /** Детектор обводит строку с запасом внутрь; рамка расширяется обратно на площадь * k / периметр. */
    private const val UNCLIP_RATIO = 1.5f
    private const val MIN_SIDE = 3f

    private const val FURIGANA_WIDTH = 0.62f
    private const val FURIGANA_GAP = 0.6f

    /** Рамки строк в координатах карты [map] размером [width] x [height]. */
    fun boxes(map: FloatArray, width: Int, height: Int): List<Box> {
        val labels = IntArray(width * height)
        val stack = IntArray(width * height)
        val out = ArrayList<Box>()
        var next = 0
        for (seed in map.indices) {
            if (map[seed] <= PIXEL_THRESHOLD || labels[seed] != 0) continue
            next++
            var minX = width
            var maxX = -1
            var minY = height
            var maxY = -1
            var top = 0
            stack[top++] = seed
            labels[seed] = next
            while (top > 0) {
                val p = stack[--top]
                val x = p % width
                val y = p / width
                minX = min(minX, x); maxX = max(maxX, x)
                minY = min(minY, y); maxY = max(maxY, y)
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx
                    val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= width || ny >= height) continue
                    val n = ny * width + nx
                    if (labels[n] == 0 && map[n] > PIXEL_THRESHOLD) {
                        labels[n] = next
                        stack[top++] = n
                    }
                }
            }
            // Обход идёт построчно, поэтому seed - самый верхний левый пиксель пятна: с него и начинаем контур.
            val (area, length) = outline(labels, width, height, seed, next)
            if (area <= 0f || length <= 0f) continue
            if (meanScore(map, labels, width, next, minX, minY, maxX, maxY) < MIN_LINE_SCORE) continue
            val grow = area * UNCLIP_RATIO / length
            val box = Box(minX - grow, minY - grow, maxX + grow, maxY + grow)
            if (min(box.width, box.height) < MIN_SIDE) continue
            out += box.clampTo(width, height)
        }
        return out
    }

    /** Площадь и длина внешнего контура пятна по центрам пикселей (обход соседей по Муру). */
    private fun outline(labels: IntArray, width: Int, height: Int, start: Int, label: Int): Pair<Float, Float> {
        fun inside(x: Int, y: Int) = x in 0 until width && y in 0 until height && labels[y * width + x] == label
        val sx = start % width
        val sy = start / width
        var x = sx
        var y = sy
        var direction = 0
        var firstDirection = -1
        var twiceArea = 0L
        var length = 0.0
        // Каждый пиксель контура проходится не больше восьми раз - это и есть предохранитель от вечного цикла.
        var budget = labels.size * 8L
        while (budget-- > 0) {
            var found = -1
            // Начинаем с соседа, который идёт сразу за тем, откуда пришли.
            for (k in 0 until 8) {
                val d = (direction + 6 + k) % 8
                if (inside(x + DX[d], y + DY[d])) {
                    found = d
                    break
                }
            }
            if (found < 0) return 0f to 0f // одиночный пиксель
            if (x == sx && y == sy) {
                if (firstDirection < 0) firstDirection = found else if (found == firstDirection) break
            }
            val nx = x + DX[found]
            val ny = y + DY[found]
            twiceArea += x.toLong() * ny - nx.toLong() * y
            length += hypot(DX[found].toDouble(), DY[found].toDouble())
            x = nx
            y = ny
            direction = found
        }
        return abs(twiceArea) / 2f to length.toFloat()
    }

    /** Средняя уверенность внутри контура, дырки пятна считаются его частью. */
    private fun meanScore(
        map: FloatArray, labels: IntArray, width: Int, label: Int, minX: Int, minY: Int, maxX: Int, maxY: Int,
    ): Float {
        val w = maxX - minX + 1
        val h = maxY - minY + 1
        val outside = BooleanArray(w * h)
        val stack = IntArray(w * h)
        var top = 0
        fun visit(x: Int, y: Int) {
            val i = y * w + x
            if (outside[i] || labels[(minY + y) * width + minX + x] == label) return
            outside[i] = true
            stack[top++] = i
        }
        for (x in 0 until w) { visit(x, 0); visit(x, h - 1) }
        for (y in 0 until h) { visit(0, y); visit(w - 1, y) }
        while (top > 0) {
            val i = stack[--top]
            val x = i % w
            val y = i / w
            if (x > 0) visit(x - 1, y)
            if (x < w - 1) visit(x + 1, y)
            if (y > 0) visit(x, y - 1)
            if (y < h - 1) visit(x, y + 1)
        }
        var sum = 0.0
        var count = 0
        for (i in outside.indices) {
            if (outside[i]) continue
            sum += map[(minY + i / w) * width + minX + i % w]
            count++
        }
        return if (count == 0) 0f else (sum / count).toFloat()
    }

    /**
     * Порядок чтения строк одной реплики: колонки справа налево, строки сверху вниз. Фуригана (узкая
     * колонка вплотную справа от широкой или строка над ней) пропускается: это чтение иероглифов, а не текст.
     */
    fun inReadingOrder(lines: List<Box>): List<Box> {
        if (lines.isEmpty()) return lines
        val vertical = lines.sumOf { (it.height * it.height).toDouble() } >= lines.sumOf { (it.width * it.width).toDouble() }
        // Горизонтальный набор поворачиваем в вертикальный: верхняя строка становится правой колонкой.
        val columns = lines.map { line ->
            Column(if (vertical) line else Box(-line.bottom, line.left, -line.top, line.right), line)
        }
        val text = columns
            .filter { c -> columns.none { it !== c && isFurigana(c.turned, it.turned) } }
            .sortedByDescending { it.turned.centerX }
        val groups = ArrayList<MutableList<Column>>()
        for (column in text) {
            val same = groups.firstOrNull { group ->
                val other = group.first().turned
                val overlap = min(column.turned.right, other.right) - max(column.turned.left, other.left)
                overlap > 0.5f * min(column.turned.width, other.width)
            }
            if (same != null) same += column else groups += mutableListOf(column)
        }
        return groups.flatMap { group -> group.sortedBy { it.turned.top }.map { it.source } }
    }

    private fun isFurigana(small: Box, main: Box): Boolean {
        if (small.width >= FURIGANA_WIDTH * main.width) return false
        val gap = small.left - main.right
        if (gap <= -0.5f * main.width || gap >= FURIGANA_GAP * main.width) return false
        return min(small.bottom, main.bottom) - max(small.top, main.top) > 0.6f * small.height
    }

    private class Column(val turned: Box, val source: Box)

    // По часовой стрелке на экране, начиная вправо.
    private val DX = intArrayOf(1, 1, 0, -1, -1, -1, 0, 1)
    private val DY = intArrayOf(0, 1, 1, 1, 0, -1, -1, -1)
}
