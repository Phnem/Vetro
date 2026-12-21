package com.example.myapplication.ui.support

import com.example.myapplication.ui.shared.mascot.ReminderClip
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Индекс WebP для напоминалки. У каждого кадра полное полотно и свой альфа-канал.
 * Разбираем один раз, чтобы перематывать по времени видимости шторки и на Android 8.
 */
internal class ReminderWebp(private val bytes: ByteArray) {
    private val offsets = IntArray(ReminderClip.LAST + 1)
    private val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

    init {
        require(tag(0) == "RIFF" && tag(8) == "WEBP" && tag(12) == "VP8X")
        require(data.getInt(16) == 10 && data.getInt(4) == bytes.size - 8)
        var pos = 30
        var frame = 0
        while (pos < bytes.size) {
            val length = data.getInt(pos + 4)
            require(length in 0..(bytes.size - pos - 8))
            if (tag(pos) == "ANMF") {
                require(frame < offsets.size && length >= 24)
                require(u24(pos + 8) == 0 && u24(pos + 11) == 0)
                require(u24(pos + 14) == u24(24) && u24(pos + 17) == u24(27))
                require(bytes[pos + 23].toInt() and 2 != 0 && tag(pos + 24) == "ALPH")
                offsets[frame++] = pos
            }
            pos += length + 8 + (length and 1)
        }
        require(frame == offsets.size && pos == bytes.size)
    }

    private fun tag(pos: Int) = String(bytes, pos, 4, Charsets.US_ASCII)
    private fun u24(pos: Int) = data.getInt(pos) and 0xffffff

    /** Статический WebP с теми же VP8X, ALPH и VP8. Сжатые данные не перекодируются. */
    fun frame(index: Int): ByteArray {
        val pos = offsets[index]
        val size = data.getInt(pos + 4) - 16
        val result = ByteArray(30 + size)
        bytes.copyInto(result, 0, 0, 30)
        result[20] = 0x10
        ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN).putInt(4, result.size - 8)
        return bytes.copyInto(result, 30, pos + 24, pos + 24 + size)
    }
}
