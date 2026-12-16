package com.example.myapplication.reader.parse

import com.example.myapplication.reader.model.BookParseException
import java.io.ByteArrayOutputStream
import java.io.InputStream
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Node
import org.jsoup.parser.Parser
import org.jsoup.select.NodeTraversor
import org.jsoup.select.NodeVisitor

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

/**
 * Настоящие книги вложены на десятки уровней. Разборщики обходят дерево рекурсивно, поэтому файл с тысячами вложенных
 * тегов отклоняется здесь: иначе он переполнил бы стек и уронил приложение.
 */
private const val MAX_XML_DEPTH = 256

internal fun parseXml(text: String): Document {
    val document = Jsoup.parse(text, "", Parser.xmlParser())
    // Обход jsoup не рекурсивный, так что саму проверку глубокий файл не уронит.
    NodeTraversor.traverse(
        NodeVisitor { _: Node, depth: Int -> if (depth > MAX_XML_DEPTH) throw BookParseException("Файл книги повреждён") },
        document,
    )
    return document
}
