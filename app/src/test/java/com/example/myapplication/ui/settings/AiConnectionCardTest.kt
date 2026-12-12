package com.example.myapplication.ui.settings

import com.example.myapplication.data.ai.AiApiStyle
import com.example.myapplication.data.ai.AiAuthScheme
import com.example.myapplication.data.ai.EndpointConfig
import com.example.myapplication.data.ai.byok.ByokRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiConnectionCardTest {
    private fun route(label: String, model: String) = ByokRoute(
        profileId = "id-$label",
        label = label,
        config = EndpointConfig(
            baseUrl = "https://example.test",
            chatPath = "/chat/completions",
            modelsPath = "/models",
            authScheme = AiAuthScheme.BEARER,
            apiStyle = AiApiStyle.OPENAI,
            defaultModel = model,
            supportsVision = false,
            label = label,
        ),
        apiKey = "k",
        model = model,
        vision = false,
    )

    @Test
    fun `no routes is the empty summary`() {
        val none = AiConnectionSummary.of(emptyList())
        assertFalse(none.connected)
        assertNull(none.provider)
        assertEquals(AiConnectionSummary.None, none)
    }

    @Test
    fun `the first route names the card and the rest are only counted`() {
        val summary = AiConnectionSummary.of(listOf(route("Gemini", "flash"), route("OpenRouter", "x"), route("Groq", "y")))
        assertTrue(summary.connected)
        assertEquals("Gemini", summary.provider)
        assertEquals("flash", summary.model)
        assertEquals(2, summary.more)
    }

    @Test
    fun `a blank label falls back to the profile id and a blank model is dropped`() {
        val summary = AiConnectionSummary.of(listOf(route("  ", " ")))
        assertEquals("id-  ", summary.provider)
        assertNull(summary.model)
    }

    @Test
    fun `texts follow the state in both languages`() {
        val ru = AiCardStrings(ru = true)
        val en = AiCardStrings(ru = false)
        assertEquals("Подключить", ru.connect)
        assertEquals("Connect", en.connect)
        val connected = AiConnectionSummary("Gemini", "flash", 2, maskedKey = "AIza•••K2mP")
        assertEquals("Подключён Gemini (AIza•••K2mP). Доступны агент, перевод и субтитры. Ещё подключений: 2.", ru.description(connected))
        assertTrue(en.description(connected).startsWith("Gemini (AIza•••K2mP) is connected."))
        assertTrue(ru.description(AiConnectionSummary.None).contains("ключ"))
        assertEquals("Активен • Gemini", ru.active("Gemini"))
    }

    @Test
    fun `a key is shown only by its ends and a short one not at all`() {
        assertEquals("AIza•••K2mP", AiConnectionSummary.mask("  AIzaSyD-VetroGemini94xK2mP "))
        assertNull(AiConnectionSummary.mask("short-key"))
        assertNull(AiConnectionSummary.mask(""))
    }
}
