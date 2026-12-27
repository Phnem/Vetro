package com.example.myapplication.audiobooks.narration

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.SequenceInputStream
import java.util.Collections

/** Моно PCM 16 бит → AAC-LC в M4A. 64 кбит/с для речи: около 29 МБ на час. */
class AacChapterEncoder : ChapterEncoder {

    override fun encode(pcm: List<File>, sampleRate: Int, out: File) {
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, BIT_RATE)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, BUFFER)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        var muxer: MediaMuxer? = null
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            SequenceInputStream(Collections.enumeration(pcm.map { FileInputStream(it) })).use { input ->
                drain(codec, muxer, input, sampleRate)
            }
        } finally {
            runCatching { codec.stop() }
            codec.release()
            runCatching { muxer?.release() }
        }
    }

    private fun drain(codec: MediaCodec, muxer: MediaMuxer, input: InputStream, sampleRate: Int) {
        val info = MediaCodec.BufferInfo()
        val chunk = ByteArray(BUFFER)
        var samples = 0L
        var track = -1
        var inputDone = false
        while (true) {
            if (!inputDone) {
                val index = codec.dequeueInputBuffer(TIMEOUT_US)
                if (index >= 0) {
                    val buffer = codec.getInputBuffer(index)!!
                    buffer.clear()
                    // Целое число 16-битных сэмплов.
                    val want = minOf(chunk.size, buffer.remaining()) and 1.inv()
                    var filled = 0
                    while (filled < want) {
                        val read = input.read(chunk, filled, want - filled)
                        if (read < 0) break
                        filled += read
                    }
                    val timeUs = samples * 1_000_000 / sampleRate
                    if (filled == 0) {
                        codec.queueInputBuffer(index, 0, 0, timeUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        buffer.put(chunk, 0, filled)
                        codec.queueInputBuffer(index, 0, filled, timeUs, 0)
                        samples += filled / 2
                    }
                }
            }
            val index = codec.dequeueOutputBuffer(info, TIMEOUT_US)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = muxer.addTrack(codec.outputFormat)
                muxer.start()
            } else if (index >= 0) {
                val buffer = codec.getOutputBuffer(index)!!
                // Служебные данные кодека уже в формате дорожки.
                if (info.size > 0 && track >= 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    muxer.writeSampleData(track, buffer, info)
                }
                codec.releaseOutputBuffer(index, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
        check(track >= 0) { "The encoder produced no audio" }
        muxer.stop()
    }

    private companion object {
        const val BIT_RATE = 64_000
        const val BUFFER = 16 * 1024
        const val TIMEOUT_US = 10_000L
    }
}
