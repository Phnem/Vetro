package com.example.myapplication.audiobooks.ui.home

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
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
import androidx.core.graphics.ColorUtils
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.example.myapplication.audiobooks.data.CachedBook
import com.example.myapplication.utils.runSuspendCatching
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal const val FACE = 320
private const val HEIGHT = 480
private const val SPINE = 80
internal const val GAP = 2

// The cover is 104 dp wide and the atlas face 320 px, so one dp is about three atlas pixels.
private const val FOLD_X = 27f
private const val FRAME_LEFT = 40f
private const val FRAME_RIGHT = 286f
private const val FRAME_TOP = 40f
private const val FRAME_BOTTOM = 440f

private val Cream = 0xFFE8DFD1.toInt()
private val Gold = 0xFFC9A24B.toInt()

/** Quiet book-cloth colours for covers that have no print. The same title always gets the same one. */
private val Cloth = intArrayOf(
    0xFFB86A4B.toInt(), // terracotta
    0xFF58705E.toInt(), // sage
    0xFF4D607F.toInt(), // dusty blue
    0xFF7C5063.toInt(), // plum
    0xFF8A7650.toInt(), // khaki
    0xFF424B57.toInt(), // graphite
)

internal fun clothFor(title: String): Int = Cloth[Math.floorMod(title.hashCode(), Cloth.size)]

