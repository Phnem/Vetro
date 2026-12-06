package com.example.myapplication.agent

import com.example.myapplication.data.models.Anime
import com.example.myapplication.data.models.WatchStatus
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentToolsTest {
    @Test fun replaysAConfirmedActionAcrossRegistryInstances() = runBlocking {
        val journal = MemoryJournal()
        val collection = Library()
        val call = write("set_rating", json("id" to "a-0", "rating" to 8.5))
        val first = ToolRegistry(collectionTools(collection), journal).execute(call, "q1", "en", { true })
        val second = ToolRegistry(collectionTools(collection), journal).execute(
            call, "q1", "en", { error("Repeated confirmation") }, mayPropose = { false },
        )
        assertEquals("confirmed", first.string("status"))
        assertEquals(first, second)
        assertEquals(listOf(8.5f), collection.ratings)
    }

    @Test fun sameWireIdInAnotherQuestionStillRequiresConfirmation() = runBlocking {
        val collection = Library()
        val registry = ToolRegistry(collectionTools(collection), MemoryJournal())
        val first = write("set_rating", json("id" to "a-0", "rating" to 8.5))
        val second = write("set_rating", json("id" to "a-0", "rating" to 9.0))
        var confirmations = 0
        registry.execute(first, "q1", "en", { confirmations++; true })
        registry.execute(second, "q2", "en", { confirmations++; true })
        assertEquals(2, confirmations)
        assertEquals(listOf(8.5f, 9.0f), collection.ratings)
    }

    @Test fun rejectsMissingIdsInvalidStatusOutOfRangeAndExtraDecimals() = runBlocking {
        val collection = Library()
        val registry = ToolRegistry(collectionTools(collection), MemoryJournal())
        val cases = listOf(
            write("set_rating", json("id" to "missing", "rating" to 9.0)) to "not_found",
            write("set_rating", json("id" to "a-0", "rating" to 11.0)) to "invalid_arguments",
            write("set_rating", json("id" to "a-0", "rating" to 8.55)) to "invalid_arguments",
            write("set_status", json("id" to "a-0", "status" to "deleted")) to "invalid_arguments",
            write("merge_duplicates", JsonObject(mapOf("keep_id" to JsonPrimitive("a-0"), "drop_ids" to JsonArray(listOf(JsonPrimitive("a-0")))))) to "invalid_arguments",
        )
        for ((call, expected) in cases) {
            assertEquals(expected, registry.execute(call, "q1", "en", { error("Invalid proposal") }).string("error"))
        }
        assertTrue(collection.ratings.isEmpty())
    }

    @Test fun deleteAsksForConfirmationListsTitlesAndRemovesOnlyAfterApproval() = runBlocking {
        val collection = Library()
        val registry = ToolRegistry(collectionTools(collection), MemoryJournal())
        val call = write("delete_from_collection", JsonObject(mapOf("ids" to JsonArray(listOf(JsonPrimitive("a-0"), JsonPrimitive("a-1"))))))
        var shown: AgentChange? = null

        val rejected = registry.execute(call, "q1", "en", { shown = it.change; false })
        assertEquals(AgentChange.Delete(listOf("Frieren 0", "Frieren 1")), shown)
        assertEquals("rejected", rejected.string("status"))
        assertTrue(collection.deleted.isEmpty())

        val accepted = registry.execute(write("delete_from_collection", JsonObject(mapOf("ids" to JsonArray(listOf(JsonPrimitive("a-0")))))), "q2", "en", { true })
        assertEquals("confirmed", accepted.string("status"))
        assertEquals(listOf("a-0"), collection.deleted)
    }

    @Test fun deleteRejectsEmptyDuplicateTooManyAndUnknownIds() = runBlocking {
        val registry = ToolRegistry(collectionTools(Library()), MemoryJournal())
        fun ids(vararg values: String) = JsonObject(mapOf("ids" to JsonArray(values.map(::JsonPrimitive))))
        val cases = listOf(
            ids() to "invalid_arguments",
            ids("a-0", "a-0") to "invalid_arguments",
            ids("a-0", "a-1", "a-2", "a-3", "a-4", "a-5") to "invalid_arguments",
            ids("missing") to "not_found",
        )
        for ((args, expected) in cases) {
            assertEquals(expected, registry.execute(write("delete_from_collection", args), "q1", "en", { error("No proposal") }).string("error"))
        }
    }

    @Test fun requiresBothExplicitConfirmationFlagsOnWriteCalls() = runBlocking {
        val collection = Library()
        val registry = ToolRegistry(collectionTools(collection), MemoryJournal())
        val call = write("set_rating", json("id" to "a-0", "rating" to 7.5)).copy(confirm = false)

        assertEquals("confirmation_required", registry.execute(call, "q1", "en", { error("Invalid proposal") }).string("error"))
        assertTrue(collection.ratings.isEmpty())
    }

    @Test fun onlyRegisteredToolsAreAdvertisedAndOnlyCompactFieldsAreReturned() = runBlocking {
        val registry = ToolRegistry(collectionTools(Library()).filterKeys { it == "search_collection" }, MemoryJournal())
        val search = AgentToolCall("read", "search_collection", json("query" to "Фрирен"), false, false)
        val result = registry.execute(search, "q1", "ru", { error("Read requires confirmation") })
        val entries = result["items"] as JsonArray

        assertEquals(listOf("search_collection"), registry.clientTools)
        assertEquals(20, entries.size)
        assertTrue(entries.all { (it as JsonObject).keys == setOf("id", "title", "type", "status", "rating", "progress") })
        assertFalse(result.toString().contains("private note"))
    }

    @Test fun identityChainsExposeRealPairsInsteadOfMergingUnrelatedEnds() = runBlocking {
        val base = Library().snapshot().take(3)
        val records = listOf(
            base[0].copy(anime = base[0].anime?.copy(anilistId = 10)),
            base[1].copy(anime = base[1].anime?.copy(anilistId = 10, malId = 20)),
            base[2].copy(anime = base[2].anime?.copy(malId = 20)),
        )
        val registry = ToolRegistry(collectionTools(Library(records)), MemoryJournal())
        val call = AgentToolCall("read", "find_duplicates", json(), false, false)

        val groups = registry.execute(call, "q1", "en", { error("Read requires confirmation") })["groups"] as JsonArray
        assertEquals(listOf(listOf("a-0", "a-1"), listOf("a-1", "a-2")), groups.map { group ->
            (group as JsonArray).map { (it as JsonObject).string("id") }
        })
    }

    private fun write(name: String, args: JsonObject) =
        AgentToolCall("action", name, JsonObject(args + ("action_id" to JsonPrimitive("action"))), true, true)

    private class Library(records: List<AgentEntry>? = null) : AgentLibrary {
        val ratings = mutableListOf<Float>()
        private val data = records ?: List(25) { index ->
            val anime = Anime("a-$index", "Frieren $index", titleRu = "Фрирен $index", episodes = 12, rating = 9f,
                imageFileName = null, orderIndex = index, dateAdded = 0, comment = "private note")
            AgentEntry(anime.id, listOf(anime.title, requireNotNull(anime.titleRu)), "anime", "watching", 9f, 3, 12, anime)
        }

        override suspend fun snapshot() = data
        override suspend fun item(id: String) = data.find { it.id == id }
        override suspend fun catalogItem(id: String, language: String): AgentCatalogItem? = null
        override suspend fun links(id: String, language: String): JsonObject = error("Unexpected links lookup")
        override suspend fun subtitleSync(): JsonObject = error("Unexpected subtitle check")
        override suspend fun setStatus(id: String, status: WatchStatus): JsonObject = error("Unexpected status update")
        override suspend fun setRating(id: String, rating: Float): JsonObject {
            ratings += rating
            return json("id" to id)
        }
        override suspend fun merge(keep: AgentEntry, drop: List<AgentEntry>): JsonObject = error("Unexpected merge")
        val deleted = mutableListOf<String>()
        override suspend fun delete(entries: List<AgentEntry>): JsonObject {
            deleted += entries.map { it.id }
            return json("removed" to entries.size)
        }
    }
}
