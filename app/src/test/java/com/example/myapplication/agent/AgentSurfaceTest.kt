package com.example.myapplication.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
