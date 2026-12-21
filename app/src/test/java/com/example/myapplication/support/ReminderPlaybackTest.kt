package com.example.myapplication.support

import com.example.myapplication.ui.shared.mascot.ReminderClip
import com.example.myapplication.ui.support.ReminderWebp
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderPlaybackTest {
    @Test
    fun wickWebp() = checkFrames("wick_rain", 880, 584)

    @Test
    fun jotaroWebp() = checkFrames("jotaro", 944, 536)

    @Test
    fun elricWebp() = checkFrames("elric", 944, 536)

    @Test
    fun neoWebp() = checkFrames("neo", 944, 536)

    private fun checkFrames(name: String, width: Int, height: Int) {
        val bytes = File("src/main/res/raw/$name.webp").readBytes()
        val clip = ReminderWebp(bytes)
        val source = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var elapsed = 0
        var index = 0
        var pos = 12
        while (pos < bytes.size) {
            if (String(bytes, pos, 4, Charsets.US_ASCII) == "ANMF") {
                elapsed += source.getInt(pos + 20) and 0xffffff
                val image = clip.frame(index++)
                val header = ByteBuffer.wrap(image).order(ByteOrder.LITTLE_ENDIAN)
                assertEquals(image.size - 8, header.getInt(4))
                assertEquals(0x10, image[20].toInt())
                assertEquals(width, (header.getInt(24) and 0xffffff) + 1)
                assertEquals(height, (header.getInt(27) and 0xffffff) + 1)
                val alphaSize = header.getInt(34)
                assertEquals("VP8 ", String(image, 38 + alphaSize + (alphaSize and 1), 4, Charsets.US_ASCII))
                assertTrue(kotlin.math.abs(elapsed - index * 1000f / ReminderClip.FPS) <= 0.51f)
            }
            val size = source.getInt(pos + 4)
            pos += 8 + size + (size and 1)
        }
        assertEquals(187, index)
        assertEquals(7792, elapsed)
    }

    @Test
    fun wickSkipsRepeatedSip() = checkTimeline(ReminderClip.Wick, 19)

    @Test
    fun jotaroKeepsTheJumpAndReturnsToTheStartingPose() {
        val clip = ReminderClip.Jotaro
        checkTimeline(clip, 0)
        assertEquals(clip.coffeeTime(ReminderClip.START), clip.coffeeTime(clip.finish), 0.0001f)
    }

    @Test
    fun elricStartsWithTheCupDownAndReturnsToTheSamePose() {
        val clip = ReminderClip.Elric
        checkTimeline(clip, 0)
        assertEquals(5.545f, clip.coffeeTime(ReminderClip.START), 0.0001f)
        assertEquals(5.545f, clip.coffeeTime(clip.finish), 0.0001f)
    }

    @Test
    fun neoPlaysFromTheFirstFrameAndReturnsToTheSamePose() {
        val clip = ReminderClip.Neo
        checkTimeline(clip, 0)
        assertEquals(clip.coffeeTime(ReminderClip.START), clip.coffeeTime(clip.finish), 0.0001f)
    }

    private fun checkTimeline(clip: ReminderClip, first: Int) {
        assertEquals(5.69f, clip.coffeeTime(3f), 0.0001f)
        assertEquals(0f, clip.reveal(3f), 0f)
        assertEquals(first, clip.frame(3f))
        assertEquals(1f, clip.reveal(ReminderClip.START), 0.0001f)
        assertEquals(1f, clip.reveal(clip.finish), 0.0001f)
        assertEquals(0f, clip.reveal(clip.end), 0.0001f)
        assertEquals(1f, clip.coffeeTime(13f) - clip.coffeeTime(12f), 0.0001f)
        for (hz in listOf(60, 90, 120)) {
            val frames = (3 * hz..12 * hz).map { clip.frame(it.toFloat() / hz) }
            assertEquals((first..186).toList(), frames.distinct())
        }
    }
}
