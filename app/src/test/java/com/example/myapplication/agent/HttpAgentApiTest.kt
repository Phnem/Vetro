package com.example.myapplication.agent

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpAgentApiTest {
    @Test fun sendsContinuationAndDecodesWorkerNdjson() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/x-ndjson").setBody(
                """
                {"t":"meta","skill":2,"used":1,"limit":150,"question_id":"q1"}
                {"t":"step","tool":"get_catalog_item","args":{}}
                {"t":"message","content":"Ready"}
                {"t":"done","append":[{"role":"assistant","content":"Ready"}],"steps":3}
                """.trimIndent() + "\n",
            ))
            val http = OkHttpClient.Builder().addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("Authorization", "Bearer va_test").build())
            }.build()
            val api = HttpAgentApi(http, server.url("/v1").toString())
            val events = api.chat(AgentRequest(listOf(json("role" to "tool")), listOf("search_collection"), "en", "q1")).toList()

            val request = server.takeRequest()
            assertEquals("/v1/agent/chat", request.path)
            assertEquals("Bearer va_test", request.getHeader("Authorization"))
            assertEquals("q1", (Json.parseToJsonElement(request.body.readUtf8()) as JsonObject).string("question_id"))
            assertEquals(AgentEvent.Meta("q1", AgentQuota(1, 150), 2), events.first())
            assertEquals(AgentEvent.Step("get_catalog_item"), events[1])
            assertEquals(AgentEvent.Message("Ready"), events[2])
            assertTrue(events[3] is AgentEvent.Done)
        }
    }

    @Test fun sendsModeAndThinkingAndSkipsEventsItDoesNotKnow() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setHeader("Content-Type", "application/x-ndjson").setBody(
                """
                {"t":"meta","skill":4,"used":3,"limit":150,"question_id":"q1","mode":"full","thinking":true}
                {"t":"future_event","x":1}
                {"t":"message","content":"Ready"}
                {"t":"surface","surface":{"id":"s_1","messages":[]}}
                {"t":"done","append":[{"role":"assistant","content":"Ready"}],"steps":1}
                """.trimIndent() + "\n",
            ))
            val api = HttpAgentApi(OkHttpClient(), server.url("/v1").toString())
            val events = api.chat(AgentRequest(emptyList(), emptyList(), "ru", null, AgentMode.FULL, thinking = true)).toList()

            val body = Json.parseToJsonElement(server.takeRequest().body.readUtf8()) as JsonObject
            assertEquals("full", body.string("mode"))
            assertEquals("true", body["thinking"].toString())
            assertEquals(listOf("Meta", "Message", "Surface", "Done"), events.map { it::class.simpleName })
            assertEquals("s_1", (events[2] as AgentEvent.Surface).surface.string("id"))
        }
    }

    @Test fun quickModeNeverAsksForThinkingAndLegacyRequestsSendNoMode() {
        val quick = AgentRequest(emptyList(), emptyList(), "en", null, AgentMode.QUICK, thinking = true).payload()
        assertEquals("quick", quick.string("mode"))
        assertTrue("thinking" !in quick)
        val legacy = AgentRequest(emptyList(), emptyList(), "en", null).payload()
        assertTrue("mode" !in legacy && "thinking" !in legacy)
    }

    @Test fun prematureEndAndDisabledStatusAreTyped() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"enabled":false}"""))
            server.enqueue(MockResponse().setHeader("Content-Type", "application/x-ndjson").setBody(
                """{"t":"meta","skill":2,"used":1,"limit":150,"question_id":"q1"}""" + "\n",
            ))
            val api = HttpAgentApi(OkHttpClient(), server.url("/v1").toString())
            val status = api.status()
            val events = api.chat(AgentRequest(emptyList(), emptyList(), "en", null)).toList()

            assertEquals(AgentResult.Success(AgentStatus(false, false, null, null)), status)
            assertEquals("/v1/agent/status", server.takeRequest().path)
            assertEquals(AgentEvent.Failed(AgentProblem(AgentFailure.NETWORK)), events.last())
        }
    }
}
