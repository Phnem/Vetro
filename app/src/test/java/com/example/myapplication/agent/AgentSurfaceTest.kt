package com.example.myapplication.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentSurfaceTest {
    private fun surface(components: String) = Json.parseToJsonElement(
        """{"id":"s_1","messages":[
            {"version":"v0.9","createSurface":{"surfaceId":"s_1","catalogId":"x"}},
            {"version":"v0.9","updateComponents":{"surfaceId":"s_1","components":$components}}]}""",
    ) as JsonObject

    @Test fun serverCardsBecomeATreeOfRowsWithCoverAndTexts() {
        val tree = AgentSurface.parse(surface("""[
            {"id":"root","component":"Column","children":["card0"]},
            {"id":"card0","component":"Card","child":"row0"},
            {"id":"row0","component":"Row","children":["img0","col0"],"align":"center"},
            {"id":"img0","component":"Image","url":"https://api.vetrostudio.bid/covers/media/small/A00000050.avif","variant":"smallFeature"},
            {"id":"col0","component":"Column","children":["title0","meta0"]},
            {"id":"title0","component":"Text","text":"Блич","variant":"h5"},
            {"id":"meta0","component":"Text","text":"Аниме · 2004","variant":"caption"}]"""))

        val expected = SurfaceNode.Column(listOf(SurfaceNode.Card(SurfaceNode.Row(listOf(
            SurfaceNode.Image("https://api.vetrostudio.bid/covers/media/small/A00000050.avif", small = true),
            SurfaceNode.Column(listOf(SurfaceNode.Text("Блич", TextVariant.Title), SurfaceNode.Text("Аниме · 2004", TextVariant.Caption))),
        ), centered = true))))
        assertEquals(expected, tree)
    }

    @Test fun unknownComponentsAndUnsafeImagesAreDropped() {
        val tree = AgentSurface.parse(surface("""[
            {"id":"root","component":"Column","children":["a","b","c","d"]},
            {"id":"a","component":"Video","url":"https://x"},
            {"id":"b","component":"Image","url":"http://insecure/x.png"},
            {"id":"c","component":"Image","url":"file:///sdcard/x.png"},
            {"id":"d","component":"Text","text":"Hello"}]"""))

        assertEquals(SurfaceNode.Column(listOf(SurfaceNode.Text("Hello", TextVariant.Body))), tree)
    }

    private val cardWithButtons = """[
        {"id":"root","component":"Column","children":["card0"]},
        {"id":"card0","component":"Card","child":"body0"},
        {"id":"body0","component":"Column","children":["title0","acts0"]},
        {"id":"title0","component":"Text","text":"Блич"},
        {"id":"acts0","component":"Row","children":["details0","add0"],"align":"center"},
        {"id":"details0","component":"Button","child":"details0t","variant":"borderless","action":{"event":{"name":"ask","context":{"text":"Расскажи про Блич (A00000050)"}}}},
        {"id":"details0t","component":"Text","text":"Подробнее"},
        {"id":"add0","component":"Button","child":"add0t","variant":"primary","action":{"event":{"name":"ask","context":{"text":"Добавь Блич (A00000050) в мою коллекцию"}}}},
        {"id":"add0t","component":"Text","text":"В коллекцию"}]"""

    @Test fun buttonsCarryTheirLabelVariantAndAskText() {
        val tree = AgentSurface.parse(surface(cardWithButtons)) as SurfaceNode.Column
        val body = (tree.children.single() as SurfaceNode.Card).child as SurfaceNode.Column
        val row = body.children[1] as SurfaceNode.Row
        assertTrue(row.centered)
        assertEquals(
            listOf(
                SurfaceNode.Button("Подробнее", primary = false, SurfaceAction("ask", mapOf("text" to "Расскажи про Блич (A00000050)"))),
                SurfaceNode.Button("В коллекцию", primary = true, SurfaceAction("ask", mapOf("text" to "Добавь Блич (A00000050) в мою коллекцию"))),
            ),
            row.children,
        )
    }

    @Test fun brokenButtonsAreDroppedAndLongActionTextIsCut() {
        val long = "x".repeat(900)
        val tree = AgentSurface.parse(surface("""[
            {"id":"root","component":"Column","children":["noAction","noLabel","badEvent","nonString","long","cycle"]},
            {"id":"noAction","component":"Button","child":"t"},
            {"id":"noLabel","component":"Button","child":"missing","action":{"event":{"name":"ask"}}},
            {"id":"badEvent","component":"Button","child":"t","action":{"event":{"name":""}}},
            {"id":"nonString","component":"Button","child":"t","action":{"event":{"name":"ask","context":{"n":5,"text":"ok"}}}},
            {"id":"long","component":"Button","child":"t","action":{"event":{"name":"ask","context":{"text":"$long"}}}},
            {"id":"cycle","component":"Button","child":"cycle","action":{"event":{"name":"ask"}}},
            {"id":"t","component":"Text","text":"Go"}]""")) as SurfaceNode.Column

        val buttons = tree.children.filterIsInstance<SurfaceNode.Button>()
        assertEquals(2, buttons.size)
        assertEquals("нестроковый контекст отбрасывается", mapOf("text" to "ok"), buttons[0].action.context)
        assertEquals(600, buttons[1].action.context.getValue("text").length)
    }

    @Test fun unknownEventsAreParsedButOnlyAskIsActedOn() {
        val tree = AgentSurface.parse(surface("""[
            {"id":"root","component":"Column","children":["b"]},
            {"id":"b","component":"Button","child":"t","action":{"event":{"name":"openUrl","context":{"url":"https://evil"}}}},
            {"id":"t","component":"Text","text":"Open"}]""")) as SurfaceNode.Column
        val button = tree.children.single() as SurfaceNode.Button
        assertEquals("openUrl", button.action.name)
        assertTrue(button.action.name != SurfaceAction.ASK)
    }

    @Test fun cyclesMissingRootAndHugeSurfacesGiveNothingInsteadOfLooping() {
        assertEquals(
            SurfaceNode.Column(emptyList()),
            AgentSurface.parse(surface("""[{"id":"root","component":"Column","children":["root"]}]""")),
        )
        assertNull(AgentSurface.parse(surface("""[{"id":"other","component":"Text","text":"x"}]""")))
        assertNull(AgentSurface.parse(Json.parseToJsonElement("""{"id":"s","messages":[]}""") as JsonObject))
        val many = (0..200).joinToString(",", "[", "]") { """{"id":"c$it","component":"Divider"}""" }
        assertNull(AgentSurface.parse(surface(many)))
    }
}
