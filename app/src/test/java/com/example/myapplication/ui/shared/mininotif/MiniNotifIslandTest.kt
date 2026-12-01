package com.example.myapplication.ui.shared.mininotif

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MiniNotifIslandTest {

    private val center = Rect(510f, 30f, 570f, 90f)
    private val corner = Rect(40f, 30f, 100f, 90f)

    private fun expand(hole: Rect?, width: Float = 600f) =
        islandExpanded(hole, width, 130f, screenWidth = 1080f, sideMargin = 33f, gap = 22f, fallbackTop = 40f)

    @Test
    fun `island starts exactly in the camera hole`() {
        assertEquals(IslandFrame(70f, 30f, 60f, 60f), islandSeed(corner, 1080f, 40f, 60f))
    }

    @Test
    fun `content stays below the camera and the island is centred`() {
        val frame = expand(corner)
        assertEquals(540f, frame.centerX, 0f)
        assertEquals(8f, frame.top, 0f)
        assertTrue(frame.top + frame.cameraZone >= corner.bottom)
        assertEquals(130f + frame.cameraZone, frame.height, 0f)
    }

    @Test
    fun `width fits the screen`() {
        assertEquals(1014f, expand(center, width = 4000f).width, 0f)
        assertEquals(104f, expand(center, width = 10f).width, 0f)
    }

    @Test
    fun `without a cutout it comes from the top edge`() {
        assertEquals(IslandFrame(540f, 40f, 60f, 60f), islandSeed(null, 1080f, 40f, 60f))
        val frame = expand(null)
        assertEquals(40f, frame.top, 0f)
        assertEquals(0f, frame.cameraZone, 0f)
    }

    @Test
    fun `a tall system rectangle is reduced to the hole in its middle`() {
        assertEquals(Rect(500f, 10f, 580f, 90f), squareHole(Rect(500f, 0f, 580f, 100f)))
        assertEquals(Rect(300f, 0f, 780f, 80f), squareHole(Rect(300f, 0f, 780f, 80f)))
    }
}
