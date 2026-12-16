package com.example.myapplication.reader.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Отрисовка страниц PDF системным рендерером: сканы не перевёрстываются, читалка показывает страницы как есть. */
class PdfPageRenderer(file: File) : Closeable {
    private val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = try {
        PdfRenderer(descriptor)
    } catch (e: Exception) {
        descriptor.close()
        throw e
    }
    private val lock = Mutex() // PdfRenderer держит открытой только одну страницу
    @Volatile private var closed = false
    private var released = false

    val pageCount: Int = renderer.pageCount

    suspend fun render(page: Int, widthPx: Int): Bitmap? = lock.withLock {
        try {
            withContext(Dispatchers.IO) {
                if (closed || page !in 0 until pageCount || widthPx <= 0) return@withContext null
                renderer.openPage(page).use { source ->
                    val width = widthPx.coerceAtMost(MAX_SIDE)
                    val height = (width.toLong() * source.height / source.width.coerceAtLeast(1)).toInt().coerceIn(1, MAX_SIDE)
                    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE) // у страницы PDF нет своего фона
                    source.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
        } finally {
            if (closed) release()
        }
    }

    /** Закрыть во время отрисовки нельзя: PdfRenderer бросает исключение. Тогда закроет сама отрисовка, когда закончит. */
    override fun close() {
        closed = true
        if (lock.tryLock()) {
            try {
                release()
            } finally {
                lock.unlock()
            }
        }
    }

    private fun release() {
        if (released) return
        released = true
        renderer.close()
        descriptor.close()
    }

    private companion object {
        const val MAX_SIDE = 4096
    }
}
