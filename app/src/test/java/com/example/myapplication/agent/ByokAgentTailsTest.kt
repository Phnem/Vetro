package com.example.myapplication.agent

import com.example.myapplication.data.ai.byok.AgentWire
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Хвосты BYOK-агента: карточки каталога на телефоне, подбор записей коллекции и картинки в запросе модели. */
class ByokAgentTailsTest {
    private fun obj(text: String) = Json.parseToJsonElement(text).jsonObject

    private val user = obj("""{"role":"user","content":"find Berserk"}""")
    private val assistantSearch = obj(
        """{"role":"assistant","content":null,"tool_calls":[{"id":"c1","type":"function","function":{"name":"search_catalog","arguments":"{\"query\":\"Berserk\"}"}}]}""",
    )
    private val searchResult = obj(
        """{"role":"tool","tool_call_id":"c1","name":"search_catalog","content":"{\"count\":2,\"items\":[{\"id\":\"A00000001\",\"kind\":\"anime\",\"ru\":\"Берсерк\",\"en\":\"Berserk\",\"year\":1997},{\"id\":\"A00000002\",\"kind\":\"anime\",\"en\":\"Berserk 2016\",\"year\":2016}]}"}""",
    )
    private val assistantShow = obj(
        """{"role":"assistant","content":null,"tool_calls":[{"id":"c2","type":"function","function":{"name":"show_titles","arguments":"{\"ids\":[\"A00000002\"]}"}}]}""",
    )

    @Test
    fun seen_items_come_from_this_question_only() {
        val old = obj("""{"role":"tool","tool_call_id":"c0","name":"search_catalog","content":"{\"items\":[{\"id\":\"A00000009\",\"kind\":\"anime\",\"en\":\"Old\"}]}"}""")
        val seen = ByokSurface.seenItems(listOf(old, user, assistantSearch, searchResult))
        assertEquals(listOf("A00000001", "A00000002"), seen.keys.toList())
    }

    @Test
    fun tool_name_falls_back_to_the_call_id() {
        val nameless = JsonObject(searchResult - "name")
        assertEquals(2, ByokSurface.seenItems(listOf(user, assistantSearch, nameless)).size)
    }

