package com.example.myapplication.media.ui

import com.example.myapplication.media.remote.RemoteTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteSubtitleOptionsTest {
    private val tracks = listOf(RemoteTrack(1, "Русские", "ru"), RemoteTrack(2, "English", "en"))

    @Test
    fun noTracksMeansNoMenu() {
        assertTrue(remoteSubtitleOptions(emptyList(), null, ru = true).isEmpty())
    }

    @Test
    fun offIsFirstAndSelectedWhenNothingIsActive() {
        val options = remoteSubtitleOptions(tracks, null, ru = true)
        assertEquals(3, options.size)
        assertTrue(options[0].isOff && options[0].isSelected)
        assertEquals("Выкл.", options[0].label)
        assertTrue(options.drop(1).none { it.isSelected })
    }

    @Test
    fun activeTrackIsMarkedAndOffIsNot() {
        val options = remoteSubtitleOptions(tracks, 2, ru = false)
        assertEquals("Off", options[0].label)
        assertTrue(!options[0].isSelected)
        assertTrue(options[2].isSelected)
        assertEquals(2L, remoteSubtitleId(options[2]))
    }

    @Test
    fun unknownActiveIdFallsBackToOff() {
        assertTrue(remoteSubtitleOptions(tracks, 99, ru = true)[0].isSelected)
    }

    @Test
    fun offHasNoTrackId() {
        assertNull(remoteSubtitleId(remoteSubtitleOptions(tracks, 1, ru = true)[0]))
    }
}
