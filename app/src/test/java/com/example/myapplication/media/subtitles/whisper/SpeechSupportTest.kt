package com.example.myapplication.media.subtitles.whisper

import com.example.myapplication.data.ai.AiApiStyle
import com.example.myapplication.data.ai.AiAuthScheme
import com.example.myapplication.data.ai.EndpointConfig
import com.example.myapplication.data.ai.byok.ByokRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SpeechSupportTest {
    private fun route(baseUrl: String, model: String = "m", id: String = baseUrl) = ByokRoute(
        profileId = id,
        label = id,
        config = EndpointConfig(
            baseUrl = baseUrl,
            chatPath = "/chat/completions",
            modelsPath = "/models",
            authScheme = AiAuthScheme.BEARER,
            apiStyle = AiApiStyle.OPENAI,
            defaultModel = model,
            supportsVision = false,
            label = id,
        ),
        apiKey = "k",
        model = model,
        vision = false,
    )

    @Test
    fun providersWithoutSpeechApiAreSkipped() {
        assertNull(SpeechSupport.target("https://api.anthropic.com/v1", "claude"))
        assertNull(SpeechSupport.target("https://api.cohere.com/v2", "command"))
        assertNull(SpeechSupport.target("http://localhost:11434/v1", "llama"))
        assertNull(SpeechSupport.pick(listOf(route("https://api.anthropic.com/v1"))))
    }

    @Test
    fun knownHostsGetTheirWhisperModelAndTransport() {
        assertEquals(SpeechKind.OPENROUTER_JSON, SpeechSupport.target("https://openrouter.ai/api/v1", "x")!!.kind)
        assertEquals("whisper-1", SpeechSupport.target("https://api.openai.com/v1", "gpt")!!.model)
        assertEquals(SpeechKind.MULTIPART, SpeechSupport.target("https://api.groq.com/openai/v1", "x")!!.kind)
        assertEquals("voxtral-mini-latest", SpeechSupport.target("https://api.mistral.ai/v1", "x")!!.model)
    }

    @Test
    fun geminiKeepsItsOwnModelButNotAnImageOne() {
        val base = "https://generativelanguage.googleapis.com/v1beta"
        assertEquals("gemini-2.5-pro", SpeechSupport.target(base, "models/gemini-2.5-pro")!!.model)
        assertEquals("gemini-2.5-flash", SpeechSupport.target(base, "gemini-2.5-flash-image")!!.model)
        assertEquals(SpeechKind.GEMINI, SpeechSupport.target(base, "x")!!.kind)
    }

    @Test
    fun pickPrefersEarlierProviderRegardlessOfRouteOrder() {
        val picked = SpeechSupport.pick(
            listOf(
                route("https://generativelanguage.googleapis.com/v1beta"),
                route("https://api.openai.com/v1"),
                route("https://api.groq.com/openai/v1"),
            ),
        )
        assertEquals("https://api.groq.com/openai/v1", picked!!.first.profileId)
    }

    @Test
    fun geminiAnswerParsesFencedJsonAndFallsBackToPlainText() {
        val fenced = "```json\n[{\"start\":0.5,\"end\":2.0,\"text\":\"Привет\"},{\"start\":2.1,\"text\":\"мир\"}]\n```"
        val cues = SpeechSupport.parseGeminiCues(fenced, 10_000)
        assertEquals(listOf("Привет", "мир"), cues.map { it.text })
        assertEquals(500L, cues[0].startMs)
        assertEquals(2_000L, cues[0].endMs)
        assertEquals(4_100L, cues[1].endMs)

        val plain = SpeechSupport.parseGeminiCues("Просто текст", 6_000)
        assertEquals(1, plain.size)
        assertEquals(6_000L, plain[0].endMs)
        assertNotNull(plain[0].text)

        assertEquals(0, SpeechSupport.parseGeminiCues("[]", 6_000).size)
    }
}
