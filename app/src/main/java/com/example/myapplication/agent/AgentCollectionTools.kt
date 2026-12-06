package com.example.myapplication.agent

import com.example.myapplication.data.models.WatchStatus
import com.example.myapplication.domain.normalizeForSearch
import com.example.myapplication.domain.search.duplicateCandidateKeys
import com.example.myapplication.domain.search.isDuplicate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.math.roundToInt

internal data class AgentEntry(
    val id: String,
    val titles: List<String>,
    val type: String,
    val status: String?,
    val rating: Float?,
    val completed: Int,
    val total: Int?,
    val anime: com.example.myapplication.data.models.Anime? = null,
) {
    val title get() = titles.first()

    fun json() = buildJsonObject {
        put("id", id)
        put("title", title.take(180))
        put("type", type)
        status?.let { put("status", it) }
        rating?.let { put("rating", (it.toDouble() * 10).roundToInt() / 10.0) }
        put("progress", buildJsonObject {
            put("completed", completed)
            total?.let { put("total", it) }
        })
    }
}

internal data class AgentCatalogItem(
    val title: String,
    val canSetStatus: Boolean,
    val add: suspend (WatchStatus) -> JsonObject,
)

internal interface AgentLibrary {
    suspend fun snapshot(): List<AgentEntry>
    suspend fun item(id: String): AgentEntry?
    suspend fun catalogItem(id: String, language: String): AgentCatalogItem?
    suspend fun links(id: String, language: String): JsonObject
    suspend fun subtitleSync(): JsonObject
    suspend fun setStatus(id: String, status: WatchStatus): JsonObject
    suspend fun setRating(id: String, rating: Float): JsonObject
    suspend fun merge(keep: AgentEntry, drop: List<AgentEntry>): JsonObject
    suspend fun delete(entries: List<AgentEntry>): JsonObject

    /** Обложка записи для карточки в чате: файл, адрес или null. */
    suspend fun cover(id: String): Any? = null
}

private val statuses = mapOf(
    "planned" to WatchStatus.PLANNED,
    "watching" to WatchStatus.WATCHING,
    "completed" to WatchStatus.COMPLETED,
    "dropped" to WatchStatus.DROPPED,
    "on_hold" to WatchStatus.ON_HOLD,
)
private val types = setOf("anime", "movie", "tv", "book", "manga")
private val vetroId = Regex("^(?:[A-Z]\\d{8}|\\d{9})$")
private const val RESULT_LIMIT = 20
private const val MAX_DELETE = 5

