package com.example.myapplication.agent

import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Инструменты каталога Vetro для агента на своём ключе (BYOK): `search_catalog` и `get_catalog_item`.
 * На сервере их исполняет Worker (`runServerTool` в `tools/books-api/src/agent.js`), здесь то же самое делает телефон
 * теми же запросами, что остальное приложение: `/v1/find`, `/v1/media/{id}`, `/v1/books/{id}`. Это обычные маршруты каталога,
 * они открыты по токену установки и не требуют подписки; клиент уже несёт токен (перехватчик каталога).
 *
 * Сбой сети или ответа не бросает исключение: модель получает `{"error": ...}` и говорит об этом пользователю.
 */
internal class ByokCatalog(
    private val http: OkHttpClient,
    private val apiV1: String,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val client by lazy { http.newBuilder().callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS).build() }

    /** Адрес Worker без `/v1`: от него строятся адреса обложек. */
    val origin: String get() = apiV1.removeSuffix("/").removeSuffix("/v1")

    /** Исполняет инструмент каталога по имени; null — это не инструмент каталога. */
    suspend fun run(name: String, args: JsonObject): JsonObject? = when (name) {
        SEARCH -> search(args)
        ITEM -> item(args)
        else -> null
    }

    private suspend fun search(args: JsonObject): JsonObject {
        val query = args.str("query")?.takeIf { it.isNotBlank() } ?: return error("invalid_arguments", "query is required")
        val kind = args.str("kind")?.takeIf { it in KINDS } ?: "all"
        val limit = ((args["limit"] as? JsonPrimitive)?.intOrNull ?: MAX_LIMIT).coerceIn(1, MAX_LIMIT)
        val url = "$apiV1/find".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("q", query)?.addQueryParameter("kind", kind)?.addQueryParameter("limit", limit.toString())?.build()
            ?: return error("catalog_unavailable")
        val body = get(url.toString()) ?: return error("catalog_unavailable")
        if (body.status !in 200..299) return error("catalog_unavailable", status = body.status)
        val rows = (body.json?.get("items") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val items = exactFirst(rows.take(limit).map(::titleFields), query)
        return buildJsonObject {
            put("count", items.size)
            put("items", JsonArray(items))
        }
    }

    private suspend fun item(args: JsonObject): JsonObject {
        val id = args.str("vetro_id")?.trim().orEmpty()
        if (!ID.matches(id)) return error("bad_id", "Vetro id is a letter plus 8 digits, or 9 digits for a book")
        val path = if (id.length == 9 && id.all(Char::isDigit)) "/books/$id" else "/media/$id"
        val body = get("$apiV1$path") ?: return error("catalog_unavailable")
        if (body.status == 404) return error("not_found")
        if (body.status !in 200..299) return error("catalog_unavailable", status = body.status)
        val row = body.json ?: return error("catalog_unavailable")
        val fields = titleFields(row)
        return JsonObject(
            fields + buildMap {
                row["alt"]?.takeIf { it !is JsonNull }?.let { put("alt", it) }
                put("detail", row["detail"] as? JsonObject ?: JsonObject(emptyMap()))
            },
        )
    }

    private class Reply(val status: Int, val json: JsonObject?)

    private suspend fun get(url: String): Reply? = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                val text = resp.body.string()
                Reply(resp.code, runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun error(code: String, detail: String? = null, status: Int? = null): JsonObject = buildJsonObject {
        put("error", code)
        detail?.let { put("detail", it) }
        status?.let { put("status", it) }
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    companion object {
        const val SEARCH = "search_catalog"
        const val ITEM = "get_catalog_item"
        private const val MAX_LIMIT = 10
        private const val TIMEOUT_SECONDS = 12L
        private val KINDS = setOf("all", "anime", "movie", "tv", "book")
        private val ID = Regex("^(?:[A-Z]\\d{8}|\\d{9})$")

        private val FIELD_NAMES = listOf(
            "ru" to "ru", "en" to "en", "ro" to "romaji", "orig" to "original",
            "ra" to "author_ru", "ea" to "author_en", "y" to "year", "ext" to "ext",
        )

        /** Поля записи каталога под имена, которые знает модель (как `titleFields` на сервере). */
        internal fun titleFields(it: JsonObject): JsonObject {
            val out = LinkedHashMap<String, JsonElement>()
            it["id"]?.let { v -> out["id"] = v }
            it["kind"]?.let { v -> out["kind"] = v }
            for ((from, to) in FIELD_NAMES) {
                val v = it[from] ?: continue
                if (v is JsonNull || (v is JsonPrimitive && v.isString && v.content.isEmpty())) continue
                out[to] = v
            }
            return JsonObject(out)
        }

        private fun fold(s: String?): String =
            (s ?: "").lowercase(Locale.ROOT).replace('ё', 'е').replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

        /** Каталог ранжирует по совпадению текста, не по известности; названия, равные запросу, идут вперёд, остальной порядок прежний. */
        internal fun exactFirst(items: List<JsonObject>, query: String): List<JsonObject> {
            val q = fold(query)
            if (q.isEmpty()) return items
            fun exact(o: JsonObject) = listOf("ru", "en", "romaji", "original").any { k ->
                fold((o[k] as? JsonPrimitive)?.takeIf { p -> p.isString }?.content) == q
            }
            return items.filter(::exact) + items.filterNot(::exact)
        }
    }
}
