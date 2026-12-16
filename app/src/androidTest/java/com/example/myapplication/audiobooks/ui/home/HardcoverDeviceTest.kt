package com.example.myapplication.audiobooks.ui.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.HardwareRenderer
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.hardware.HardwareBuffer
import android.media.ImageReader
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.phnem.vetro.R
import com.example.myapplication.data.local.DevPreferencesKeys
import com.example.myapplication.ui.settings.SettingsViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.qualifier.named
import org.koin.java.KoinJavaComponent.getKoin

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class HardcoverDeviceTest {
    @Test
    fun settingUpdatesBooksAndSurvivesViewModelRecreation() = runBlocking {
        val store = getKoin().get<DataStore<Preferences>>(named("settings"))
        val key = DevPreferencesKeys.NEW_BOOKS
        val original = store.data.first()[key]
        try {
            store.edit { it.remove(key) }
            val settings = getKoin().get<SettingsViewModel>()
            val books = getKoin().get<BooksHomeViewModel>()
            withTimeout(15_000) {
                settings.setDevNewBooks(true)
                store.data.first { it[key] == true }
                settings.uiState.first { it.devNewBooks }
                books.newBooks.first { it }
                getKoin().get<BooksHomeViewModel>().newBooks.first { it }
                settings.setDevNewBooks(false)
                store.data.first { it[key] == false }
                settings.uiState.first { !it.devNewBooks }
                books.newBooks.first { !it }
            }
            Unit
        } finally {
            store.edit { if (original == null) it.remove(key) else it[key] = original }
        }
    }

    @Test
    fun centerCropAndLeftSpineUseDifferentPartsOfSquareCover() {
        val cover = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(cover)
        canvas.drawColor(Color.RED)
        canvas.clipRect(80, 0, 400, 480)
        canvas.drawColor(Color.BLUE)
        val art = hardcoverAtlas("Тест", 0, cover)
        assertEquals(Color.BLUE, art.getPixel(0, 200))
        assertEquals(Color.BLUE, art.getPixel(319, 200))
        assertTrue(Color.red(art.getPixel(330, 200)) > 50)
        assertEquals(0, Color.blue(art.getPixel(330, 200)))
    }

    @Test
    fun gpuRendersBoardSpineAndRotation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val mesh = context.resources.openRawResource(R.raw.book_hardcover).use { HardcoverMesh(it.readBytes()) }
        val projection = HardcoverProjection(mesh)
        val source = Bitmap.createBitmap(320, 480, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val atlas = hardcoverAtlas("Книга", 0, source)
        val node = RenderNode("books")
        node.setPosition(0, 0, 1200, 540)
        val canvas = node.beginRecording()
        canvas.drawColor(Color.WHITE)
        listOf(0f, 16f, 55f, 90f).forEachIndexed { i, angle ->
            projection.draw(canvas, atlas, i * 300f + 150f, 270f, 128f, 192f, 32f, angle)
        }
        node.endRecording()
        val reader = ImageReader.newInstance(
            1200, 540, PixelFormat.RGBA_8888, 2,
            HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT,
        )
        val renderer = HardwareRenderer()
        try {
            renderer.setSurface(reader.surface)
            renderer.setContentRoot(node)
            renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
            val result = requireNotNull(reader.acquireNextImage()).use { image ->
                requireNotNull(image.hardwareBuffer).use { buffer ->
                    requireNotNull(Bitmap.wrapHardwareBuffer(buffer, ColorSpace.get(ColorSpace.Named.SRGB)))
                        .copy(Bitmap.Config.ARGB_8888, false)
                }
            }
            for (i in 0..2) {
                val center = result.getPixel(i * 300 + 170, 270)
                assertTrue("Missing blue cover at $i: $center", Color.blue(center) - Color.red(center) > 100)
            }
            assertTrue("Missing spine", Color.red(result.getPixel(1032, 270)) < 160)
            assertEquals(Color.WHITE, result.getPixel(1100, 270))
        } finally {
            renderer.destroy()
            reader.close()
        }
    }
}
