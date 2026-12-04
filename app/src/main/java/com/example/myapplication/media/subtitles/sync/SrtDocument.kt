package com.example.myapplication.media.subtitles.sync

import com.example.myapplication.media.remote.proxy.SubtitleFormats
import com.example.myapplication.media.subtitles.cloud.CloudCue
import com.example.myapplication.media.subtitles.cloud.CloudSrt
import com.example.myapplication.media.subtitles.whisper.SubtitleCue

private val TIME_LINE = Regex(
    """(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})""",
)

/**
 * Реплики из SRT (или WebVTT: переводится в SRT). Терпит BOM, CRLF, пропущенные номера и мусор между
 * блоками; блок без времени пропускает. Порядок сохраняется как в файле.
 */
fun parseSubtitleCues(text: String): List<SubtitleCue> {
    val srt = SubtitleFormats.run { if (isVtt(text)) vttToSrt(text) else text }
    val lines = srt.trimStart(Char(0xFEFF)).replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val cues = ArrayList<SubtitleCue>()
    var i = 0
    while (i < lines.size) {
        val match = TIME_LINE.find(lines[i])
        if (match == null) {
            i++
            continue
        }
        val g = match.groupValues
        val body = StringBuilder()
        i++
        while (i < lines.size && lines[i].isNotBlank()) {
            if (body.isNotEmpty()) body.append('\n')
            body.append(lines[i])
            i++
        }
        cues += SubtitleCue(time(g[1], g[2], g[3], g[4]), time(g[5], g[6], g[7], g[8]), body.toString())
    }
    return cues
}

private fun time(h: String, m: String, s: String, ms: String): Long =
    h.toLong() * 3_600_000 + m.toLong() * 60_000 + s.toLong() * 1000 + ms.padEnd(3, '0').toLong()

/** SRT из реплик с исправленным временем: реплики, ушедшие целиком в минус, отбрасываются. */
fun SyncCorrection.applyTo(cues: List<SubtitleCue>): String {
    val moved = cues.mapNotNull { cue ->
        val end = map(cue.endMs)
        if (end <= 0) null else CloudCue(map(cue.startMs).coerceAtLeast(0), end, cue.text)
    }
    return CloudSrt.encode(moved)
}
