package com.example.myapplication.audiobooks.ui

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverTintTest {
    private fun hueOf(c: Color): Float {
        val hi = maxOf(c.red, c.green, c.blue)
        val lo = minOf(c.red, c.green, c.blue)
        val d = hi - lo
        val h = when (hi) {
            c.red -> 60f * (((c.green - c.blue) / d) % 6f)
            c.green -> 60f * ((c.blue - c.red) / d + 2f)
            else -> 60f * ((c.red - c.green) / d + 4f)
        }
        return if (h < 0f) h + 360f else h
    }

    @Test
    fun grayAndNearBlackCoversGiveNeutralWhite() {
        assertEquals(Color.White, coverKeylineTint(0x808080))
        assertEquals(Color.White, coverKeylineTint(0x0A0A0A))
    }

    @Test
    fun darkBlueCoverStaysBlueButBright() {
        val tint = coverKeylineTint(0x1B2A6B)
        assertEquals(230f, hueOf(tint), 6f)
        assertTrue(tint.blue > 0.9f)
    }

    @Test
    fun redCoverStaysRedNotOrange() {
        val h = hueOf(coverKeylineTint(0xA01010))
        assertTrue("hue $h", h < 8f || h > 352f)
    }
}
