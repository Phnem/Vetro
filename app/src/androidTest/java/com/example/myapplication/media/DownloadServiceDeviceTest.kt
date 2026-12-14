package com.example.myapplication.media

import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.myapplication.media.download.DownloadControl
import com.example.myapplication.media.download.DownloadJobRecord
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import kotlin.concurrent.thread
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Служба загрузки поднимается с типом specialUse: без записи в манифесте или разрешения Android 14+
 * роняет приложение на первой же загрузке. Сервер молчит, поэтому загрузка не кончается, пока мы
 * смотрим на службу.
 */
@RunWith(AndroidJUnit4::class)
class DownloadServiceDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun downloadRunsAsSpecialUseService() {
        val server = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val held = Collections.synchronizedList(mutableListOf<Socket>())
        thread(isDaemon = true) { runCatching { while (true) held += server.accept() } }
        val outDir = File(context.getExternalFilesDir(null), "device-test-download").apply { mkdirs() }
        val jobId = "device-test"
        try {
            DownloadControl.start(
                context,
                DownloadJobRecord(
                    jobId = jobId,
                    animeId = "device-test",
                    outDir = outDir.absolutePath,
                    episode = 1,
                    url = "http://127.0.0.1:${server.localPort}/episode.mp4",
                    label = "Auto",
                    quality = "",
                ),
            )
            var services = ""
            val end = System.currentTimeMillis() + 20_000
            while (System.currentTimeMillis() < end) {
                services = shell("dumpsys activity services ${context.packageName}")
                if ("isForeground=true" in services) break
                Thread.sleep(500)
            }
            val foreground = services.lines().filter { "isForeground" in it || "SystemForegroundService" in it }
            Log.i("DownloadServiceTest", foreground.joinToString("\n"))
            assertTrue("служба не поднялась: $foreground", "isForeground=true" in services)
            assertTrue("не тот тип службы: $foreground", foreground.any { "types=" in it && "40000000" in it })
        } finally {
            DownloadControl.cancel(context, jobId)
            server.close()
            held.forEach { runCatching { it.close() } }
            outDir.deleteRecursively()
        }
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .bufferedReader()
            .use { it.readText() }
}
