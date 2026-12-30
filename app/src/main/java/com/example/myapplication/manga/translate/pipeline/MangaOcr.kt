package com.example.myapplication.manga.translate.pipeline

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer
import java.text.Normalizer
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Распознаёт японский текст блока манги моделями PP-OCRv6_manga (Kellenok, Apache-2.0, ONNX, 23 МБ).
 * Детектор находит в вырезке строки, [TextLines] отбрасывает фуригану и ставит их в порядок чтения, а
 * распознаватель читает каждую строку за один проход (CTC), без пословного декодера.
 *
 * Против прежней manga-ocr, доля реплик без единой ошибки: 89% и 79% на вырезках JMangaBench_Read,
 * поровну (95%) на чистой печати OpenMantra, но ошибок в символах там вдвое меньше.
 */
class MangaOcr(
    private val environment: OrtEnvironment,
    private val lineDetector: OrtSession,
    private val recognizer: OrtSession,
    /** Символ по номеру класса; нулевой класс - пустой символ CTC. */
    private val vocabulary: List<String>,
) : AutoCloseable {

    fun recognize(block: RgbImage): String {
        // Белые поля: строку, прижатую к краю вырезки, детектор находит хуже.
        val pad = (min(block.width, block.height) * BORDER_RATIO).toInt()
        val lines = TextLines.inReadingOrder(findLines(block, pad))
        val whole = Box(0f, 0f, block.width.toFloat(), block.height.toFloat())
        val read = lines.ifEmpty { listOf(whole) }.map { readLine(block, it) }
        return normalize(withoutStray(read).joinToString("") { it.text })
    }

    /** Рамки строк в пикселях [block]; из-за полей могут выходить за его край. */
    private fun findLines(block: RgbImage, pad: Int): List<Box> {
        val fullWidth = block.width + 2 * pad
        val fullHeight = block.height + 2 * pad
        val ratio = min(MAX_UPSCALE, DETECTOR_SIDE / max(fullWidth, fullHeight))
        val w = max((fullWidth * ratio / 32f).roundToInt() * 32, 32)
        val h = max((fullHeight * ratio / 32f).roundToInt() * 32, 32)
        val area = Box(-pad.toFloat(), -pad.toFloat(), (block.width + pad).toFloat(), (block.height + pad).toFloat())
        val input = sample(block, area, w, h, rotated = false, scale = DETECTOR_SCALE, shift = DETECTOR_SHIFT)
        val map = run(lineDetector, input, w, h) { tensor -> FloatArray(w * h).also { tensor.floatBuffer.get(it) } }
        val sx = fullWidth.toFloat() / w
        val sy = fullHeight.toFloat() / h
        return TextLines.boxes(map, w, h).map { Box(it.left * sx - pad, it.top * sy - pad, it.right * sx - pad, it.bottom * sy - pad) }
    }

    private fun readLine(block: RgbImage, line: Box): ReadLine {
        val left = floor(line.left)
        val top = floor(line.top)
        val area = Box(left, top, max(left + 1f, ceil(line.right)), max(top + 1f, ceil(line.bottom)))
        // Колонка поворачивается на 90 градусов против часовой: модель читает слева направо.
        val vertical = area.height > area.width
        val longSide = if (vertical) area.height else area.width
        val shortSide = if (vertical) area.width else area.height
        val w = max(MIN_LINE_WIDTH, (LINE_HEIGHT * longSide / shortSide).roundToInt())
        val input = sample(block, area, w, LINE_HEIGHT, rotated = vertical, scale = TEXT_SCALE, shift = TEXT_SHIFT)
        return run(recognizer, input, w, LINE_HEIGHT) { tensor ->
            val shape = tensor.info.shape
            val steps = shape[1].toInt()
            val classes = shape[2].toInt()
            val scores = tensor.floatBuffer
            val row = FloatArray(classes)
            val best = IntArray(steps)
            val probability = FloatArray(steps)
            for (step in 0 until steps) {
                scores.get(row)
                var top1 = 0
                for (c in 1 until classes) if (row[c] > row[top1]) top1 = c
                best[step] = top1
                probability[step] = row[top1]
            }
            decode(best, probability, vocabulary)
        }
    }

    private fun <T> run(session: OrtSession, input: FloatArray, w: Int, h: Int, read: (OnnxTensor) -> T): T =
        OnnxTensor.createTensor(environment, FloatBuffer.wrap(input), longArrayOf(1, 3, h.toLong(), w.toLong())).use { tensor ->
            session.run(mapOf(session.inputNames.first() to tensor)).use { result -> read(result[0] as OnnxTensor) }
        }

    override fun close() {
        lineDetector.close()
        recognizer.close()
    }

    companion object {
        private const val DETECTOR_SIDE = 640f
        private const val MAX_UPSCALE = 3f
        private const val BORDER_RATIO = 0.1f
        private const val LINE_HEIGHT = 48
        private const val MIN_LINE_WIDTH = 16

        // Каналы идут в порядке B, G, R: так модели учили (OpenCV).
        private val DETECTOR_SCALE = floatArrayOf(1 / 255f / 0.229f, 1 / 255f / 0.224f, 1 / 255f / 0.225f)
        private val DETECTOR_SHIFT = floatArrayOf(-0.485f / 0.229f, -0.456f / 0.224f, -0.406f / 0.225f)
        private val TEXT_SCALE = FloatArray(3) { 1 / 127.5f }
        private val TEXT_SHIFT = FloatArray(3) { -1f }

        private const val STRAY_LENGTH = 2
        private const val STRAY_CONFIDENCE = 0.7f

        /** Повторы подряд схлопываются, пустой символ (0) их разделяет. */
        internal fun decode(classes: IntArray, probability: FloatArray, vocabulary: List<String>): ReadLine {
            val text = StringBuilder()
            var sum = 0f
            var count = 0
            for (i in classes.indices) {
                val c = classes[i]
                if (c == 0 || (i > 0 && c == classes[i - 1])) continue
                text.append(vocabulary.getOrElse(c) { "" })
                sum += probability[i]
                count++
            }
            return ReadLine(text.toString(), if (count == 0) 0f else sum / count)
        }

        /**
         * В вырезку со страницы попадают край облака и куски рисунка, и модель видит в них одну-две лишние
         * буквы, но с низкой уверенностью (у настоящего текста она около единицы). Такие строки убираем;
         * если других нет, оставляем что прочиталось.
         */
        internal fun withoutStray(lines: List<ReadLine>): List<ReadLine> =
            lines.filterNot { it.text.length <= STRAY_LENGTH && it.confidence < STRAY_CONFIDENCE }
                .takeIf { kept -> kept.any { it.text.isNotEmpty() } } ?: lines

        /**
         * Вход модели [w] x [h] (плоскости B, G, R) из области [area] картинки билинейной выборкой по
         * четырём точкам, как cv2.resize у автора моделей; яркость 0..255 умножается на [scale] и сдвигается на [shift]. За краем картинки - белое.
         * [rotated]: область поворачивается на 90 градусов против часовой стрелки.
         */
        private fun sample(
            image: RgbImage, area: Box, w: Int, h: Int, rotated: Boolean, scale: FloatArray, shift: FloatArray,
        ): FloatArray {
            val x0 = area.left.toInt()
            val y0 = area.top.toInt()
            val cols = area.width.toInt()
            val rows = area.height.toInt()
            // Размеры области после поворота.
            val srcW = if (rotated) rows else cols
            val srcH = if (rotated) cols else rows
            fun pixel(u: Int, v: Int): Int {
                val x = x0 + if (rotated) cols - 1 - v else u
                val y = y0 + if (rotated) u else v
                return if (x < 0 || y < 0 || x >= image.width || y >= image.height) WHITE else image.pixels[y * image.width + x]
            }
            val plane = w * h
            val out = FloatArray(3 * plane)
            for (oy in 0 until h) {
                val fy = ((oy + 0.5f) * srcH / h - 0.5f).coerceIn(0f, srcH - 1f)
                val v0 = fy.toInt()
                val v1 = min(v0 + 1, srcH - 1)
                val ty = fy - v0
                for (ox in 0 until w) {
                    val fx = ((ox + 0.5f) * srcW / w - 0.5f).coerceIn(0f, srcW - 1f)
                    val u0 = fx.toInt()
                    val u1 = min(u0 + 1, srcW - 1)
                    val tx = fx - u0
                    val a = pixel(u0, v0)
                    val b = pixel(u1, v0)
                    val c = pixel(u0, v1)
                    val d = pixel(u1, v1)
                    for (channel in 0 until 3) {
                        val bits = channel * 8 // 0 - синий
                        val upper = (a shr bits and 0xFF) * (1 - tx) + (b shr bits and 0xFF) * tx
                        val lower = (c shr bits and 0xFF) * (1 - tx) + (d shr bits and 0xFF) * tx
                        out[channel * plane + oy * w + ox] = (upper * (1 - ty) + lower * ty) * scale[channel] + shift[channel]
                    }
                }
            }
            return out
        }

        private const val WHITE = 0xFFFFFF

        /**
         * NFKC приводит полноширинные "！？" и "ＡＢＣ" к обычным, а многоточие - к трём точкам; ряды
         * "・" (так манга рисует паузы) становятся многоточием, лишние пробелы уходят.
         */
        fun normalize(text: String): String =
            Normalizer.normalize(text, Normalizer.Form.NFKC)
                .replace(Regex("[・.]{2,}"), "...")
                .replace(Regex("\\s+"), "")
                .trim()

        /** Файл словаря - по символу в строке; спереди пустой символ CTC, в конце пробел. */
        fun loadVocabulary(lines: List<String>): List<String> =
            listOf("") + lines.map { it.trimEnd('\r', '\n') } + " "
    }
}

/** Прочитанная строка и средняя уверенность модели в её символах (0..1). */
internal class ReadLine(val text: String, val confidence: Float)
