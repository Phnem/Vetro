package com.example.myapplication.agent

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Чтение того, что пользователь выбрал в системном выборе, в готовое вложение. Размеры подогнаны под лимиты сервера
 * ([AgentAttachments]): картинку уменьшаем и пережимаем в JPEG до тех пор, пока base64 не влезет, файл режем по знакам.
 * Возвращает null, если выбранное не прочиталось или не подходит: вызывающий скажет об этом строкой.
 */
internal object AgentAttachmentReader {
    private const val MAX_SIDE = 1280
    private const val MAX_FILE_BYTES = 400_000
    private val qualities = intArrayOf(82, 70, 58, 46)

    suspend fun image(resolver: ContentResolver, uri: Uri): AgentAttachment.Image? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight)
            }
            val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return@runCatching null
            val bitmap = fit(decoded)
            for (quality in qualities) {
                val out = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                val encoded = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                if (encoded.length <= AgentAttachments.IMAGE_BASE64_CHARS) return@runCatching AgentAttachment.Image("image/jpeg", encoded)
            }
            null
        }.getOrNull()
    }

    suspend fun file(resolver: ContentResolver, uri: Uri, name: String?): AgentAttachment.File? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = resolver.openInputStream(uri)?.use { it.readNBytes(MAX_FILE_BYTES) } ?: return@runCatching null
            val text = bytes.toString(Charsets.UTF_8).replace("\u0000", "").take(AgentAttachments.FILE_CHARS)
            if (text.isBlank()) null else AgentAttachment.File(name?.take(120), text)
        }.getOrNull()
    }

    /** Степень двойки, при которой длинная сторона не меньше [MAX_SIDE]: так декодирование не держит в памяти полный кадр. */
    internal fun sampleSize(width: Int, height: Int): Int {
        var sample = 1
        while (maxOf(width, height) / (sample * 2) >= MAX_SIDE) sample *= 2
        return sample
    }

    private fun fit(bitmap: Bitmap): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= MAX_SIDE) return bitmap
        val scale = MAX_SIDE.toFloat() / longest
        return Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true)
    }
}