// VETRO-TAIL[agent-tool]: only names with a handler here are advertised in client_tools.
internal fun collectionTools(library: AgentLibrary): Map<String, PhoneTool> = mapOf(
    "search_collection" to read { args, _ ->
        val query = args.string("query")?.take(180)?.normalizeForSearch().orEmpty()
        val type = args.string("type")
        val status = args.string("status")
        if ("type" in args && type !in types || "status" in args && status !in statuses || "query" in args && args.string("query") == null) {
            return@read toolError("invalid_arguments")
        }
        val matched = library.snapshot().asSequence().filter { item ->
            (type == null || item.type == type) && (status == null || item.status == status) &&
                (query.isEmpty() || item.titles.any { it.normalizeForSearch().contains(query) })
        }.take(RESULT_LIMIT).map(AgentEntry::json).toList()
        buildJsonObject { put("items", JsonArray(matched)) }
    },
    "get_collection_item" to read { args, _ ->
        val id = args.entryId() ?: return@read toolError("invalid_arguments")
        library.item(id)?.json() ?: toolError("not_found")
    },
    "collection_stats" to read { _, _ ->
        val entries = library.snapshot()
        val ratings = entries.mapNotNull { it.rating?.takeIf { rating -> rating > 0 } }
        buildJsonObject {
            put("count", entries.size)
            put("by_type", counts(entries.map { it.type }))
            put("by_status", counts(entries.mapNotNull { it.status }))
            if (ratings.isNotEmpty()) put("average_rating", (ratings.average() * 10).roundToInt() / 10.0)
            put("episodes_watched", entries.filter { it.type == "anime" || it.type == "tv" }.sumOf { it.completed })
        }
    },
    "find_duplicates" to read { args, _ ->
        val scope = args.string("scope") ?: "all"
        if (scope != "all" && scope !in types || "scope" in args && args.string("scope") == null) {
            return@read toolError("invalid_arguments")
        }
        val entries = library.snapshot().filter { it.anime != null && (scope == "all" || it.type == scope) }
        val groups = duplicateGroups(entries)
        buildJsonObject { put("groups", JsonArray(groups.map { JsonArray(it.map(AgentEntry::json)) })) }
    },
    "where_to_watch" to read { args, language ->
        val id = args.entryId() ?: return@read toolError("invalid_arguments")
        if (library.item(id) == null) toolError("not_found") else library.links(id, language)
    },
    "check_subtitle_sync" to read { _, _ -> library.subtitleSync() },
    "add_to_collection" to PhoneTool(write = true) { call, language ->
        val id = call.args.string("vetro_id")?.takeIf(vetroId::matches)
        val status = if ("status" in call.args) statuses[call.args.string("status")] else WatchStatus.PLANNED
        if (id == null || status == null) return@PhoneTool invalid()
        val item = library.catalogItem(id, language) ?: return@PhoneTool unavailable()
        if (!item.canSetStatus && status != WatchStatus.PLANNED) return@PhoneTool result(toolError("unsupported_status"))
        proposal(call, item.title, AgentChange.Add(status)) { item.add(status) }
    },
    "set_status" to PhoneTool(write = true) { call, _ ->
        val id = call.args.entryId() ?: return@PhoneTool invalid()
        val status = statuses[call.args.string("status")] ?: return@PhoneTool invalid()
        val entry = library.item(id) ?: return@PhoneTool unavailable()
        if (entry.anime == null) return@PhoneTool result(toolError("unsupported_type"))
        proposal(call, entry.title, AgentChange.Status(status)) { library.setStatus(id, status) }
    },
    "set_rating" to PhoneTool(write = true) { call, _ ->
        val id = call.args.entryId() ?: return@PhoneTool invalid()
        val rating = call.args.toolRating() ?: return@PhoneTool invalid()
        val entry = library.item(id) ?: return@PhoneTool unavailable()
        if (entry.anime == null) return@PhoneTool result(toolError("unsupported_type"))
        proposal(call, entry.title, AgentChange.Rating(rating)) { library.setRating(id, rating) }
    },
    "merge_duplicates" to PhoneTool(write = true) { call, _ ->
        val keepId = call.args.entryId("keep_id") ?: return@PhoneTool invalid()
        val ids = call.args.toolIds("drop_ids") ?: return@PhoneTool invalid()
        if (ids.isEmpty() || ids.size > 10 || keepId in ids || ids.toSet().size != ids.size) return@PhoneTool invalid()
        val keep = library.item(keepId) ?: return@PhoneTool unavailable()
        val duplicates = ids.map { library.item(it) ?: return@PhoneTool unavailable() }
        val original = keep.anime ?: return@PhoneTool result(toolError("unsupported_type"))
        if (duplicates.any { it.anime?.let { duplicate -> isDuplicate(original, duplicate) } != true }) {
            return@PhoneTool result(toolError("not_duplicates"))
        }
        proposal(call, keep.title, AgentChange.Merge(duplicates.map { it.title })) { library.merge(keep, duplicates) }
    },
    "delete_from_collection" to PhoneTool(write = true) { call, _ ->
        val ids = call.args.toolIds("ids") ?: return@PhoneTool invalid()
        if (ids.isEmpty() || ids.size > MAX_DELETE || ids.toSet().size != ids.size) return@PhoneTool invalid()
        val entries = ids.map { library.item(it) ?: return@PhoneTool unavailable() }
        if (entries.any { it.anime == null }) return@PhoneTool result(toolError("unsupported_type"))
        val titles = entries.map { it.title }
        proposal(call, titles.first(), AgentChange.Delete(titles)) { library.delete(entries) }
    },
)

private fun read(action: suspend (JsonObject, String) -> JsonObject) =
    PhoneTool(write = false) { call, language -> result(action(call.args, language)) }

private fun result(value: JsonObject) = PreparedTool.Result(value)
private fun invalid() = result(toolError("invalid_arguments"))
private fun unavailable() = result(toolError("not_found"))
private fun JsonObject.entryId(key: String = "id") = string(key)?.takeIf { it.isNotBlank() && it.length <= 128 }
private fun counts(values: List<String>) = buildJsonObject {
    values.groupingBy { it }.eachCount().forEach { (name, amount) -> put(name, amount) }
}

private fun proposal(call: AgentToolCall, title: String, change: AgentChange, apply: suspend () -> JsonObject) =
    PreparedTool.Write(AgentProposal(call.id, title, change), apply)

private fun duplicateGroups(entries: List<AgentEntry>): List<List<AgentEntry>> {
    val indexed = mutableMapOf<String, MutableList<AgentEntry>>()
    val groups = linkedMapOf<String, MutableList<AgentEntry>>()
    var emitted = 0
    for (entry in entries) {
        val anime = checkNotNull(entry.anime)
        val keys = duplicateCandidateKeys(anime)
        val first = keys.asSequence().flatMap { indexed[it].orEmpty().asSequence() }
            .firstOrNull { isDuplicate(checkNotNull(it.anime), anime) }
        // A match can share one identity with its anchor and another identity with a later entry.
        for (key in keys) indexed.getOrPut(key) { mutableListOf() }.add(entry)
        if (first == null) continue
        val group = groups[first.id]
        val added = if (group == null) 2 else 1
        if (emitted + added > RESULT_LIMIT) break
        if (group == null) groups[first.id] = mutableListOf(first, entry) else group.add(entry)
        emitted += added
    }
    return groups.values.toList()
}
