package com.example.myapplication.manga.translate.pipeline

import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.File

/**
 * Прочитать готовые вырезки или страницы настоящими моделями и записать ответы - для замера точности.
 * Без переменных окружения пропускается:
 *
 *   VETRO_MT_DIR=<папка с моделями>, VETRO_OCR_IN=<файл>, VETRO_OCR_OUT=<куда писать>
 *
 * Вход: число картинок, затем у каждой ключ (UTF), вид (0 - вырезка, 1 - страница), ширина, высота, RGB
 * (всё big-endian). Выход: "ключ TAB рамка TAB текст", у вырезки рамка пустая.
 */
class OcrCropsBenchTest {
    @Test
    fun read_everything() {
        val dir = System.getenv("VETRO_MT_DIR")?.let(::File)
        val input = System.getenv("VETRO_OCR_IN")?.let(::File)
        val output = System.getenv("VETRO_OCR_OUT")?.let(::File)
        assumeTrue("bench files not provided", dir != null && input != null && output != null)
        val opened = PageAnalyzerFactory.open(
            File(dir, "detector.onnx"), File(dir, "ocr-lines.onnx"), File(dir, "ocr-text.onnx"), File(dir, "ocr-dictionary.txt"),
        )
        opened.use {
            DataInputStream(input!!.inputStream().buffered(1 shl 20)).use { data ->
                output!!.bufferedWriter().use { out ->
                    repeat(data.readInt()) {
                        val key = data.readUTF()
                        val page = data.readInt() == 1
                        val w = data.readInt()
                        val h = data.readInt()
                        val rgb = ByteArray(w * h * 3).also(data::readFully)
                        val image = RgbImage(w, h, IntArray(w * h) { i ->
                            (rgb[3 * i].toInt() and 0xFF shl 16) or (rgb[3 * i + 1].toInt() and 0xFF shl 8) or (rgb[3 * i + 2].toInt() and 0xFF)
                        })
                        if (page) {
                            opened.analyzer.analyze(image, rightToLeft = true).regions.forEach { r ->
                                val boxes = r.region.textBoxes.joinToString(";") { b -> "${b.left},${b.top},${b.right},${b.bottom}" }
                                out.appendLine("$key\t$boxes\t${r.source}")
                            }
                        } else {
                            out.appendLine("$key\t\t${opened.ocr.recognize(image)}")
                        }
                    }
                }
            }
        }
    }
}
