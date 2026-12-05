package com.example.myapplication.agent

import java.io.IOException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentLoopTest {
    @Test fun continuationCarriesQuestionIdAndAllToolResults() = runBlocking {
        val call = readCall()
        val first = requestTools(call)
        val api = FakeAgentApi(first, answer("Found it."))
        val registry = ToolRegistry(mapOf("search_collection" to PhoneTool(false) { _, _ ->
            PreparedTool.Result(json("count" to 1))
        }), MemoryJournal())
        val loop = AgentLoop(api, registry, null)

        loop.send("Do I have Frieren?", "en")

        val (start, continuation) = api.requests
        assertNull(start.questionId)
        assertEquals(listOf("search_collection"), start.clientTools)
        assertEquals("q1", continuation.questionId)
        assertEquals(listOf("user", "assistant", "tool"), continuation.messages.map { it.string("role") })
        assertEquals(call.id, continuation.messages.last().string("tool_call_id"))
        assertEquals("""{"count":1}""", continuation.messages.last().string("content"))
        assertEquals("Found it.", loop.state.value.turns.single().answer)
    }

    @Test fun rejectedWriteWaitsForTheDecisionAndBlocksOtherQuestions() = runBlocking {
        val call = writeCall()
        val api = FakeAgentApi(requestTools(call), answer("Okay."))
        val journal = MemoryJournal()
        var executions = 0
        val registry = ToolRegistry(mapOf("set_status" to PhoneTool(true) { _, _ ->
            PreparedTool.Write(AgentProposal(call.id, "Frieren", AgentChange.Merge(listOf("Duplicate")))) {
                executions++
                json("id" to "x")
            }
        }), journal)
        val loop = AgentLoop(api, registry, null)
        val job = launch { loop.send("Merge it", "en") }
        withTimeout(5_000) { loop.state.first { it.turns.lastOrNull()?.cards?.isNotEmpty() == true } }
        loop.send("Another question", "en")
        assertEquals(1, api.requests.size)
        assertEquals(0, executions)
        assertTrue(loop.state.value.running)

        loop.decide(call.id, false)
        job.join()

        assertEquals(0, executions)
        assertEquals(AgentActionOutcome.REJECTED, loop.state.value.turns.single().cards.single().outcome)
        assertEquals("""{"status":"rejected"}""", api.requests.last().messages.last().string("content"))
        assertEquals(listOf("rejected"), journal.outcomes())
    }

    @Test fun unknownQuestionRestartsOnceWithOriginalUserMessage() = runBlocking {
        val api = FakeAgentApi(
            requestTools(readCall()),
            flowOf(AgentEvent.Failed(AgentProblem(AgentFailure.UNKNOWN_QUESTION))),
            answer("Found it after restarting.", "q2"),
        )
        val registry = ToolRegistry(mapOf("search_collection" to PhoneTool(false) { _, _ ->
            PreparedTool.Result(json("count" to 0))
        }), MemoryJournal())
        val loop = AgentLoop(api, registry, null)

        loop.send("Try again if necessary", "en")

        assertEquals(listOf(null, "q1", null), api.requests.map { it.questionId })
        assertEquals(api.requests.first().messages, api.requests.last().messages)
        assertEquals("Found it after restarting.", loop.state.value.turns.single().answer)
    }

    @Test fun quotaBusyAndRateLimitRetainStructuredValues() = runBlocking {
        val quota = AgentProtocol.failure(429, """{"error":"quota_exceeded","used":150,"limit":150}""", null)
        val busy = AgentProtocol.failure(429, """{"error":"busy","retry_after":5}""", "60")
        val limited = AgentProtocol.failure(429, """{"error":"rate_limited"}""", "60")
        assertEquals(AgentProblem(AgentFailure.QUOTA, used = 150, limit = 150), quota)
        assertEquals(AgentProblem(AgentFailure.BUSY, retryAfter = 5), busy)
        assertEquals(AgentProblem(AgentFailure.RATE_LIMIT, retryAfter = 60), limited)
        val api = FakeAgentApi(flowOf(AgentEvent.Failed(quota)), flowOf(AgentEvent.Failed(busy)))
        val loop = AgentLoop(api, ToolRegistry(emptyMap(), MemoryJournal()), null)

        loop.send("One", "en")
        loop.send("Two", "en")

        assertEquals(listOf(quota, busy), loop.state.value.turns.map { it.problem })
        assertEquals(AgentQuota(150, 150), loop.state.value.quota)
    }

    @Test fun transportBreakDoesNotCommitTheTurn() = runBlocking {
        val api = FakeAgentApi(flow {
            emit(meta())
            emit(AgentEvent.Message("Incomplete"))
            throw IOException("interrupted")
        }, answer("Next"))
        val loop = AgentLoop(api, ToolRegistry(emptyMap(), MemoryJournal()), null)

        loop.send("First", "en")
        loop.send("Second", "en")

        assertEquals(AgentFailure.NETWORK, loop.state.value.turns.first().problem?.kind)
        assertNull(loop.state.value.turns.first().answer)
        assertEquals("Second", api.requests.last().messages.single().string("content"))
        assertEquals("Next", loop.state.value.turns.last().answer)
    }

    @Test fun cancellationStopsTheActiveFlowAndUnlocksTheLoop() = runBlocking {
        var stopped = false
        val api = FakeAgentApi(flow {
            try {
                emit(meta())
                emit(AgentEvent.Step("search_catalog"))
                awaitCancellation()
            } finally {
                stopped = true
            }
        })
        val loop = AgentLoop(api, ToolRegistry(emptyMap(), MemoryJournal()), null)
        val job = launch { loop.send("Find it", "en") }
        withTimeout(5_000) { loop.state.first { it.searching } }

        job.cancelAndJoin()

        assertTrue(stopped)
        assertFalse(loop.state.value.running)
    }

    @Test fun historyKeepsTheLastFiveCompleteTextTurns() = runBlocking {
        val api = FakeAgentApi(*Array(7) { answer("answer $it") })
        val loop = AgentLoop(api, ToolRegistry(emptyMap(), MemoryJournal()), null)
        repeat(7) { loop.send("question $it", "en") }

        val last = api.requests.last().messages
        assertEquals(11, last.size)
        assertEquals("question 1", last.first().string("content"))
        assertEquals("question 6", last.last().string("content"))
    }

    @Test fun quickModeCutsTheQuestionAndAsksForTheSurface() = runBlocking {
        val surface = json("id" to "s_1")
        val api = FakeAgentApi(flowOf(meta(), AgentEvent.Message("Ok"), AgentEvent.Surface(surface), AgentEvent.Done(listOf(json("role" to "assistant", "content" to "Ok")))))
        val loop = AgentLoop(api, ToolRegistry(emptyMap(), MemoryJournal()), null)

        loop.send("я".repeat(900), "ru", AgentMode.QUICK, thinking = true)

        val request = api.requests.single()
        assertEquals(600, request.messages.last().string("content")?.length)
        assertEquals(AgentMode.QUICK, request.mode)
        assertEquals("s_1", loop.state.value.turns.single().surface?.string("id"))
        assertFalse(loop.state.value.turns.single().thinking)
    }

    @Test fun attachmentsTravelWithTheQuestionButNotInTheHistory() = runBlocking {
        val image = AgentAttachment.Image("image/png", "iVBORw0KGgo=")
        val title = AgentAttachment.Title("Bleach", id = "A00000050", year = 2004, rating = 8.0)
        val api = FakeAgentApi(answer("First."), answer("Second."))
        val loop = AgentLoop(api, ToolRegistry(emptyMap(), MemoryJournal()), null)

        loop.send("", "en", AgentMode.FULL, attachments = listOf(title, image))
        loop.send("And now?", "en", AgentMode.FULL)

        val sent = api.requests.first().messages.single()
        assertEquals("", sent.string("content"))
        val attached = sent["attachments"] as JsonArray
        assertEquals(listOf("title", "image"), attached.map { (it as JsonObject).string("kind") })
        assertEquals("A00000050", (attached[0] as JsonObject).string("id"))
        assertEquals("iVBORw0KGgo=", (attached[1] as JsonObject).string("data_b64"))

        val second = api.requests.last().messages
        assertEquals(listOf("user", "assistant", "user"), second.map { it.string("role") })
        assertEquals("[Bleach]\n[image]", second.first().string("content"))
        assertTrue(second.none { "attachments" in it })
    }

    @Test fun cardButtonChainContinuesTheSameConversationUpToTheConfirmation() = runBlocking {
        val call = AgentToolCall("w1", "set_status", json("action_id" to "w1"), write = true, confirm = true)
        val surface = json("id" to "s_1")
        val api = FakeAgentApi(
            flowOf(meta(), AgentEvent.Message("Нашёл."), AgentEvent.Surface(surface), AgentEvent.Done(listOf(json("role" to "assistant", "content" to "Нашёл.")))),
            answer("Это про героя."),
            requestTools(call),
            answer("Добавил."),
        )
        val registry = ToolRegistry(mapOf("set_status" to PhoneTool(true) { _, _ ->
            PreparedTool.Write(AgentProposal(call.id, "Блич", AgentChange.Merge(listOf("Duplicate")))) { json("id" to "x") }
        }), MemoryJournal())
        val loop = AgentLoop(api, registry, null)

        loop.send("найди блич", "ru", AgentMode.QUICK)
        assertEquals("s_1", loop.state.value.turns.last().surface?.string("id"))
        // Нажатия кнопок идут обычными вопросами: история копится.
        loop.send("Расскажи про Блич (A00000050)", "ru", AgentMode.QUICK)
        val job = launch { loop.send("Добавь Блич (A00000050) в мою коллекцию", "ru", AgentMode.QUICK) }
        withTimeout(5_000) { loop.state.first { it.turns.lastOrNull()?.cards?.isNotEmpty() == true } }

        assertEquals(
            listOf("user", "assistant", "user", "assistant", "user"),
            api.requests[2].messages.map { it.string("role") },
        )
        assertEquals("Добавь Блич (A00000050) в мою коллекцию", api.requests[2].messages.last().string("content"))
        assertTrue(loop.state.value.running)
        assertEquals(3, loop.state.value.turns.size)

        loop.decide(call.id, true)
        job.join()
        assertFalse(loop.state.value.running)
        assertEquals("Добавил.", loop.state.value.turns.last().answer)
        // Весь разговор сохраняется и возвращается как был, в том числе поверхность первого хода.
        val saved = loop.snapshot("chat_chain01", AgentMode.QUICK, 1L)!!
        assertEquals(3, saved.turns.size)
        assertEquals("s_1", saved.turns.first().surface?.string("id"))
        val restored = AgentLoop(FakeAgentApi(), ToolRegistry(emptyMap(), MemoryJournal()), null)
        restored.restore(saved)
        assertEquals(listOf("найди блич", "Расскажи про Блич (A00000050)", "Добавь Блич (A00000050) в мою коллекцию"), restored.state.value.turns.map { it.question })
        assertEquals("s_1", restored.state.value.turns.first().surface?.string("id"))
    }

    @Test fun freshQuotaMovesTheCounterForwardOnly() {
        val loop = AgentLoop(FakeAgentApi(), ToolRegistry(emptyMap(), MemoryJournal()), AgentQuota(1, 150))
        loop.syncQuota(AgentQuota(4, 150))
        assertEquals(AgentQuota(4, 150), loop.state.value.quota)
        loop.syncQuota(AgentQuota(2, 150))
        assertEquals(AgentQuota(4, 150), loop.state.value.quota)
        loop.syncQuota(AgentQuota(2, 500))
        assertEquals(AgentQuota(2, 500), loop.state.value.quota)
        loop.syncQuota(null)
        assertEquals(AgentQuota(2, 500), loop.state.value.quota)
    }

    @Test fun attachmentLimitsMatchTheServerManifest() {
        val image = AgentAttachment.Image("image/png", "AAAA")
        assertTrue(AgentAttachments.canAdd(emptyList(), image))
        assertFalse(AgentAttachments.canAdd(listOf(image, image), image))
        assertFalse(AgentAttachments.canAdd(emptyList(), AgentAttachment.Image("image/gif", "AAAA")))
        assertFalse(AgentAttachments.canAdd(emptyList(), AgentAttachment.Image("image/png", "A".repeat(600_001))))
        assertFalse(AgentAttachments.canAdd(List(4) { AgentAttachment.File("a", "x") }, AgentAttachment.File("b", "y")))
        assertFalse(AgentAttachments.canAdd(emptyList(), AgentAttachment.Title("  ")))
    }

    private class FakeAgentApi(vararg val responses: Flow<AgentEvent>) : AgentApi {
        val requests = mutableListOf<AgentRequest>()
        override suspend fun status() = AgentResult.Success(AgentStatus(true, true, AgentQuota(0, 150), 2))
        override suspend fun tools() = AgentResult.Success(AgentManifest(2, emptyList()))
        override fun chat(request: AgentRequest): Flow<AgentEvent> = responses[requests.size].also { requests += request }
    }

    private fun meta(id: String = "q1") = AgentEvent.Meta(id, AgentQuota(1, 150), 2)
    private fun answer(text: String, id: String = "q1") =
        flowOf(meta(id), AgentEvent.Message(text), AgentEvent.Done(listOf(json("role" to "assistant", "content" to text))))

    private fun readCall() = AgentToolCall("read", "search_collection", json("query" to "Frieren"), write = false, confirm = false)
    private fun writeCall() = AgentToolCall("write", "set_status", json("action_id" to "write"), write = true, confirm = true)

    private fun requestTools(call: AgentToolCall): Flow<AgentEvent> {
        val assistant = buildJsonObject {
            put("role", "assistant")
            put("tool_calls", JsonArray(listOf(buildJsonObject {
                put("id", call.id)
                put("type", "function")
                put("function", json("name" to call.name, "arguments" to call.args.toString()))
            })))
        }
        return flowOf(meta(), AgentEvent.Tool(call), AgentEvent.NeedTools(listOf(assistant), listOf(call.id), "q1"))
    }
}

internal class MemoryJournal : AgentJournal {
    private val results = mutableMapOf<String, JsonObject>()
    override suspend fun read(id: String) = results[id]
    override suspend fun record(id: String, result: JsonObject) { results[id] = result }
    fun outcomes() = results.values.mapNotNull { it.string("status") }
}

internal fun json(vararg entries: Pair<String, Any>): JsonObject = buildJsonObject {
    for ((key, value) in entries) when (value) {
        is String -> put(key, value)
        is Int -> put(key, value)
        is Double -> put(key, value)
        else -> error("Unsupported test value")
    }
}
