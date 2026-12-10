package com.example.myapplication.data.ai.byok

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Вызов инструментов у Gemini и Cohere: перевод разговора туда и ответа обратно. Проверяется на готовых строках. */
class AgentWireFamiliesTest {
    private fun obj(text: String) = Json.parseToJsonElement(text).jsonObject

    private val tool = obj(
        """{"name":"search_catalog","description":"find","parameters":{"type":"object","additionalProperties":false,"properties":{"query":{"type":"string","description":"q"},"limit":{"type":"integer"}},"required":["query"]}}""",
    )
    private val noArgs = obj("""{"name":"ping","description":"p","parameters":{"type":"object","properties":{}}}""")

    @Test
    fun geminiToolsUppercaseTypesAndDropUnknownKeys() {
        val decl = AgentWire.geminiTools(listOf(tool, noArgs)).jsonArray[0].jsonObject["functionDeclarations"]!!.jsonArray
        val params = decl[0].jsonObject["parameters"]!!.jsonObject
        assertEquals("OBJECT", params["type"]!!.jsonPrimitive.content)
        assertFalse(params.containsKey("additionalProperties"))
        assertEquals("STRING", params["properties"]!!.jsonObject["query"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("INTEGER", params["properties"]!!.jsonObject["limit"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        // Вызов без аргументов — без блока parameters, иначе Gemini отвергает пустой объект.
        assertFalse(decl[1].jsonObject.containsKey("parameters"))
    }

    @Test
    fun geminiContentsCarryCallsResultsAndSignature() {
        val messages = listOf(
            obj("""{"role":"user","content":"find Berserk"}"""),
            obj(
                """{"role":"assistant","content":null,"tool_calls":[{"id":"c1","type":"function","function":{"name":"search_catalog","arguments":"{\"query\":\"Berserk\"}"},"thought_signature":"sig-1"}]}""",
            ),
            obj("""{"role":"tool","tool_call_id":"c1","content":"{\"count\":0}"}"""),
        )
        val contents = AgentWire.geminiContents(messages).jsonArray
        assertEquals(listOf("user", "model", "user"), contents.map { it.jsonObject["role"]!!.jsonPrimitive.content })
        val call = contents[1].jsonObject["parts"]!!.jsonArray[0].jsonObject
        assertEquals("search_catalog", call["functionCall"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals("Berserk", call["functionCall"]!!.jsonObject["args"]!!.jsonObject["query"]!!.jsonPrimitive.content)
        assertEquals("sig-1", call["thoughtSignature"]!!.jsonPrimitive.content)
        // Имя инструмента для ответа берётся из вызова с тем же id.
        val reply = contents[2].jsonObject["parts"]!!.jsonArray[0].jsonObject["functionResponse"]!!.jsonObject
        assertEquals("search_catalog", reply["name"]!!.jsonPrimitive.content)
    }

    @Test
    fun geminiContentsMergeNeighbouringTurnsOfOneRole() {
        val messages = listOf(
            obj("""{"role":"assistant","content":null,"tool_calls":[{"id":"a","type":"function","function":{"name":"x","arguments":"{}"}},{"id":"b","type":"function","function":{"name":"y","arguments":"{}"}}]}"""),
            obj("""{"role":"tool","tool_call_id":"a","content":"1"}"""),
            obj("""{"role":"tool","tool_call_id":"b","content":"2"}"""),
        )
        val contents = AgentWire.geminiContents(messages).jsonArray
        assertEquals(2, contents.size)
        assertEquals(2, contents[1].jsonObject["parts"]!!.jsonArray.size)
    }

    @Test
    fun parseGeminiTurnReadsCallsSignatureAndSkipsThoughts() {
        val body = """{"candidates":[{"content":{"parts":[
            {"text":"thinking","thought":true},
            {"functionCall":{"name":"search_catalog","args":{"query":"Berserk"}},"thoughtSignature":"abc"},
            {"text":"Looking it up"}]}}]}"""
        val turn = AgentWire.parseGeminiTurn(body)
        assertEquals("Looking it up", turn.text)
        assertEquals(1, turn.calls.size)
        assertEquals("search_catalog", turn.calls[0].name)
        assertEquals("abc", turn.calls[0].signature)
        assertEquals("Berserk", obj(turn.calls[0].arguments)["query"]!!.jsonPrimitive.content)
        val stored = turn.assistant["tool_calls"]!!.jsonArray[0].jsonObject
        assertEquals("abc", stored["thought_signature"]!!.jsonPrimitive.content)
    }

    @Test
    fun parseGeminiTurnReportsBlockedPrompt() {
        val error = runCatching { AgentWire.parseGeminiTurn("""{"promptFeedback":{"blockReason":"SAFETY"}}""") }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().contains("SAFETY"))
    }

    @Test
    fun cohereMessagesDropNullContentAndParseTurn() {
        val messages = listOf(
            obj("""{"role":"user","content":"hi"}"""),
            obj("""{"role":"assistant","content":null,"tool_calls":[{"id":"c1","type":"function","function":{"name":"x","arguments":"{}"}}]}"""),
            obj("""{"role":"tool","tool_call_id":"c1","content":"ok"}"""),
        )
        val out = AgentWire.cohereMessages("sys", messages).jsonArray.map { it.jsonObject }
        assertEquals("system", out[0]["role"]!!.jsonPrimitive.content)
        assertFalse(out[2].containsKey("content"))
        assertEquals("tool", out[3]["role"]!!.jsonPrimitive.content)

        val turn = AgentWire.parseCohereTurn(
            """{"message":{"role":"assistant","content":[{"type":"text","text":"Hello"}],"tool_calls":[{"id":"t1","type":"function","function":{"name":"x","arguments":"{\"a\":1}"}}]}}""",
        )
        assertEquals("Hello", turn.text)
        assertEquals("t1", turn.calls[0].id)
        assertNull(turn.calls[0].signature)
    }

    @Test
    fun openAiHistoryDoesNotLeakSignatureToOtherProviders() {
        val messages: List<JsonObject> = listOf(
            obj("""{"role":"assistant","content":null,"tool_calls":[{"id":"c1","type":"function","function":{"name":"x","arguments":"{}"},"thought_signature":"s"}]}"""),
        )
        val call = AgentWire.openAiMessages("sys", messages).jsonArray[1].jsonObject["tool_calls"]!!.jsonArray[0].jsonObject
        assertFalse(call.containsKey("thought_signature"))
    }
}
