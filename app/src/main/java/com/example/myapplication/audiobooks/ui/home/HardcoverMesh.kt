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
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import com.phnem.vetro.R
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val LocalBookMesh = compositionLocalOf<HardcoverMesh?> { null }

@Composable
internal fun rememberBookMesh(enabled: Boolean): HardcoverMesh? {
    // Hardware Canvas supports indexed triangles from Android 10.
    if (!enabled || Build.VERSION.SDK_INT < 29) return null
    val resources = LocalContext.current.resources
    return produceState<HardcoverMesh?>(null, resources) {
        value = withContext(Dispatchers.IO) {
            resources.openRawResource(R.raw.book_hardcover).use { HardcoverMesh(it.readBytes()) }
        }
    }.value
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

    init {
        data.asFloatBuffer().get(vertices)
        data.position(data.position() + vertices.size * 4)
        data.asShortBuffer().get(indices)
        for (i in 0 until count) {
            uv[2 * i] = vertices[8 * i + 6]
            uv[2 * i + 1] = vertices[8 * i + 7]
        }
    }
}

/** Draw-time buffers are owned by one node, including the flying copy. */
internal class HardcoverProjection(private val mesh: HardcoverMesh) {
    private val xy = FloatArray(mesh.count * 2)
    private val colors = IntArray(xy.size)
    private val visible = ShortArray(mesh.indices.size)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var texture: Bitmap? = null

    fun draw(canvas: Canvas, art: Bitmap, cx: Float, cy: Float, hw: Float, hh: Float, ht: Float, degrees: Float) {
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
        // Orthographic projection keeps the spines inside the space measured by ShelfStage.
        for (i in 0 until mesh.count) {
            val k = i * 8
            xy[2 * i] = cx + hw * v[k] * c + ht * v[k + 2] * s
            xy[2 * i + 1] = cy - hh * v[k + 1]
            val nx = v[k + 3] * c + v[k + 5] * s
            val nz = v[k + 5] * c - v[k + 3] * s
            val light = (-.42f * nx + .47f * v[k + 4] + .79f * nz).coerceAtLeast(0f)
            val l = (146f + 133f * light).toInt().coerceAtMost(255)
            colors[i] = Color.rgb(l, l, l)
        }
        // Canvas has no depth buffer. Cull the rear arc of the spine before submitting.
        val ix = mesh.indices
        var n = 0
        for (i in ix.indices step 3) {
            val a0 = 2 * ix[i]
            val b = 2 * ix[i + 1]
            val d = 2 * ix[i + 2]
            if ((xy[b] - xy[a0]) * (xy[d + 1] - xy[a0 + 1]) >=
                (xy[b + 1] - xy[a0 + 1]) * (xy[d] - xy[a0])) continue
            visible[n++] = ix[i]
            visible[n++] = ix[i + 1]
            visible[n++] = ix[i + 2]
        }
        if (n > 0) canvas.drawVertices(
            Canvas.VertexMode.TRIANGLES, xy.size, xy, 0, mesh.uv, 0, colors, 0, visible, 0, n, paint,
        )
    }
}

@androidx.annotation.RequiresApi(33)
private object HardcoverLighting {
    // Tangent-space gradient of the neutral binding. No baked lettering from the example cover.
    private const val SOURCE = """
        uniform shader atlas;
        half4 main(float2 p) {
            half4 color = atlas.eval(p);
            float u = (p.x / 320.0 - 0.052) / 0.011;
            float groove = exp(-u*u);
            float2 grain = sin(p*float2(2.68, 2.31));
            float2 slope = float2(-0.77*u*groove, 0.0) + grain*0.043;
            float3 n = normalize(float3(slope, 1.0));
            float diffuse = max(dot(n, float3(-0.42,0.47,0.79)),0.0);
            float shine = pow(max(dot(n,float3(-0.22,0.25,0.94)),0.0),24.0);
            float ao = 1.0 - 0.23*groove;
            return half4(color.rgb * ((0.63+0.45*diffuse)*ao) + 0.055*shine, color.a);
        }
    """

    fun shader(atlas: BitmapShader): Shader = android.graphics.RuntimeShader(SOURCE).apply {
        setInputShader("atlas", atlas)
    }
}