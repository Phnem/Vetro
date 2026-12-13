package com.example.myapplication.media.download

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadPercentTest {

    @Test
    fun `single download keeps its own percent`() {
        assertEquals(45, overallDownloadPercent(listOf(45)))
    }

    @Test
    fun `season counts finished episodes as full and queued ones as empty`() {
        assertEquals(50, overallDownloadPercent(listOf(50, 50), finished = 1, queued = 1))
        assertEquals(75, overallDownloadPercent(listOf(50), finished = 1))
    }

    @Test
    fun `nothing to download is zero`() {
        assertEquals(0, overallDownloadPercent(emptyList()))
    }
}
