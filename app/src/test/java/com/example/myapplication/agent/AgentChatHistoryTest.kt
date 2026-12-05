package com.example.myapplication.agent

import java.io.File
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AgentChatHistoryTest {
    @get:Rule val temp = TemporaryFolder()

    private fun conversation(id: String, updatedAt: Long, question: String = "Что посмотреть?") = AgentConversation(
        id = id,
        title = AgentChatHistory.titleOf(question, ""),
        mode = AgentMode.FULL,
        updatedAt = updatedAt,
        history = listOf(json("role" to "user", "content" to question), json("role" to "assistant", "content" to "Бличь")),
        turns = listOf(StoredTurn(question, "Бличь", note = "[Bleach]", surface = json("id" to "s_1"), thinking = true)),
    )

    @Test fun savedConversationComesBackWithHistoryAndSurface() = runBlocking {
        val store = AgentChatHistory(File(temp.root, "chats"))
        store.save(conversation("chat_one", 10))

        val loaded = store.load("chat_one")!!

        assertEquals(conversation("chat_one", 10), loaded)
        assertEquals(listOf("chat_one"), store.list().map { it.id })
    }

    @Test fun listIsNewestFirstAndDeleteAndClearRemoveFiles() = runBlocking {
        val store = AgentChatHistory(File(temp.root, "chats"))
        store.save(conversation("chat_old", 1))
        store.save(conversation("chat_new", 2))
        assertEquals(listOf("chat_new", "chat_old"), store.list().map { it.id })

        store.delete("chat_new")
        assertEquals(listOf("chat_old"), store.list().map { it.id })
        store.clear()
        assertTrue(store.list().isEmpty())
    }

    @Test fun brokenFilesAndForeignIdsAreIgnored() = runBlocking {
        val dir = File(temp.root, "chats").also { it.mkdirs() }
        File(dir, "chat_bad.json").writeText("{not json")
        val store = AgentChatHistory(dir)
        store.save(conversation("chat_ok", 5))

        assertEquals(listOf("chat_ok"), store.list().map { it.id })
        assertNull(store.load("chat_bad"))
        assertNull(store.load("../secret"))
        store.save(conversation("../escape", 6))
        assertTrue(!File(temp.root, "escape.json").exists())
    }

    @Test fun onlyTheNewestFiftyConversationsStay() = runBlocking {
        val dir = File(temp.root, "chats")
        val store = AgentChatHistory(dir)
        repeat(AgentChatHistory.MAX_CONVERSATIONS + 3) { n ->
            store.save(conversation("chat_%03d".format(n), n.toLong()))
            File(dir, "chat_%03d.json".format(n)).setLastModified(1_000_000L + n * 1_000L)
        }

        val ids = store.list().map { it.id }
        assertEquals(AgentChatHistory.MAX_CONVERSATIONS, ids.size)
        assertTrue("chat_052" in ids && "chat_000" !in ids)
    }

    @Test fun loopSnapshotRestoresIntoAFreshLoop() = runBlocking {
        val answer = flowOf(
            AgentEvent.Meta("q1", AgentQuota(1, 150), 4),
            AgentEvent.Message("Ok"),
            AgentEvent.Done(listOf(json("role" to "assistant", "content" to "Ok"))),
        )
        val api = object : AgentApi {
            override suspend fun status() = AgentResult.Success(AgentStatus(true, true, null, 4))
            override suspend fun tools() = AgentResult.Success(AgentManifest(4, emptyList()))
            override fun chat(request: AgentRequest) = answer
        }
        val loop = AgentLoop(api, ToolRegistry(emptyMap(), MemoryJournal()), null)
        loop.send("", "en", AgentMode.FULL, attachments = listOf(AgentAttachment.Title("Bleach")))

        val saved = loop.snapshot("chat_abc123", AgentMode.FULL, 7)!!
        assertEquals("[Bleach]", saved.title)
        assertEquals("[Bleach]", saved.history.first().string("content"))

        val fresh = AgentLoop(api, ToolRegistry(emptyMap(), MemoryJournal()), null)
        fresh.restore(saved)
        assertEquals("Ok", fresh.state.value.turns.single().answer)
        assertEquals("[Bleach]", fresh.state.value.turns.single().note)
        assertEquals(saved, fresh.snapshot("chat_abc123", AgentMode.FULL, 7))

        fresh.reset()
        assertTrue(fresh.state.value.turns.isEmpty())
        assertNull(fresh.snapshot("chat_abc123", AgentMode.FULL, 8))
    }
}
