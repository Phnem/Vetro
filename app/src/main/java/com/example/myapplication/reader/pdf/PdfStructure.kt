package com.example.myapplication.reader.pdf

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/** Что известно о PDF без отрисовки: число страниц, название, автор, оглавление. */
data class PdfInfo(val pageCount: Int, val title: String?, val author: String?, val outline: List<PdfOutlineItem>)

data class PdfOutlineItem(val title: String, val level: Int, val page: Int)

/**
 * Минимальное чтение структуры PDF: системный `PdfRenderer` умеет только рисовать страницы и не отдаёт ни оглавления,
 * ни названия. Таблица xref не нужна — объекты находятся сканированием, потоки объектов распаковываются.
 * Зашифрованные и слишком большие файлы дают null: тогда число страниц берётся у рендерера, оглавления нет.
 */
object PdfStructure {
    private const val MAX_BYTES = 32 * 1024 * 1024
    private const val MAX_STREAM = 16 * 1024 * 1024
    // Пределы на весь файл: маленький PDF с множеством сжатых потоков иначе распаковался бы в гигабайты.
    private const val MAX_INFLATED = 32 * 1024 * 1024
    private const val MAX_OBJECTS = 200_000
    private const val MAX_TREE_DEPTH = 64
    private val OBJECT = Regex("""(?<![0-9])(\d{1,10})\s+(\d{1,5})\s+obj\b""")
    private val ENCRYPT = Regex("""/Encrypt\s+\d+\s+\d+\s+R""")
    private val ROOT = Regex("""/Root\s+(\d+)\s+\d+\s+R""")
    private val INFO = Regex("""/Info\s+(\d+)\s+\d+\s+R""")

    fun read(file: File): PdfInfo? {
        if (file.length() > MAX_BYTES) return null
        return runCatching { read(file.readBytes()) }.getOrNull()
    }

    fun read(bytes: ByteArray): PdfInfo? {
        if (bytes.size > MAX_BYTES) return null
        val text = String(bytes, Charsets.ISO_8859_1) // один байт — один символ: позиции совпадают
        if (!text.startsWith("%PDF-") || ENCRYPT.containsMatchIn(text)) return null
        val doc = Document(text)
        doc.scan()

        val catalog = doc.catalog() ?: return null
        val pages = ArrayList<Int>()
        collectPages(doc, catalog["Pages"], pages, HashSet())
        if (pages.isEmpty()) return null

        val info = doc.infoDictionary()
        val outline = ArrayList<PdfOutlineItem>()
        val root = doc.dict(catalog["Outlines"])
        if (root != null) walkOutline(doc, catalog, root["First"], 0, pages, outline, HashSet())
        return PdfInfo(
            pageCount = pages.size,
            title = info?.let { textString(doc.resolve(it["Title"])) },
            author = info?.let { textString(doc.resolve(it["Author"])) },
            outline = outline,
        )
    }

    private fun collectPages(doc: Document, node: Any?, out: MutableList<Int>, seen: MutableSet<Int>, depth: Int = 0) {
        if (depth > MAX_TREE_DEPTH) return
        val number = (node as? Ref)?.number ?: return
        if (!seen.add(number) || out.size > 100_000) return
        val dict = doc.dict(node) ?: return
        val kids = doc.resolve(dict["Kids"]) as? List<*>
        if (kids == null) out.add(number) else kids.forEach { collectPages(doc, it, out, seen, depth + 1) }
    }

    private fun walkOutline(
        doc: Document,
        catalog: Map<String, Any?>,
        first: Any?,
        level: Int,
        pages: List<Int>,
        out: MutableList<PdfOutlineItem>,
        seen: MutableSet<Int>,
    ) {
        var next = first
        while (out.size < 5_000) {
            val ref = next as? Ref ?: return
            if (!seen.add(ref.number)) return
            val item = doc.dict(ref) ?: return
            val title = textString(doc.resolve(item["Title"]))
            val page = destinationPage(doc, catalog, item, pages)
            if (title != null && page >= 0) out.add(PdfOutlineItem(title, level.coerceAtMost(4), page))
            if (level < 8) walkOutline(doc, catalog, item["First"], level + 1, pages, out, seen)
            next = item["Next"]
        }
    }

    private fun destinationPage(doc: Document, catalog: Map<String, Any?>, item: Map<String, Any?>, pages: List<Int>): Int {
        var dest = doc.resolve(item["Dest"])
        if (dest == null) {
            val action = doc.dict(item["A"])
            if (action != null && (action["S"] as? Name)?.value == "GoTo") dest = doc.resolve(action["D"])
        }
        // Именованное назначение: имя или строка → словарь /Dests или дерево /Names.
        val key = (dest as? Name)?.value ?: (dest as? PdfString)?.raw
        if (key != null) {
            dest = doc.resolve(doc.dict(catalog["Dests"])?.get(key))
                ?: findInNameTree(doc, doc.dict(catalog["Names"])?.get("Dests"), key, HashSet())
        }
        if (dest is Map<*, *>) dest = doc.resolve(dest["D"])
        val target = (dest as? List<*>)?.firstOrNull()
        return when (target) {
            is Ref -> pages.indexOf(target.number)
            is Double -> target.toInt().takeIf { it in pages.indices } ?: -1
            else -> -1
        }
    }

