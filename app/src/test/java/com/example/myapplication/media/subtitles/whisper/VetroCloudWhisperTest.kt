package com.example.myapplication.media.subtitles.whisper

import com.example.myapplication.media.subtitles.cloud.CloudFailure
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class VetroCloudWhisperTest {
    @Test
    fun `request carries the audio, the job and the language only when known`() {
        val withLanguage = Json.parseToJsonElement(VetroCloudWhisper.buildBody("42|s1|e2", "QUJD", "ru")).jsonObject
        assertEquals("QUJD", withLanguage["audio"]?.jsonPrimitive?.content)
        assertEquals("42|s1|e2", withLanguage["job"]?.jsonPrimitive?.content)
        assertEquals("ru", withLanguage["language"]?.jsonPrimitive?.content)
        val auto = Json.parseToJsonElement(VetroCloudWhisper.buildBody("j", "QUJD", null)).jsonObject
        assertFalse("язык не задан — Whisper определяет сам", "language" in auto)
    }

    @Test
    fun `reply segments become cues with the detected language`() {
        val body = """{"text":"Привет. Как дела?","language":"ru","segments":[{"a":500,"b":2250,"x":"Привет."},{"a":3000,"b":5500,"x":"  Как дела? "},{"a":6000,"x":"без конца"},{"a":7000,"b":8000,"x":"  "}]}"""
        val result = VetroCloudWhisper.parse(body, 60_000)
        assertEquals("ru", result.language)
        assertEquals(listOf(SubtitleCue(500, 2250, "Привет."), SubtitleCue(3000, 5500, "Как дела?")), result.cues)
    }

    @Test
    fun `a reply without segments is one cue over the whole piece`() {
        val result = VetroCloudWhisper.parse("""{"text":" Hello ","language":"english"}""", 12_000)
        assertEquals(listOf(SubtitleCue(0, 12_000, "Hello")), result.cues)
        assertEquals("en", result.language)
        assertTrue(VetroCloudWhisper.parse("""{"text":" ","segments":[]}""", 5_000).cues.isEmpty())
    }

    @Test
    fun `a body that is not json is a server failure`() {
        try {
            VetroCloudWhisper.parse("<html>", 1000)
            fail("ожидалась ошибка")
        } catch (e: CloudWhisperException) {
            assertEquals(CloudFailure.SERVER, e.failure)
        }
    }
}
