package com.example.myapplication.audiobooks.ui.details

import com.example.myapplication.ui.design.step
import com.example.myapplication.ui.design.BrandOrange
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.padding
import android.Manifest
import android.content.pm.PackageManager
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Камера на весь экран; отдаёт первый прочитанный QR. */
@Composable
internal fun VcaScanner(strings: NarrationStrings, onScanned: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (granted) CameraPreview(onScanned)
            Column(
                Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ScannerText(if (granted) strings.pcScanHint else strings.pcCameraDenied)
                if (!granted) {
                    Spacer(Modifier.height(12.dp.step()))
                    ScannerButton(strings.pcAllowCamera, BrandOrange) { permission.launch(Manifest.permission.CAMERA) }
                }
                Spacer(Modifier.height(12.dp.step()))
                ScannerButton(strings.cancel, Color.White.copy(alpha = 0.16f), onDismiss)
            }
        }
    }
}

@Composable
private fun CameraPreview(onScanned: (String) -> Unit) {
    val owner = LocalLifecycleOwner.current
    val scanned by rememberUpdatedState(onScanned)
    val executor = remember { Executors.newSingleThreadExecutor() }
    val provider = remember { arrayOfNulls<ProcessCameraProvider>(1) }
    val closed = remember { AtomicBoolean(false) }
    DisposableEffect(Unit) {
        onDispose {
            closed.set(true)
            provider[0]?.unbindAll()
            executor.shutdown()
        }
    }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { context ->
            val view = PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
            val handled = AtomicBoolean(false)
            val reader = MultiFormatReader().apply {
                setHints(
                    mapOf(
                        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                        DecodeHintType.TRY_HARDER to true,
                    ),
                )
            }
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener(
                {
                    if (closed.get()) return@addListener
                    runCatching {
                        // Кадры по умолчанию (640x480) дают на код сопряжения меньше двух точек на модуль.
                        val resolution = ResolutionSelector.Builder()
                            .setResolutionStrategy(
                                ResolutionStrategy(
                                    Size(1920, 1080),
                                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                                ),
                            )
                            .build()
                        val preview = Preview.Builder().setResolutionSelector(resolution).build()
                        preview.surfaceProvider = view.surfaceProvider
                        val analysis = ImageAnalysis.Builder()
                            .setResolutionSelector(resolution)
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                        analysis.setAnalyzer(executor) { frame ->
                            val text = frame.use { decode(it, reader) }
                            if (text != null && handled.compareAndSet(false, true)) view.post { scanned(text) }
                        }
                        val camera = future.get()
                        provider[0] = camera
                        camera.unbindAll()
                        camera.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                    }
                },
                ContextCompat.getMainExecutor(context),
            )
            view
        },
    )
}

/** QR читается по одной яркостной плоскости и не зависит от поворота кадра. */
private fun decode(frame: ImageProxy, reader: MultiFormatReader): String? {
    val plane = frame.planes[0]
    val data = ByteArray(plane.buffer.remaining()).also(plane.buffer::get)
    val source = PlanarYUVLuminanceSource(data, plane.rowStride, frame.height, 0, 0, frame.width, frame.height, false)
    return try {
        reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
    } catch (_: NotFoundException) {
        null
    } finally {
        reader.reset()
    }
}

@Composable
private fun ScannerText(text: String) {
    Text(text, color = Color.White, fontFamily = SnProFamily, fontSize = 14.sp, textAlign = TextAlign.Center)
}

@Composable
private fun ScannerButton(text: String, background: Color, onClick: () -> Unit) {
    Text(
        text,
        color = Color.White,
        fontFamily = SnProFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        modifier = Modifier.clip(CircleShape).background(background).clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 12.dp),
    )
}
