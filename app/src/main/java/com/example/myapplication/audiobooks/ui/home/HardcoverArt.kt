package com.example.myapplication.audiobooks.ui.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.example.myapplication.audiobooks.data.CachedBook
import com.example.myapplication.utils.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val FACE = 320
private const val HEIGHT = 480
private const val SPINE = 80
private const val GAP = 2

/** One print shared by the stationary and flying book. Never keep the bitmap in ShelfMorph after disposal. */
@Composable
internal fun rememberHardcoverArt(book: CachedBook, index: Int): State<Bitmap?> {
    val context = LocalContext.current
    val title = book.title
    val url = book.coverUrl
    val art = remember(url, title, index) { mutableStateOf<Bitmap?>(null) }
    DisposableEffect(art) { onDispose { art.value = null } }
    LaunchedEffect(art) {
        val cover = url?.let {
            runSuspendCatching {
                val request = ImageRequest.Builder(context).data(it)
                    .size(FACE, HEIGHT).allowHardware(false).build()
                val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
                result?.image?.toBitmap()
            }.getOrNull()
        }
        art.value = withContext(Dispatchers.Default) {
            hardcoverAtlas(title, index, cover).also { it.prepareToDraw() }
        }
    }
    return art
}

internal fun hardcoverAtlas(title: String, index: Int, cover: Bitmap?): Bitmap {
    val bitmap = Bitmap.createBitmap(FACE + GAP + SPINE, HEIGHT, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val palette = placeholderStyleFor(title).palette
    canvas.drawColor(palette.card.toArgb())
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    if (cover != null) {
        // Same crop as CoverImage: centered on the board, aligned to the start on the spine.
        fun print(width: Int, center: Boolean) {
            val scale = maxOf(width.toFloat() / cover.width, HEIGHT.toFloat() / cover.height)
            val x = if (center) (width - cover.width * scale) / 2f else 0f
            val y = (HEIGHT - cover.height * scale) / 2f
            canvas.save()
            canvas.clipRect(0, 0, width, HEIGHT)
            canvas.drawBitmap(cover, null, RectF(x, y, x + cover.width * scale, y + cover.height * scale), paint)
            canvas.restore()
        }
        print(FACE, true)
        canvas.translate((FACE + GAP).toFloat(), 0f)
        print(SPINE, false)
    } else {
        paint.color = palette.line.toArgb()
        paint.textSize = 36f
        paint.typeface = Typeface.DEFAULT_BOLD
        val lines = StaticLayout.Builder.obtain(title, 0, title.length, paint, FACE - 48)
            .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(5)
            .setEllipsize(TextUtils.TruncateAt.END).build()
        canvas.save()
        canvas.translate(24f, (HEIGHT - lines.height) / 2f)
        lines.draw(canvas)
        canvas.restore()
        canvas.translate((FACE + GAP).toFloat(), 0f)
    }
    paint.color = 0xA8000000.toInt()
    canvas.drawRect(0f, 0f, SPINE.toFloat(), HEIGHT.toFloat(), paint)
    paint.color = 0xDDF4F2EE.toInt()
    paint.textAlign = Paint.Align.CENTER
    paint.typeface = Typeface.DEFAULT_BOLD
    paint.textSize = 22f
    canvas.drawText((index + 1).toString().padStart(2, '0'), SPINE / 2f, HEIGHT - 22f, paint)
    canvas.rotate(90f)
    paint.typeface = Typeface.SERIF
    paint.textSize = 30f
    paint.textAlign = Paint.Align.LEFT
    val spineTitle = TextUtils.ellipsize(title, paint, HEIGHT - 100f, TextUtils.TruncateAt.END)
    canvas.drawText(spineTitle.toString(), 34f, -SPINE / 2f - (paint.ascent() + paint.descent()) / 2f, paint)
    return bitmap
}