    private fun findInNameTree(doc: Document, node: Any?, key: String, seen: MutableSet<Int>, depth: Int = 0): Any? {
        if (depth > MAX_TREE_DEPTH) return null
        if (node is Ref && !seen.add(node.number)) return null
        val dict = doc.dict(node) ?: return null
        val names = doc.resolve(dict["Names"]) as? List<*>
        if (names != null) {
            for (i in 0 until names.size - 1 step 2) {
                if ((doc.resolve(names[i]) as? PdfString)?.raw == key) return doc.resolve(names[i + 1])
            }
        }
        val kids = doc.resolve(dict["Kids"]) as? List<*> ?: return null
        for (kid in kids) {
            val found = findInNameTree(doc, kid, key, seen, depth + 1)
            if (found != null) return found
        }
        return null
    }

    /** Строка PDF: UTF-16BE или UTF-8 с меткой порядка байт, иначе PDFDocEncoding (для заголовков близка к Latin-1). */
    private fun textString(value: Any?): String? {
        val raw = (value as? PdfString)?.raw ?: return null
        val bytes = raw.toByteArray(Charsets.ISO_8859_1)
        val decoded = when {
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() ->
                String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
            else -> raw
        }
        return decoded.replace("\u0000", "").trim().ifBlank { null }
    }

    private class Ref(val number: Int)
    private class Name(val value: String)
    private class PdfString(val raw: String)

    private class Document(private val text: String) {
        private val objects = HashMap<Int, Any?>()
        private var inflatedLeft = MAX_INFLATED

        fun scan() {
            val streams = ArrayList<Pair<Map<String, Any?>, Int>>()
            var from = 0
            while (from < text.length) {
                val match = OBJECT.find(text, from) ?: break
                val parser = Parser(text, match.range.last + 1)
                val value = parser.value(0)
                from = maxOf(parser.position, match.range.last + 1)
                val number = match.groupValues[1].toIntOrNull() ?: continue
                objects[number] = value // позднее определение заменяет раннее: так работают дописанные версии файла
                val dict = asDict(value) ?: continue
                parser.skipSpace()
                if (text.startsWith("stream", parser.position)) {
                    var start = parser.position + 6
                    if (start < text.length && text[start] == '\r') start++
                    if (start < text.length && text[start] == '\n') start++
                    val end = text.indexOf("endstream", start)
                    if (end < 0) break
                    if ((dict["Type"] as? Name)?.value == "ObjStm") streams.add(dict to start)
                    from = end + 9 // внутри потока двоичные данные, объектов там не ищем
                }
            }
            for ((dict, start) in streams) expand(dict, start)
        }

        private fun expand(dict: Map<String, Any?>, start: Int) {
            if ((resolve(dict["Filter"]) as? Name)?.value != "FlateDecode" || dict["DecodeParms"] != null) return
            val count = (resolve(dict["N"]) as? Double)?.toInt() ?: return
            val first = (resolve(dict["First"]) as? Double)?.toInt() ?: return
            val end = text.indexOf("endstream", start)
            if (inflatedLeft <= 0 || objects.size >= MAX_OBJECTS) return
            val data = inflate(text.substring(start, end).toByteArray(Charsets.ISO_8859_1)) ?: return
            inflatedLeft -= data.size
            val body = String(data, Charsets.ISO_8859_1)
            val header = Parser(body, 0)
            repeat(count.coerceIn(0, MAX_OBJECTS)) {
                if (objects.size >= MAX_OBJECTS) return
                val number = (header.value(0) as? Double)?.toInt() ?: return
                val offset = (header.value(0) as? Double)?.toInt() ?: return
                if (number !in objects && first + offset < body.length) objects[number] = Parser(body, first + offset).value(0)
            }
        }

        private fun inflate(data: ByteArray): ByteArray? {
            val inflater = Inflater()
            return try {
                inflater.setInput(data)
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (!inflater.finished() && out.size() < minOf(MAX_STREAM, inflatedLeft)) {
                    val n = inflater.inflate(buffer)
                    if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                    out.write(buffer, 0, n)
                }
                out.toByteArray()
            } catch (_: DataFormatException) {
                null
            } finally {
                inflater.end()
            }
        }

        fun resolve(value: Any?): Any? {
            var current = value
            var hops = 0
            while (current is Ref && hops++ < 16) current = objects[current.number]
            return if (current is Ref) null else current
        }

        @Suppress("UNCHECKED_CAST")
        private fun asDict(value: Any?): Map<String, Any?>? = value as? Map<String, Any?>

        fun dict(value: Any?): Map<String, Any?>? = asDict(resolve(value))

