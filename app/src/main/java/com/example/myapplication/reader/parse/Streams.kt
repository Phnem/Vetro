package com.example.myapplication.reader.parse

import com.example.myapplication.reader.model.BookParseException
import java.io.ByteArrayOutputStream
import java.io.InputStream

/** Читает поток целиком, но не больше [limit]: архив может распаковываться в гигабайты. */
internal fun InputStream.readLimited(limit: Int): ByteArray {
    val out = ByteArrayOutputStream(16 * 1024)
    val buffer = ByteArray(16 * 1024)
    while (true) {
        val read = read(buffer)
        if (read < 0) break
        if (out.size() + read > limit) throw BookParseException("Файл слишком велик")
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}
