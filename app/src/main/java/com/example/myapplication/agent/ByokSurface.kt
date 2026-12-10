package com.example.myapplication.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Карточки агента на своём ключе (BYOK): тот же выбор и та же поверхность A2UI, что у серверного агента
 * (`tools/books-api/src/agent.js`: `showTitles`, `showCollection`, `buildSurface`). Поверхность собирает код, а не модель,
 * поэтому компоненты не выдумываются и приложение рисует их тем же рендерером ([AgentSurface]).
 * Разговор здесь в формате OpenAI: у вызова инструмента — `tool_calls[].function`, у результата — `tool_call_id` и `content` (JSON-строка).
 * Чистые функции, проверяются на готовых разговорах.
 */
internal object ByokSurface {
    private const val A2UI_CATALOG = "https://a2ui.org/specification/v0_9/basic_catalog.json"
    private const val MAX_SURFACE_ITEMS = 5
    private const val MAX_COLLECTION_CARDS = 12

    private val catalogId = Regex("^(?:[A-Z]\\d{8}|\\d{9})$")
    private val collectionTools = setOf("search_collection", "get_collection_item", "find_duplicates")
    private val json = Json { ignoreUnknownKeys = true }

    private val kindLabel = mapOf(
        "ru" to mapOf("anime" to "Аниме", "movie" to "Фильм", "tv" to "Сериал", "book" to "Книга"),
        "en" to mapOf("anime" to "Anime", "movie" to "Film", "tv" to "Series", "book" to "Book"),
    )
    private val actionLabel = mapOf(
        "ru" to mapOf("details" to "Подробнее", "add" to "В коллекцию"),
        "en" to mapOf("details" to "Details", "add" to "Add"),
    )
    private val collectionLabel = mapOf(
        "ru" to mapOf("duplicates" to "Возможные дубли", "open" to "Открыть", "keep" to "Оставить эту"),
        "en" to mapOf("duplicates" to "Possible duplicates", "open" to "Open", "keep" to "Keep this one"),
    )
    private val collectionType = mapOf(
        "ru" to mapOf("anime" to "Аниме", "movie" to "Фильм", "tv" to "Сериал", "book" to "Книга", "manga" to "Манга"),
        "en" to mapOf("anime" to "Anime", "movie" to "Film", "tv" to "Series", "book" to "Book", "manga" to "Manga"),
    )
    private val collectionStatus = mapOf(
        "ru" to mapOf("planned" to "В планах", "watching" to "Смотрю", "completed" to "Просмотрено", "dropped" to "Брошено", "on_hold" to "Отложено"),
        "en" to mapOf("planned" to "Planned", "watching" to "Watching", "completed" to "Completed", "dropped" to "Dropped", "on_hold" to "On hold"),
    )

    private fun detailsAsk(lang: String, title: String, id: String) =
        if (lang == "en") "Tell me more about \"$title\" ($id)" else "Расскажи подробнее про «$title» ($id)"

    private fun addAsk(lang: String, title: String, id: String) =
        if (lang == "en") "Add \"$title\" ($id) to my collection" else "Добавь «$title» ($id) в мою коллекцию"

    private fun keepAsk(lang: String, title: String, id: String, mates: List<JsonObject>): String {
        val list = mates.joinToString(", ") { m ->
            val t = clip(m.str("title").orEmpty(), 80).replace(Regex("[\"«»]"), "'")
            if (lang == "en") "\"$t\" (${m.str("id")})" else "«$t» (${m.str("id")})"
        }
        return if (lang == "en") "Merge duplicates: keep \"$title\" ($id) and fold $list into it"
        else "Объедини дубли: оставь «$title» ($id), влей в неё $list"
    }

    // --- общие помощники ---------------------------------------------------------------------------------------------

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    internal fun clip(s: String, n: Int): String = s.filterNot { it.code in 0..8 || it.code == 11 || it.code == 12 || it.code in 14..31 }.take(n)

