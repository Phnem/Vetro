package com.example.myapplication.reader.parse

import com.example.myapplication.reader.model.BookFormat
import java.io.File
import java.util.zip.ZipFile

/** Что за файл на самом деле — по содержимому, а не по имени: сервер может отдать страницу вместо книги. */
object FormatSniffer {
    private const val HEAD = 1024

    /** null — это не книга (в том числе HTML-страница с ошибкой). */
    fun sniff(file: File): BookFormat? {
        val head = ByteArray(HEAD)
        val n = file.inputStream().use { input ->
            var total = 0
            while (total < head.size) {
                val read = input.read(head, total, head.size - total)
                if (read < 0) break
                total += read
            }
            total
        }
        if (n == 0) return null
        if (n >= 5 && String(head, 0, 5, Charsets.ISO_8859_1) == "%PDF-") return BookFormat.PDF
        if (n >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() && head[2] == 3.toByte()) return sniffZip(file)

        // Голова обрезана по байтам, а не по символам: ищем только ASCII-признаки.
        val ascii = String(head, 0, n, Charsets.ISO_8859_1)
        val utf16 = (head[0] == 0xFF.toByte() && head[1] == 0xFE.toByte()) || (head[0] == 0xFE.toByte() && head[1] == 0xFF.toByte())
        val probe = if (utf16) TextDecoding.decode(head.copyOf(n)) else ascii
        if (probe.contains("<FictionBook")) return BookFormat.FB2
        val lower = probe.trimStart('ï', '»', '¿', '﻿', ' ', '\n', '\r', '\t').take(512).lowercase()
        if (lower.startsWith("<!doctype html") || lower.startsWith("<?xml") || "<html" in lower) return null
        if (!utf16 && head.take(n).any { it == 0.toByte() }) return null
        return BookFormat.TXT
    }

    private fun sniffZip(file: File): BookFormat? = runCatching {
        ZipFile(file).use { zip ->
            when {
                zip.getEntry("META-INF/container.xml") != null -> BookFormat.EPUB
                zip.entries().asSequence().any { it.name.endsWith(".fb2", ignoreCase = true) } -> BookFormat.FB2
                else -> null
            }
        }
    }.getOrNull()
}