        fun catalog(): Map<String, Any?>? {
            val root = ROOT.findAll(text).lastOrNull()?.groupValues?.get(1)?.toIntOrNull()
            if (root != null) dict(Ref(root))?.let { return it }
            return objects.values.firstNotNullOfOrNull { value ->
                asDict(value)?.takeIf { (it["Type"] as? Name)?.value == "Catalog" }
            }
        }

        fun infoDictionary(): Map<String, Any?>? {
            val number = INFO.findAll(text).lastOrNull()?.groupValues?.get(1)?.toIntOrNull() ?: return null
            return dict(Ref(number))
        }
    }

    /** Разбор одного значения PDF: словарь, массив, строка, имя, число или ссылка `n g R`. */
    private class Parser(private val s: String, var position: Int) {
        fun skipSpace() {
            while (position < s.length) {
                val c = s[position]
                if (c == '%') {
                    while (position < s.length && s[position] != '\n' && s[position] != '\r') position++
                } else if (c == ' ' || c == '\n' || c == '\r' || c == '\t' || c == '\u000C' || c == '\u0000') {
                    position++
                } else {
                    return
                }
            }
        }

        fun value(depth: Int): Any? {
            skipSpace()
            if (position >= s.length || depth > 40) return null
            val c = s[position]
            return when {
                s.startsWith("<<", position) -> dictionary(depth)
                c == '<' -> hexString()
                c == '(' -> literalString()
                c == '[' -> array(depth)
                c == '/' -> name()
                c.isDigit() || c == '-' || c == '+' || c == '.' -> numberOrRef()
                else -> {
                    word()
                    null
                }
            }
        }

        private fun dictionary(depth: Int): Map<String, Any?> {
            position += 2
            val out = LinkedHashMap<String, Any?>()
            while (position < s.length) {
                skipSpace()
                if (position >= s.length) break
                if (s.startsWith(">>", position)) {
                    position += 2
                    break
                }
                if (s[position] != '/') {
                    position++
                    continue
                }
                val key = name().value
                out[key] = value(depth + 1)
            }
            return out
        }

        private fun array(depth: Int): List<Any?> {
            position++
            val out = ArrayList<Any?>()
            while (out.size < 200_000) {
                skipSpace()
                if (position >= s.length) break
                if (s[position] == ']') {
                    position++
                    break
                }
                val before = position
                out.add(value(depth + 1))
                if (position == before) position++
            }
            return out
        }

        private fun name(): Name {
            position++
            val raw = word()
            if ('#' !in raw) return Name(raw)
            return Name(Regex("#([0-9A-Fa-f]{2})").replace(raw) { it.groupValues[1].toInt(16).toChar().toString() })
        }

        private fun word(): String {
            val start = position
            while (position < s.length && s[position] !in " \n\r\t\u000C()<>[]{}/%") position++
            if (position == start) position++
            return s.substring(start.coerceAtMost(s.length), position.coerceAtMost(s.length))
        }

        private fun numberOrRef(): Any? {
            val number = word().toDoubleOrNull() ?: return null
            val save = position
            skipSpace()
            if (position < s.length && s[position].isDigit()) {
                word()
                skipSpace()
                if (position < s.length && s[position] == 'R' && (position + 1 >= s.length || !s[position + 1].isLetterOrDigit())) {
                    position++
                    return Ref(number.toInt())
                }
            }
            position = save
            return number
        }

        private fun hexString(): PdfString {
            position++
            val end = s.indexOf('>', position).let { if (it < 0) s.length else it }
            val digits = s.substring(position, end).filter { it.digitToIntOrNull(16) != null }
            position = (end + 1).coerceAtMost(s.length)
            val out = StringBuilder()
            for (i in digits.indices step 2) {
                val high = digits[i].digitToInt(16)
                val low = if (i + 1 < digits.length) digits[i + 1].digitToInt(16) else 0
                out.append((high * 16 + low).toChar())
            }
            return PdfString(out.toString())
        }

        private fun literalString(): PdfString {
            position++
            var nesting = 1
            val out = StringBuilder()
            while (position < s.length) {
                val c = s[position++]
                if (c == '\\' && position < s.length) {
                    escape(s[position++], out)
                    continue
                }
                if (c == '(') nesting++
                if (c == ')') {
                    nesting--
                    if (nesting == 0) break
                }
                out.append(c)
            }
            return PdfString(out.toString())
        }

        private fun escape(e: Char, out: StringBuilder) {
            when (e) {
                'n' -> out.append('\n')
                'r' -> out.append('\r')
                't' -> out.append('\t')
                'b' -> out.append('\b')
                'f' -> out.append('\u000C')
                '\r' -> if (position < s.length && s[position] == '\n') position++
                '\n' -> Unit
                in '0'..'7' -> {
                    var code = e - '0'
                    var n = 0
                    while (n < 2 && position < s.length && s[position] in '0'..'7') {
                        code = code * 8 + (s[position++] - '0')
                        n++
                    }
                    out.append((code and 0xFF).toChar())
                }
                else -> out.append(e)
            }
        }
    }
}