    @Test
    fun show_titles_rejects_ids_the_model_did_not_see() {
        val bad = ByokSurface.showTitles(listOf(user, assistantSearch, searchResult), obj("""{"ids":["A99999999"]}"""))
        assertEquals("unknown_ids", bad["error"]?.jsonPrimitive?.content)
        val mixed = ByokSurface.showTitles(listOf(user, assistantSearch, searchResult), obj("""{"ids":["A00000001","A99999999"]}"""))
        assertEquals(listOf("A00000001"), mixed["shown"]!!.jsonArray.map { it.jsonPrimitive.content })
        assertEquals(listOf("A99999999"), mixed["unknown"]!!.jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun surface_shows_the_chosen_title_with_actions() {
        val surface = ByokSurface.build(listOf(user, assistantSearch, searchResult, assistantShow), "https://api.example", "en", "s_1")
        assertNotNull(surface)
        val text = surface.toString()
        assertTrue(text.contains("https://api.example/covers/media/small/A00000002.avif"))
        assertTrue(!text.contains("A00000001.avif"))
        assertNotNull(AgentSurface.parse(surface!!))
    }

    @Test
    fun surface_without_a_choice_falls_back_to_all_seen_titles() {
        val surface = ByokSurface.build(listOf(user, assistantSearch, searchResult), "https://api.example", "ru", "s_2")!!
        val text = surface.toString()
        assertTrue(text.contains("A00000001.avif") && text.contains("A00000002.avif"))
        assertTrue(text.contains("Подробнее"))
    }

    @Test
    fun surface_is_absent_when_nothing_was_found() {
        assertNull(ByokSurface.build(listOf(user), "https://api.example", "en", "s_3"))
    }

    @Test
    fun collection_cards_open_the_entry_and_offer_keeping_one_of_duplicates() {
        val ask = obj("""{"role":"user","content":"duplicates"}""")
        val call = obj("""{"role":"assistant","content":null,"tool_calls":[{"id":"d1","type":"function","function":{"name":"find_duplicates","arguments":"{}"}}]}""")
        val result = obj(
            """{"role":"tool","tool_call_id":"d1","content":"{\"groups\":[[{\"id\":\"7\",\"title\":\"Naruto\",\"type\":\"anime\",\"status\":\"watching\"},{\"id\":\"8\",\"title\":\"Naruto TV\",\"type\":\"anime\"}]]}"}""",
        )
        val surface = ByokSurface.build(listOf(ask, call, result), "https://api.example", "en", "s_4")!!
        val text = surface.toString()
        assertTrue(text.contains("collection://7") && text.contains("collection://8"))
        assertTrue(text.contains("open_entry"))
        assertTrue(text.contains("Possible duplicates"))
        assertTrue(text.contains("Merge duplicates"))
    }

    @Test
    fun reply_language_ignores_quoted_titles() {
        assertEquals("ru", ByokSurface.replyLanguage("Нашёл \"One Piece\" в каталоге"))
        assertEquals("en", ByokSurface.replyLanguage("Found it"))
        assertNull(ByokSurface.replyLanguage("12345"))
    }

    @Test
    fun catalog_fields_use_the_model_names_and_exact_match_goes_first() {
        val a = ByokCatalog.titleFields(obj("""{"id":"A1","kind":"anime","en":"Berserk of Gluttony","ro":"","y":2023}"""))
        val b = ByokCatalog.titleFields(obj("""{"id":"A2","kind":"anime","en":"Berserk","y":1997}"""))
        assertEquals(2023, a["year"]!!.jsonPrimitive.content.toInt())
        assertTrue("romaji" !in a)
        val ordered = ByokCatalog.exactFirst(listOf(a, b), "berserk")
        assertEquals("A2", ordered.first()["id"]!!.jsonPrimitive.content)
    }

    // --- картинки ---

    private val pixel = "iVBORw0KGgo="
    private val withImage = obj(
        """{"role":"user","content":"what is this","attachments":[{"kind":"image","mime":"image/jpeg","data_b64":"$pixel"}]}""",
    )

    @Test
    fun openai_image_goes_as_image_url_part_for_vision_models_only() {
        val on = AgentWire.openAiMessages("sys", listOf(withImage), vision = true)
        val content = on[1].jsonObject["content"]!!.jsonArray
        assertEquals("image_url", content[1].jsonObject["type"]!!.jsonPrimitive.content)
        assertTrue(content[1].toString().contains("data:image/jpeg;base64,$pixel"))

        val off = AgentWire.openAiMessages("sys", listOf(withImage), vision = false)
        assertTrue(off[1].jsonObject["content"]!!.jsonPrimitive.content.contains("not available"))
    }

    @Test
    fun only_the_current_question_carries_images() {
        val later = obj("""{"role":"user","content":"and now?"}""")
        val out = AgentWire.openAiMessages("sys", listOf(withImage, later), vision = true)
        assertTrue(out[1].jsonObject["content"] !is JsonArray)
    }

    @Test
    fun anthropic_image_is_a_base64_source_block_and_bad_data_is_dropped() {
        val out = AgentWire.anthropicMessages(listOf(withImage), vision = true)
        val first = out[0].jsonObject["content"]!!.jsonArray[0].jsonObject
        assertEquals("image", first["type"]!!.jsonPrimitive.content)
        assertEquals("image/jpeg", first["source"]!!.jsonObject["media_type"]!!.jsonPrimitive.content)

        val bad = obj("""{"role":"user","content":"x","attachments":[{"kind":"image","mime":"image/svg+xml","data_b64":"$pixel"},{"kind":"image","mime":"image/png","data_b64":"not base64!"}]}""")
        assertEquals(0, AgentWire.images(bad).size)
    }
}
