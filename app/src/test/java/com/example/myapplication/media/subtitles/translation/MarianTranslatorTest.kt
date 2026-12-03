package com.example.myapplication.media.subtitles.translation

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Настоящий пакет на настоящем ONNX Runtime (JVM). Папка пакета с `reference.json` от HF задаётся переменной
 * окружения `VETRO_TRANSLATE_PACK`; без неё тест пропускается (модели в репозитории не лежат).
 * Пакет собирают `tools/translate_pack/export_marian.py` и `make_reference.py`.
 */
class MarianTranslatorTest {
    private val dir: File? = System.getenv("VETRO_TRANSLATE_PACK")?.let(::File)?.takeIf { File(it, "reference.json").isFile }

    private class Row(val text: String, val prefix: String, val ids: List<Int>, val out: String)

    private fun rows(dir: File): List<Row> =
        Json.parseToJsonElement(File(dir, "reference.json").readText()).jsonArray.map {
            val o = it.jsonObject
            Row(
                o.getValue("text").jsonPrimitive.content,
                o.getValue("prefix").jsonPrimitive.content,
                o.getValue("ids").jsonArray.map { id -> id.jsonPrimitive.int },
                o.getValue("out").jsonPrimitive.content,
            )
        }

    @Test
    fun `tokens match the reference exactly`() {
        val pack = dir
        assumeTrue("нет пакета: задайте VETRO_TRANSLATE_PACK", pack != null)
        val meta = Json { ignoreUnknownKeys = true }.decodeFromString(MarianMeta.serializer(), File(pack, "meta.json").readText())
        val tokenizer = MarianTokenizer.open(pack!!, meta)
        for (row in rows(pack)) {
            val input = if (row.prefix.isEmpty()) row.text else "${row.prefix} ${row.text}"
            assertEquals(row.text, row.ids, tokenizer.encode(input).toList())
        }
    }

    @Test
    fun `translation matches the reference word for word`() {
        val pack = dir
        assumeTrue("нет пакета: задайте VETRO_TRANSLATE_PACK", pack != null)
        MarianTranslator.open(pack!!, threads = 4).use { translator ->
            for (row in rows(pack)) {
                assertEquals(row.text, row.out, translator.translate(row.text, row.prefix))
            }
        }
    }
}