    private fun el(v: Any?): JsonElement = when (v) {
        null -> JsonPrimitive(null as String?)
        is JsonElement -> v
        is String -> JsonPrimitive(v)
        is Number -> JsonPrimitive(v)
        is Boolean -> JsonPrimitive(v)
        is List<*> -> JsonArray(v.map(::el))
        is Map<*, *> -> JsonObject(v.entries.associate { (k, x) -> k.toString() to el(x) })
        else -> JsonPrimitive(v.toString())
    }

    private fun jo(vararg p: Pair<String, Any?>): JsonObject = JsonObject(p.associate { (k, v) -> k to el(v) })

    /** Сообщения после последнего user-сообщения: это текущий вопрос. */
    private fun turn(messages: List<JsonObject>): List<JsonObject> {
        val at = messages.indexOfLast { it.str("role") == "user" }
        return messages.drop(at + 1)
    }

    /** id вызова → имя инструмента по сообщениям модели этого вопроса: у результата имени может не быть. */
    private fun callNames(messages: List<JsonObject>): Map<String, String> {
        val names = HashMap<String, String>()
        for (m in turn(messages)) {
            for (c in (m["tool_calls"] as? JsonArray).orEmpty()) {
                val call = c as? JsonObject ?: continue
                val id = call.str("id") ?: continue
                ((call["function"] as? JsonObject)?.str("name"))?.let { names[id] = it }
            }
        }
        return names
    }

