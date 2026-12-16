package com.example.myapplication.reader.parse

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** Кодировка текстовой книги: BOM → объявление XML → проверка UTF-8 → однобайтовые по частотам букв. */
internal object TextDecoding {
    private val XML_ENCODING = Regex("""<\?xml[^>]*encoding\s*=\s*["']([A-Za-z0-9._:-]+)["']""")

    fun decode(bytes: ByteArray): String {
        bom(bytes)?.let { (charset, skip) -> return String(bytes, skip, bytes.size - skip, charset) }

        val head = String(bytes, 0, minOf(bytes.size, 256), Charsets.ISO_8859_1)
        XML_ENCODING.find(head)?.groupValues?.get(1)?.let { name ->
            val declared = runCatching { Charset.forName(name) }.getOrNull()
            // Объявленному UTF-8 не верим вслепую: встречаются файлы cp1251 с таким заголовком.
            if (declared != null && (declared != Charsets.UTF_8 || isUtf8(bytes))) return String(bytes, declared)
        }
        if (isUtf8(bytes)) return String(bytes, Charsets.UTF_8)
        return String(bytes, guessSingleByte(bytes))
    }

    private fun bom(b: ByteArray): Pair<Charset, Int>? = when {
        b.size >= 3 && b[0] == 0xEF.toByte() && b[1] == 0xBB.toByte() && b[2] == 0xBF.toByte() -> Charsets.UTF_8 to 3
        b.size >= 2 && b[0] == 0xFF.toByte() && b[1] == 0xFE.toByte() -> Charsets.UTF_16LE to 2
        b.size >= 2 && b[0] == 0xFE.toByte() && b[1] == 0xFF.toByte() -> Charsets.UTF_16BE to 2
        else -> null
    }

    private fun isUtf8(bytes: ByteArray): Boolean = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
        true
    } catch (_: CharacterCodingException) {
        false
    }

    /**
     * windows-1251, KOI8-R или windows-1252. В русском тексте строчные буквы во много раз чаще прописных:
     * в cp1251 они лежат в 0xE0–0xFF, в KOI8-R — в 0xC0–0xDF. В западном тексте байтов ≥ 0x80 мало.
     */
    private fun guessSingleByte(bytes: ByteArray): Charset {
        var high = 0
        var cp1251Lower = 0
        var koi8Lower = 0
        var latin = 0
        for (i in 0 until minOf(bytes.size, 64 * 1024)) {
            val b = bytes[i].toInt() and 0xFF
            if (b >= 0x80) high++
            if (b >= 0xE0) cp1251Lower++ else if (b >= 0xC0) koi8Lower++
            if (b in 'a'.code..'z'.code || b in 'A'.code..'Z'.code) latin++
        }
        if (high * 4 < latin) return Charset.forName("windows-1252")
        return Charset.forName(if (koi8Lower > cp1251Lower) "KOI8-R" else "windows-1251")
    }
}
