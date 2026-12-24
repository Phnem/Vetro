package com.example.myapplication.audiobooks.ui.home

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.phnem.vetro.R
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.sin

internal val LocalBookMesh = compositionLocalOf<HardcoverMesh?> { null }

private var loadedMesh: HardcoverMesh? = null

@Composable
internal fun rememberBookMesh(enabled: Boolean): HardcoverMesh? {
    // Hardware Canvas supports indexed triangles from Android 10.
    if (!enabled || Build.VERSION.SDK_INT < 29) return null
    val resources = LocalContext.current.resources
    // The mesh is a few kilobytes. Loading it asynchronously showed the flat books for a few frames
    // when the page opened, and they visibly jumped into 3D. Read it at once and keep it.
    return remember(resources) {
        loadedMesh ?: resources.openRawResource(R.raw.book_hardcover).use { HardcoverMesh(it.readBytes()) }
            .also { loadedMesh = it }
    }
}

/**
 * Front board and curved spine of the prototype's LOD0. The shelf only rotates 0..90°,
 * so the page block, back and inner faces are never exposed. Little endian, counts first,
 * then xyz in half-extents, unit normals and UV in atlas pixels, then uint16 triangles.
 */
internal class HardcoverMesh(bytes: ByteArray) {
    private val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
    val count = data.int
    val indices = ShortArray(data.int)
    val vertices = FloatArray(count * 8)
    val uv = FloatArray(count * 2)
    val unletteredUv = FloatArray(count * 2)
    val spine = BooleanArray(count)

    init {
        data.asFloatBuffer().get(vertices)
        data.position(data.position() + vertices.size * 4)
        data.asShortBuffer().get(indices)
        for (i in 0 until count) {
            uv[2 * i] = vertices[8 * i + 6]
            uv[2 * i + 1] = vertices[8 * i + 7]
            spine[i] = uv[2 * i] >= FACE + GAP
            unletteredUv[2 * i] = if (spine[i]) FACE + GAP * .5f else uv[2 * i]
            unletteredUv[2 * i + 1] = uv[2 * i + 1]
        }
    }
}

/** Draw-time buffers are owned by one node, including the flying copy. */
internal class HardcoverProjection(private val mesh: HardcoverMesh) {
    private val xy = FloatArray(mesh.count * 2)
    private val colors = IntArray(xy.size)
    private val visible = ShortArray(mesh.indices.size)
    private val titleIndices = ShortArray(mesh.indices.size)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var texture: Bitmap? = null

    fun draw(canvas: Canvas, art: Bitmap, cx: Float, cy: Float, hw: Float, hh: Float, ht: Float, degrees: Float, matte: Boolean = false) {
        if (texture !== art) {
            val atlas = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            paint.shader = if (Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated) {
                HardcoverLighting.shader(atlas)
            } else atlas
            texture = art
        }
        val a = Math.toRadians(degrees.toDouble())
        val c = cos(a).toFloat()
        val s = sin(a).toFloat()
        val v = mesh.vertices
        // Keep the measured footprint and baseline. Only the far edge recedes in height.
        val camera = hh * 7.5f
        val title = ((degrees - 16f) / 32f).coerceIn(0f, 1f)
        val fading = title > 0f && title < 1f
        for (i in 0 until mesh.count) {
            val k = i * 8
            xy[2 * i] = cx + hw * v[k] * c + ht * v[k + 2] * s
            val depth = hw * (v[k] + 1f) * s + ht * (1f - v[k + 2]) * c
            xy[2 * i + 1] = cy + hh - hh * (1f + v[k + 1]) * camera / (camera + depth)
            val nx = v[k + 3] * c + v[k + 5] * s
            val nz = v[k + 5] * c - v[k + 3] * s
            val light = (-.42f * nx + .47f * v[k + 4] + .79f * nz).coerceAtLeast(0f)
            // Broad diffuse light on the curved cloth. The rolled edge darkens at the board.
            val l = if (mesh.spine[i]) {
                val facing = nz.coerceIn(0f, 1f)
                val seam = v[k + 2].coerceAtLeast(0f)
                if (matte) (198f + 30f * facing + 14f * light - 40f * seam * seam * seam * seam).toInt()
                else (116f + 86f * facing + 52f * light - 83f * seam * seam * seam * seam).toInt()
            } else {
                (143f + 132f * light).toInt()
            }.coerceIn(0, 255)
            colors[i] = Color.rgb(l, l, l)
        }
        // Canvas has no depth buffer. Cull the rear arc of the spine before submitting.
        val ix = mesh.indices
        var n = 0
        var letters = 0
        for (i in ix.indices step 3) {
            val a0 = 2 * ix[i]
            val b = 2 * ix[i + 1]
            val d = 2 * ix[i + 2]
            if ((xy[b] - xy[a0]) * (xy[d + 1] - xy[a0 + 1]) >=
                (xy[b + 1] - xy[a0 + 1]) * (xy[d] - xy[a0])) continue
            if (fading && mesh.spine[ix[i].toInt()]) {
                titleIndices[letters++] = ix[i]
                titleIndices[letters++] = ix[i + 1]
                titleIndices[letters++] = ix[i + 2]
            }
            visible[n++] = ix[i]
            visible[n++] = ix[i + 1]
            visible[n++] = ix[i + 2]
        }
        if (n > 0) canvas.drawVertices(
            Canvas.VertexMode.TRIANGLES, xy.size, xy, 0,
            if (title == 1f) mesh.uv else mesh.unletteredUv, 0, colors, 0, visible, 0, n, paint,
        )
        // Don't show slivers of letters when viewing the board head-on. Only blend during rotation.
        if (letters > 0) {
            paint.alpha = (255f * title * title * (3f - 2f * title)).toInt()
            canvas.drawVertices(
                Canvas.VertexMode.TRIANGLES, xy.size, xy, 0, mesh.uv, 0, colors, 0, titleIndices, 0, letters, paint,
            )
            paint.alpha = 255
        }
    }
}

@androidx.annotation.RequiresApi(33)
private object HardcoverLighting {
    // Matte cloth: subtle woven diffuse variation, no specular lobe.
    private const val SOURCE = """
        uniform shader atlas;
        half4 main(float2 p) {
            half4 color = atlas.eval(p);
            float2 grain = sin(p*float2(2.68, 2.31));
            float weave = dot(grain, float2(0.009,0.007));
            return half4(color.rgb * (0.96 + weave) + 0.009, color.a);
        }
    """

    fun shader(atlas: BitmapShader): Shader = android.graphics.RuntimeShader(SOURCE).apply {
        setInputShader("atlas", atlas)
    }
}