    private fun parseObject(content: String?): JsonObject? =
        content?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() }

    // --- выбор карточек ----------------------------------------------------------------------------------------------

    /** Тайтлы из результатов каталога этого вопроса в порядке появления: id → запись. */
    internal fun seenItems(messages: List<JsonObject>): LinkedHashMap<String, JsonObject> {
        val items = LinkedHashMap<String, JsonObject>()
        val names = callNames(messages)
        for (m in turn(messages)) {
            val name = m.str("name") ?: names[m.str("tool_call_id")]
            if (m.str("role") != "tool" || (name != "search_catalog" && name != "get_catalog_item")) continue
            val data = parseObject(m.str("content")) ?: continue // результат обрезан по лимиту
            val list = data["items"] as? JsonArray
            val single = list == null
            val rows = list?.mapNotNull { it as? JsonObject } ?: if (data.str("id") != null) listOf(data) else emptyList()
            for (row in rows) {
                val id = row.str("id") ?: continue
                if (!catalogId.matches(id)) continue
                // detailed: карточка целиком (get_catalog_item), кнопка «Подробнее» ей уже не нужна.
                if (single) items[id] = JsonObject((items[id] ?: JsonObject(emptyMap())) + row + ("detailed" to JsonPrimitive(true)))
                else if (id !in items) items[id] = row
            }
        }
        return items
    }

    /** id из последнего вызова [tool] этого вопроса (в заданном порядке) или null, если модель его не звала. */
    internal fun chosenIds(messages: List<JsonObject>, tool: String): List<String>? {
        var ids: List<String>? = null
        for (m in turn(messages)) {
            if (m.str("role") != "assistant") continue
            for (c in (m["tool_calls"] as? JsonArray).orEmpty()) {
                val fn = (c as? JsonObject)?.get("function") as? JsonObject ?: continue
                if (fn.str("name") != tool) continue
                val list = (parseObject(fn.str("arguments"))?.get("ids") as? JsonArray) ?: continue
                ids = list.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }
            }
        }
        return ids
    }

    private fun toolIds(args: JsonObject): List<String> =
        (args["ids"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }

    /** Какие карточки показать: id из show_titles, которые модель видела в результатах каталога этого вопроса. */
    fun showTitles(messages: List<JsonObject>, args: JsonObject): JsonObject {
        val seen = seenItems(messages)
        val ids = toolIds(args)
        val shown = ids.distinct().filter { it in seen }
        val unknown = ids.filter { it !in seen }
        if (shown.isEmpty()) {
            return jo("error" to "unknown_ids", "detail" to "None of these ids came from search_catalog or get_catalog_item in this question. Use ids from the results.")
        }
        return if (unknown.isEmpty()) jo("shown" to shown) else jo("shown" to shown, "unknown" to unknown)
    }

    private class Seen(val entries: LinkedHashMap<String, JsonObject>, val groups: List<List<String>>)

    private fun validEntry(e: JsonObject): Boolean {
        val id = e.str("id")
        return id != null && id.isNotEmpty() && id.length <= 128 && e.str("title") != null
    }

    /** Записи коллекции из результатов инструментов телефона в этом вопросе: id → запись и группы дублей (списки id). */
    private fun seenCollection(messages: List<JsonObject>): Seen {
        val entries = LinkedHashMap<String, JsonObject>()
        val groups = mutableListOf<List<String>>()
        val names = callNames(messages)
        for (m in turn(messages)) {
            if (m.str("role") != "tool") continue
            val name = m.str("name") ?: names[m.str("tool_call_id")]
            if (name !in collectionTools) continue
            val data = parseObject(m.str("content")) ?: continue
            val groupList = data["groups"] as? JsonArray
            val itemList = data["items"] as? JsonArray
            when {
                groupList != null -> for (g in groupList) {
                    val ids = mutableListOf<String>()
                    for (e in (g as? JsonArray).orEmpty()) {
                        val row = e as? JsonObject ?: continue
                        if (validEntry(row)) {
                            entries[row.str("id")!!] = row
                            ids += row.str("id")!!
                        }
                    }
                    if (ids.size > 1) groups += ids
                }
                itemList != null -> for (e in itemList) (e as? JsonObject)?.takeIf(::validEntry)?.let { entries[it.str("id")!!] = it }
                validEntry(data) -> entries[data.str("id")!!] = data
            }
        }
        return Seen(entries, groups)
    }

    /** Какие записи коллекции показать: id из show_collection, которые модель видела в этом вопросе. */
    fun showCollection(messages: List<JsonObject>, args: JsonObject): JsonObject {
        val entries = seenCollection(messages).entries
        val ids = toolIds(args)
        val shown = ids.distinct().filter { it in entries }
        val unknown = ids.filter { it !in entries }
        if (shown.isEmpty()) {
            return jo("error" to "unknown_ids", "detail" to "None of these ids came from the collection tools in this question. Use ids from the results.")
        }
        return if (unknown.isEmpty()) jo("shown" to shown) else jo("shown" to shown, "unknown" to unknown)
    }

    private class CollectionCard(val entry: JsonObject, val group: Int, val mates: List<JsonObject>)

    /** Карточки коллекции: выбор модели в её порядке, а без выбора — группы дублей из find_duplicates как есть. */
    private fun collectionCards(messages: List<JsonObject>): List<CollectionCard> {
        val seen = seenCollection(messages)
        val entries = seen.entries
        val groupOf = HashMap<String, Int>()
        seen.groups.forEachIndexed { i, g -> g.forEach { groupOf[it] = i } }
        val chosen = (chosenIds(messages, "show_collection") ?: emptyList()).distinct().filter { it in entries }
        val ids = chosen.ifEmpty { seen.groups.flatten() }.take(MAX_COLLECTION_CARDS)
        val cards = ids.map { it to (groupOf[it] ?: -1) }
        val size = HashMap<Int, Int>()
        cards.forEach { (_, g) -> if (g >= 0) size[g] = (size[g] ?: 0) + 1 }
        return cards.map { (id, g) ->
            val mates = if (g >= 0 && (size[g] ?: 0) > 1) {
                cards.filter { it.second == g && it.first != id }.map { entries.getValue(it.first) }
            } else {
                emptyList()
            }
            CollectionCard(entries.getValue(id), g, mates)
        }
    }

    // --- язык ответа -------------------------------------------------------------------------------------------------

    /**
     * Язык текста по письму: "ru", "en" или null (букв нет либо другое письмо). Названия в кавычках не считаются:
     * «Нашёл "One Piece"» остаётся русским.
     */
    fun replyLanguage(text: String?): String? {
        val plain = (text ?: "").take(3000).replace(Regex("«[^»]*»|\"[^\"]*\"|“[^”]*”"), " ")
        fun count(re: Regex) = re.findAll(plain).count()
        val cyr = count(Regex("\\p{IsCyrillic}{2,}"))
        val lat = count(Regex("\\p{IsLatin}{2,}"))
        val known = count(Regex("[\\p{IsCyrillic}\\p{IsLatin}]"))
        val foreign = count(Regex("\\p{L}")) - known
        if (cyr == 0 && lat == 0) return null
        if (foreign > known) return null
        return if (cyr >= lat) "ru" else "en"
    }

    // --- поверхность A2UI --------------------------------------------------------------------------------------------

    /**
     * Карточки тайтлов и записей коллекции из результатов этого вопроса в формате A2UI v0.9. Нет результатов — null.
     * [origin] — адрес Worker (обложки каталога: `$origin/covers/...`).
     */
    fun build(messages: List<JsonObject>, origin: String, lang: String, surfaceId: String): JsonObject? {
        val seen = seenItems(messages)
        val chosen = (chosenIds(messages, "show_titles") ?: emptyList()).distinct().mapNotNull { seen[it] }
        val items = chosen.ifEmpty { seen.values.toList() }.take(MAX_SURFACE_ITEMS)
        val cards = collectionCards(messages)
        if (items.isEmpty() && cards.isEmpty()) return null
        val lg = if (lang == "en") "en" else "ru"
        val components = mutableListOf<JsonObject>()
        val rootChildren = mutableListOf<String>()
        components += jo("id" to "root", "component" to "Column", "children" to emptyList<String>())
        for ((n, item) in items.withIndex()) {
            rootChildren += "card$n"
            val title = (if (lg == "en") listOf("en", "romaji", "ru", "original") else listOf("ru", "en", "romaji", "original"))
                .firstNotNullOfOrNull { k -> item.str(k)?.takeIf(String::isNotBlank) } ?: item.str("id").orEmpty()
            val kind = item.str("kind")
            val book = kind == "book"
            val author = if (book) {
                (if (lg == "en") listOf("author_en", "author_ru") else listOf("author_ru", "author_en"))
                    .firstNotNullOfOrNull { k -> item.str(k)?.takeIf(String::isNotBlank) }
            } else {
                null
            }
            val year = (item["year"] as? JsonPrimitive)?.takeUnless { p -> p.isString }?.intOrNull
            val meta = listOfNotNull(kindLabel.getValue(lg)[kind] ?: kind, author?.let { a -> clip(a, 60) }, year?.toString())
                .filter { s -> s.isNotEmpty() }.joinToString(" · ")
            val id = item.str("id").orEmpty()
            val detailed = (item["detailed"] as? JsonPrimitive)?.contentOrNull == "true"
            val steps = if (detailed) listOf("add") else listOf("details", "add")
            val ask = clip(title, 120).replace(Regex("[\"«»]"), "'")
            components += listOf(
                jo("id" to "card$n", "component" to "Card", "child" to "body$n"),
                jo("id" to "row$n", "component" to "Row", "children" to listOf("img$n", "col$n"), "align" to "center"),
                jo("id" to "img$n", "component" to "Image", "url" to "$origin/covers/${if (book) "" else "media/"}small/$id.avif", "variant" to "smallFeature", "fit" to "cover"),
                jo("id" to "col$n", "component" to "Column", "children" to listOf("title$n", "meta$n")),
                jo("id" to "title$n", "component" to "Text", "text" to clip(title, 200), "variant" to "h5"),
                jo("id" to "meta$n", "component" to "Text", "text" to meta, "variant" to "caption"),
                jo("id" to "body$n", "component" to "Column", "children" to listOf("row$n", "acts$n")),
                jo("id" to "acts$n", "component" to "Row", "children" to steps.map { s -> "$s$n" }, "align" to "center"),
            )
            for (s in steps) {
                val text = if (s == "add") addAsk(lg, ask, id) else detailsAsk(lg, ask, id)
                components += listOf(
                    jo(
                        "id" to "$s$n", "component" to "Button", "child" to "$s${n}t", "variant" to if (s == "add") "primary" else "borderless",
                        "action" to jo("event" to jo("name" to "ask", "context" to jo("text" to text))),
                    ),
                    jo("id" to "$s${n}t", "component" to "Text", "text" to actionLabel.getValue(lg).getValue(s)),
                )
            }
        }
        appendCollection(components, rootChildren, cards, lg)
        components[0] = jo("id" to "root", "component" to "Column", "children" to rootChildren.toList())
        return jo(
            "id" to surfaceId,
            "messages" to listOf(
                jo("version" to "v0.9", "createSurface" to jo("surfaceId" to surfaceId, "catalogId" to A2UI_CATALOG)),
                jo("version" to "v0.9", "updateComponents" to jo("surfaceId" to surfaceId, "components" to components)),
            ),
        )
    }

    /**
     * Карточки записей коллекции в той же поверхности: обложка берётся с телефона (url collection://<id>), кнопка «Открыть» шлёт событие
     * open_entry (приложение открывает Details), у группы дублей — «Оставить эту» (ask: агент предлагает слияние с карточкой подтверждения).
     */
    private fun appendCollection(components: MutableList<JsonObject>, root: MutableList<String>, cards: List<CollectionCard>, lg: String) {
        var prev = -2
        cards.forEachIndexed { n, card ->
            val e = card.entry
            if (card.group >= 0 && card.mates.isNotEmpty() && card.group != prev) {
                components += jo("id" to "cgh$n", "component" to "Text", "text" to collectionLabel.getValue(lg).getValue("duplicates"), "variant" to "caption")
                root += "cgh$n"
            }
            prev = card.group
            val p = e["progress"] as? JsonObject
            val done = (p?.get("completed") as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
            val total = (p?.get("total") as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull
            val progress = when {
                done != null && total != null && total > 0 -> "$done/$total"
                done != null && done > 0 -> done.toString()
                else -> ""
            }
            val rating = (e["rating"] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull
            val type = e.str("type")
            val status = e.str("status")
            val meta = listOf(
                collectionType.getValue(lg)[type] ?: type.orEmpty(),
                status?.let { collectionStatus.getValue(lg)[it] ?: it }.orEmpty(),
                progress,
                rating?.let { "★ ${if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()}" }.orEmpty(),
            ).filter { it.isNotEmpty() }.joinToString(" · ")
            val id = e.str("id").orEmpty()
            val ask = clip(e.str("title").orEmpty(), 120).replace(Regex("[\"«»]"), "'")
            val actions = mutableListOf<Triple<String, String, JsonObject>>()
            if (type != "book") actions += Triple("open", "borderless", jo("name" to "open_entry", "context" to jo("id" to id)))
            if (card.mates.isNotEmpty()) {
                actions += Triple("keep", "primary", jo("name" to "ask", "context" to jo("text" to clip(keepAsk(lg, ask, id, card.mates), 580))))
            }
            components += listOf(
                jo("id" to "cc$n", "component" to "Card", "child" to "cb$n"),
                jo("id" to "cb$n", "component" to "Column", "children" to if (actions.isNotEmpty()) listOf("cr$n", "ca$n") else listOf("cr$n")),
                jo("id" to "cr$n", "component" to "Row", "children" to listOf("ci$n", "cl$n"), "align" to "center"),
                jo("id" to "ci$n", "component" to "Image", "url" to "collection://$id", "variant" to "smallFeature", "fit" to "cover"),
                jo("id" to "cl$n", "component" to "Column", "children" to listOf("ct$n", "cm$n")),
                jo("id" to "ct$n", "component" to "Text", "text" to clip(e.str("title").orEmpty(), 200), "variant" to "h5"),
                jo("id" to "cm$n", "component" to "Text", "text" to meta, "variant" to "caption"),
            )
            if (actions.isNotEmpty()) {
                components += jo("id" to "ca$n", "component" to "Row", "children" to actions.map { "c${it.first}$n" }, "align" to "center")
                for ((key, variant, event) in actions) {
                    components += listOf(
                        jo("id" to "c$key$n", "component" to "Button", "child" to "c$key${n}t", "variant" to variant, "action" to jo("event" to event)),
                        jo("id" to "c$key${n}t", "component" to "Text", "text" to collectionLabel.getValue(lg).getValue(key)),
                    )
                }
            }
            root += "cc$n"
        }
    }
}
