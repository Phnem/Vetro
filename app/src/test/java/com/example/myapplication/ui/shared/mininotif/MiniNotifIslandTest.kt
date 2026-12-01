package com.example.myapplication.ui.shared.mininotif

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Test

class MiniNotifIslandTest {

    private fun expand(width: Float = 600f) =
        islandExpanded(width, 130f, screenWidth = 1080f, sideMargin = 33f)

    @Test
    fun `camera position sets the horizontal origin without changing seed size`() {
        val left = Rect(40f, 30f, 100f, 90f)
        val right = Rect(980f, 30f, 1040f, 90f)
        val wideCenter = Rect(390f, 30f, 690f, 90f)
        assertEquals(IslandFrame(70f, 60f, 60f), islandSeed(left, 1080f, 60f))
        assertEquals(IslandFrame(1010f, 60f, 60f), islandSeed(right, 1080f, 60f))
        assertEquals(IslandFrame(540f, 60f, 60f), islandSeed(wideCenter, 1080f, 60f))
    }

    @Test
    fun `expanded island is centred and matches its content size`() {
        assertEquals(IslandFrame(540f, 600f, 130f), expand())
    }

    @Test
    fun `width fits the screen`() {
        assertEquals(1014f, expand(width = 4000f).width, 0f)
        assertEquals(10f, expand(width = 10f).width, 0f)
    }

    @Test
    fun `the top stays taken until its holder lets go`() {
        val stack = Any()
        MiniNotif.holdTop(stack, true)
        MiniNotif.holdTop(stack, true)
        assertEquals(true, MiniNotif.topTaken)
        MiniNotif.holdTop(stack, false)
        assertEquals(false, MiniNotif.topTaken)
    }

    @Test
    fun `without a cutout the seed is centred`() {
        assertEquals(IslandFrame(540f, 60f, 60f), islandSeed(null, 1080f, 60f))
    }

    @Test
    fun `a tall system rectangle is reduced to the hole in its middle`() {
        assertEquals(Rect(500f, 10f, 580f, 90f), squareHole(Rect(500f, 0f, 580f, 100f)))
        assertEquals(Rect(300f, 0f, 780f, 80f), squareHole(Rect(300f, 0f, 780f, 80f)))
    }
}