/** Atlases of books without a print are cheap to rebuild but visible when they pop in: keep a few. */
private val bareAtlases = object : android.util.LruCache<String, Bitmap>(10 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

private val solids = HashMap<Int, Bitmap>()

/** One flat colour for the first frames, before the real print is ready. The shape stays the same. */
internal fun atlasFallback(book: CachedBook): Bitmap {
    val color = if (book.coverUrl == null) clothFor(book.title) else placeholderStyleFor(book.title).palette.card.toArgb()
    return synchronized(solids) {
        solids.getOrPut(color) { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply { eraseColor(color) } }
    }
}

internal val clothTile: Bitmap by lazy {
    // Faint flecks and a coarse weave: about 3-7 % alpha over whatever lies beneath.
    val tile = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
    val random = java.util.Random(7)
    for (y in 0 until 64) for (x in 0 until 64) {
        val value = if (random.nextBoolean()) 255 else 0
        val weave = if (x % 4 == 0 || y % 4 == 0) 4 else 0
        tile.setPixel(x, y, Color.argb(8 + random.nextInt(8) + weave, value, value, value))
    }
    tile
}

/** One print shared by the stationary and flying book. Never keep the bitmap in ShelfMorph after disposal. */
@Composable
internal fun rememberHardcoverArt(book: CachedBook, index: Int, matte: Boolean = false): State<Bitmap?> {
    val context = LocalContext.current
    val title = book.title
    val author = book.authors.firstOrNull()
    val url = book.coverUrl
    val cacheKey = if (url == null) "$title|$author|$index|$matte" else null
    val art = remember(url, title, index, matte) { mutableStateOf(cacheKey?.let(bareAtlases::get)) }
    DisposableEffect(art) { onDispose { art.value = null } }
    LaunchedEffect(art) {
        if (art.value != null) return@LaunchedEffect
        val cover = url?.let {
            runSuspendCatching {
                val request = ImageRequest.Builder(context).data(it)
                    .size(FACE, HEIGHT).allowHardware(false).build()
                val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult
                result?.image?.toBitmap()
            }.getOrNull()
        }
        art.value = withContext(Dispatchers.Default) {
            hardcoverAtlas(title, index, cover, author, matte).also {
                it.prepareToDraw()
                if (cacheKey != null && cover == null) bareAtlases.put(cacheKey, it)
            }
        }
    }
    return art
}

internal fun hardcoverAtlas(title: String, index: Int, cover: Bitmap?, author: String? = null, matte: Boolean = false): Bitmap {
    val bitmap = Bitmap.createBitmap(FACE + GAP + SPINE, HEIGHT, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val palette = placeholderStyleFor(title).palette
    val cloth = clothFor(title)
    canvas.drawColor(if (cover != null) palette.card.toArgb() else cloth)
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    if (cover != null) {
        val scale = maxOf(FACE.toFloat() / cover.width, HEIGHT.toFloat() / cover.height)
        val x = (FACE - cover.width * scale) / 2f
        val y = (HEIGHT - cover.height * scale) / 2f
        canvas.drawBitmap(cover, null, RectF(x, y, FACE - x, HEIGHT - y), paint)
    } else {
        drawBareFace(canvas, paint, title, author, cloth)
    }

    // Bind the board separately: a recessed joint, a narrow raised lip and a soft edge.
    // This also supplies the relief on devices without RuntimeShader.
    paint.shader = LinearGradient(
        0f, 0f, 22f, 0f,
        intArrayOf(0x8C000000.toInt(), 0x28FFFFFF, 0x07000000, 0x26000000,
            0x85000000.toInt(), 0x40000000, 0x22FFFFFF, Color.TRANSPARENT),
        floatArrayOf(0f, .12f, .26f, .42f, .57f, .65f, .76f, 1f),
        Shader.TileMode.CLAMP,
    )
    canvas.drawRect(0f, 0f, 22f, HEIGHT.toFloat(), paint)
    paint.shader = null

    // The scored fold of the board, a few dp from the spine: a dark crease and a faint lit edge beside it.
    paint.color = Color.argb(64, 0, 0, 0)
    canvas.drawRect(FOLD_X, 0f, FOLD_X + 3f, HEIGHT.toFloat(), paint)
    paint.color = Color.argb(18, 255, 255, 255)
    canvas.drawRect(FOLD_X + 3f, 0f, FOLD_X + 6f, HEIGHT.toFloat(), paint)

    // A continuous cloth field, including the unlettered two-pixel strip sampled edge-on.
    val binding = if (cover != null) bindingColor(cover, palette.card.toArgb()) else ColorUtils.blendARGB(cloth, Color.BLACK, 0.14f)
    paint.color = binding
    canvas.drawRect(FACE.toFloat(), 0f, bitmap.width.toFloat(), HEIGHT.toFloat(), paint)
    if (matte) {
        // Ткань на корешке: ровное зерно вместо гладкой заливки.
        paint.shader = BitmapShader(clothTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        paint.color = Color.WHITE
        canvas.drawRect(FACE.toFloat(), 0f, bitmap.width.toFloat(), HEIGHT.toFloat(), paint)
        paint.shader = null
    }
    canvas.save()
    canvas.translate((FACE + GAP).toFloat(), 0f)
    drawSpineLabel(canvas, paint, title, author, index, ColorUtils.blendARGB(Cream, binding, 0.14f))
    canvas.restore()

    // Cloth grain only where the cloth is bare: a printed cover keeps its picture untouched.
    if (cover == null) {
        paint.shader = BitmapShader(clothTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        paint.color = Color.WHITE
        canvas.drawRect(0f, 0f, bitmap.width.toFloat(), HEIGHT.toFloat(), paint)
        paint.shader = null
    }
    return bitmap
}

/** A book without a print: cloth, an embossed frame, golden concentric rings, title and author. */
private fun drawBareFace(canvas: Canvas, paint: TextPaint, title: String, author: String?, cloth: Int) {
    val text = ColorUtils.blendARGB(Cream, cloth, 0.14f)
    val centerX = (FRAME_LEFT + FRAME_RIGHT) / 2f

    // Blind-stamped frame: only a hair lighter than the cloth, like pressed leather.
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 3f
    paint.color = ColorUtils.setAlphaComponent(text, 38)
    canvas.drawRoundRect(RectF(FRAME_LEFT, FRAME_TOP, FRAME_RIGHT, FRAME_BOTTOM), 8f, 8f, paint)

    // Gilded rings. Each is pressed in first (dark offset) and then gilded.
    for ((i, radius) in floatArrayOf(30f, 52f, 74f, 96f).withIndex()) {
        val alpha = 220 - i * 30
        paint.strokeWidth = 3f
        paint.color = Color.argb(70, 0, 0, 0)
        canvas.drawCircle(centerX + 2f, 156f + 2f, radius, paint)
        paint.color = ColorUtils.setAlphaComponent(Gold, alpha)
        canvas.drawCircle(centerX, 156f, radius, paint)
        paint.strokeWidth = 1f
        paint.color = Color.argb(46, 255, 255, 255)
        canvas.drawCircle(centerX - 1f, 156f - 1f, radius, paint)
    }
    paint.style = Paint.Style.FILL

    val width = (FRAME_RIGHT - FRAME_LEFT - 44f).toInt()
    paint.color = text
    paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    paint.textSize = 34f
    val lines = StaticLayout.Builder.obtain(title, 0, title.length, paint, width)
        .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(3)
        .setEllipsize(TextUtils.TruncateAt.END).build()
    canvas.save()
    canvas.translate(centerX - width / 2f, 292f)
    lines.draw(canvas)
    canvas.restore()

    if (!author.isNullOrBlank()) {
        paint.color = ColorUtils.setAlphaComponent(text, 200)
        paint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        paint.textSize = 22f
        paint.textAlign = Paint.Align.CENTER
        val name = TextUtils.ellipsize(author, paint, width.toFloat(), TextUtils.TruncateAt.END)
        val y = minOf(292f + lines.height + 40f, FRAME_BOTTOM - 28f)
        canvas.drawText(name.toString(), centerX, y, paint)
        paint.textAlign = Paint.Align.LEFT
    }
}

/** Number at the foot and "title, author" along the spine, in an ordinary sans, tinted by the binding. */
private fun drawSpineLabel(canvas: Canvas, paint: TextPaint, title: String, author: String?, index: Int, color: Int) {
    paint.color = ColorUtils.setAlphaComponent(color, 180)
    paint.textAlign = Paint.Align.CENTER
    paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    paint.textSize = 20f
    canvas.drawText((index + 1).toString().padStart(2, '0'), SPINE / 2f, HEIGHT - 22f, paint)
    canvas.rotate(90f)
    paint.textAlign = Paint.Align.LEFT
    val room = HEIGHT - 100f
    paint.color = color
    paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    paint.textSize = 28f
    val name = TextUtils.ellipsize(title, paint, room, TextUtils.TruncateAt.END).toString()
    if (author.isNullOrBlank()) {
        canvas.drawText(name, 34f, -SPINE / 2f - (paint.ascent() + paint.descent()) / 2f, paint)
    } else {
        canvas.drawText(name, 34f, -SPINE / 2f - 2f, paint)
        paint.color = ColorUtils.setAlphaComponent(color, 205)
        paint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        paint.textSize = 19f
        canvas.drawText(TextUtils.ellipsize(author, paint, room, TextUtils.TruncateAt.END).toString(), 34f, -SPINE / 2f + 22f, paint)
    }
}

// Average a small filtered swatch. Keep a hue even on dark art and enough contrast for the title.
private fun bindingColor(cover: Bitmap?, fallback: Int): Int {
    val sample = cover?.let { Bitmap.createScaledBitmap(it, 8, 8, true) }
    var r = 0
    var g = 0
    var b = 0
    for (y in 0..7) for (x in 0..7) {
        val rgb = sample?.getPixel(x, y) ?: fallback
        r += Color.red(rgb)
        g += Color.green(rgb)
        b += Color.blue(rgb)
    }
    return Color.rgb(23 + r / 160, 23 + g / 160, 25 + b / 160)
}
