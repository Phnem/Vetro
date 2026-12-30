package com.example.myapplication.manga.translate

import com.example.myapplication.utils.runSuspendCatching
import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Модели автоперевода. В APK их нет: ~34 МБ скачиваются один раз, когда пользователь включает
 * функцию, и лежат во внутренней памяти приложения.
 *
 * Все четыре файла - под Apache-2.0 и лежат у авторов на Hugging Face; Vetro их не хостит и не
 * переупаковывает. Ссылки закреплены на конкретный коммит репозитория, а содержимое сверяется по
 * SHA-256: обновление весов у автора не сломает конвейер молча.
 *  - детектор: ogkalu/comic-text-and-bubble-detector (RT-DETRv2, int8);
 *  - OCR: Kellenok/PP-OCRv6_manga - детектор строк, распознаватель и словарь.
 */
object TranslationModels {

    data class Spec(
        val fileName: String,
        val url: String,
        val sizeBytes: Long,
        val sha256: String,
    )

    val SPECS: List<Spec> = listOf(
        Spec(
            fileName = "detector.onnx",
            url = "https://huggingface.co/ogkalu/comic-text-and-bubble-detector/resolve/" +
                "16e8a622f91fabc6b5b65c96d32d1183f8843546/detector-v4-s_int8.onnx",
            sizeBytes = 11_120_765L,
            sha256 = "5fe9e4f576e49d4e7e8b0e029d6d3cdc252abd4694113e1cae120e62c931ea79",
        ),
        Spec(
            fileName = "ocr-lines.onnx",
            url = "https://huggingface.co/Kellenok/PP-OCRv6_manga/resolve/" +
                "d65838996a00ef6b1c73ca3a700d7a8c5fbbef8a/det/manga_det.onnx",
            sizeBytes = 1_816_958L,
            sha256 = "97c434ae8deaad83513fb132b605d5085a3af8ffac2cb15e2aa096815c206172",
        ),
        Spec(
            fileName = "ocr-text.onnx",
            url = "https://huggingface.co/Kellenok/PP-OCRv6_manga/resolve/" +
                "d65838996a00ef6b1c73ca3a700d7a8c5fbbef8a/rec/manga_rec.onnx",
            sizeBytes = 21_334_702L,
            sha256 = "5288bd221a9a047c6b7d1ff56bb98de8c875fb613df98ebe8754946448bda540",
        ),
        Spec(
            fileName = "ocr-dictionary.txt",
            url = "https://huggingface.co/Kellenok/PP-OCRv6_manga/resolve/" +
                "d65838996a00ef6b1c73ca3a700d7a8c5fbbef8a/ppocrv6_dict.txt",
            sizeBytes = 76_327L,
            sha256 = "4f0f8971ecb95e3a4d278985d6eaac154413e81fda0b4c941db17389580e9e9b",
        ),
    )

    val TOTAL_BYTES: Long = SPECS.sumOf { it.sizeBytes }

    /** Детектор качается первым и один: по нему шторка загрузки делит общий прогресс на два шага. */
    val DETECTOR_BYTES: Long = SPECS.first { it.fileName == "detector.onnx" }.sizeBytes

    /** Прогресс шагов "детектор" и "распознавание" (0..1) по числу скачанных байт всего. */
    fun stepFractions(doneBytes: Long): Pair<Float, Float> {
        val detector = (doneBytes.toFloat() / DETECTOR_BYTES).coerceIn(0f, 1f)
        val ocrBytes = TOTAL_BYTES - DETECTOR_BYTES
        val ocr = ((doneBytes - DETECTOR_BYTES).toFloat() / ocrBytes).coerceIn(0f, 1f)
        return detector to ocr
    }

    fun detectorFile(dir: File) = File(dir, "detector.onnx")
    fun linesFile(dir: File) = File(dir, "ocr-lines.onnx")
    fun textFile(dir: File) = File(dir, "ocr-text.onnx")
    fun dictionaryFile(dir: File) = File(dir, "ocr-dictionary.txt")

    /** Файлы прежней manga-ocr (117 МБ): после перехода на новые модели они только занимают место. */
    val RETIRED_FILES = listOf("ocr-encoder.onnx", "ocr-decoder.onnx", "ocr-vocab.txt")
}

sealed interface ModelsState {
    data object NotInstalled : ModelsState

    /**
     * Скачано [doneBytes] из [totalBytes] по всем файлам вместе; [bytesPerSecond] - сглаженная
     * скорость (0, пока замер не набрался).
     */
    data class Downloading(
        val doneBytes: Long,
        val totalBytes: Long,
        val bytesPerSecond: Long = 0L,
    ) : ModelsState {
        val fraction: Float get() = if (totalBytes > 0) (doneBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f

        /** Оставшееся время в секундах или null, пока скорость неизвестна. */
        val etaSeconds: Long?
            get() = if (bytesPerSecond > 0) ((totalBytes - doneBytes) / bytesPerSecond).coerceAtLeast(0) else null
    }

    data object Ready : ModelsState

    data class Failed(val message: String) : ModelsState
}

/** Папка с моделями и их загрузка. Одновременно идёт не больше одной загрузки. */
class TranslationModelStore(
    context: Context,
    private val client: OkHttpClient,
) {
    val directory: File = File(context.filesDir, "manga_translate_models")

    private val mutex = Mutex()
    private val _state = MutableStateFlow(if (isInstalled()) ModelsState.Ready else ModelsState.NotInstalled)
    val state: StateFlow<ModelsState> = _state.asStateFlow()

    /** Файлы на месте и нужного размера. Полная проверка хэшей - при загрузке, не на каждый запуск. */
    fun isInstalled(): Boolean = TranslationModels.SPECS.all { spec ->
        File(directory, spec.fileName).let { it.isFile && it.length() == spec.sizeBytes }
    }

    suspend fun ensureInstalled(): Result<Unit> = mutex.withLock {
        if (isInstalled()) {
            withContext(Dispatchers.IO) { deleteRetired() }
            _state.value = ModelsState.Ready
            return@withLock Result.success(Unit)
        }
        withContext(Dispatchers.IO) {
            val total = TranslationModels.TOTAL_BYTES
            val speed = SpeedMeter()
            runSuspendCatching {
                directory.mkdirs()
                deleteRetired()
                var doneBytes = 0L
                for (spec in TranslationModels.SPECS) {
                    val target = File(directory, spec.fileName)
                    if (target.isFile && target.length() == spec.sizeBytes) {
                        doneBytes += spec.sizeBytes
                        continue
                    }
                    _state.value = ModelsState.Downloading(doneBytes, total, speed.bytesPerSecond)
                    download(spec, target) { fileBytes ->
                        val done = doneBytes + fileBytes
                        _state.value = ModelsState.Downloading(done, total, speed.update(done))
                    }
                    doneBytes += spec.sizeBytes
                }
                _state.value = ModelsState.Ready
            }.onFailure {
                if (it is CancellationException) {
                    // Пользователь отменил: недокачанный кусок не нужен, а состояние - как до включения.
                    directory.listFiles { f -> f.name.endsWith(".part") }?.forEach { part -> part.delete() }
                    _state.value = ModelsState.NotInstalled
                    throw it
                }
                Log.w(TAG, "model download failed", it)
                _state.value = ModelsState.Failed(it.message ?: it.javaClass.simpleName)
            }
        }
    }

    private fun deleteRetired() = TranslationModels.RETIRED_FILES.forEach { File(directory, it).delete() }

    /** Освободить место: модели можно скачать заново. */
    suspend fun delete() = mutex.withLock {
        withContext(Dispatchers.IO) { directory.deleteRecursively() }
        _state.value = ModelsState.NotInstalled
    }

    private suspend fun download(spec: TranslationModels.Spec, target: File, onProgress: (Long) -> Unit) {
        val part = File(target.parentFile, target.name + ".part")
        part.delete()
        val request = Request.Builder().url(spec.url).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for ${spec.fileName}")
            val body = response.body ?: throw IOException("empty body for ${spec.fileName}")
            val digest = MessageDigest.getInstance("SHA-256")
            var written = 0L
            var lastReport = 0L
            part.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                body.byteStream().use { input ->
                    while (true) {
                        // Чтение блокирующее: проверяем отмену на каждом куске, иначе "Отменить" не сработает.
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        written += n
                        if (written - lastReport >= REPORT_EVERY_BYTES) {
                            lastReport = written
                            onProgress(written)
                        }
                    }
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (written != spec.sizeBytes || actual != spec.sha256) {
                part.delete()
                throw IOException("checksum mismatch for ${spec.fileName}")
            }
        }
        if (!part.renameTo(target)) {
            part.delete()
            throw IOException("cannot move ${spec.fileName} into place")
        }
    }

    private companion object {
        const val TAG = "TranslationModelStore"
        const val REPORT_EVERY_BYTES = 256 * 1024L
    }
}

/**
 * Скорость загрузки: сглаженная (EWMA) по окнам не короче [windowMillis], чтобы цифра на экране не
 * прыгала от каждого пакета. [clock] подменяется в тестах.
 */
class SpeedMeter(
    private val windowMillis: Long = 600L,
    private val smoothing: Double = 0.25,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private var windowStartMs = -1L
    private var windowStartBytes = 0L
    private var smoothed = 0.0

    val bytesPerSecond: Long get() = smoothed.toLong()

    /** @param totalDone сколько байт скачано всего на сейчас; возвращает текущую скорость. */
    fun update(totalDone: Long): Long {
        val now = clock()
        if (windowStartMs < 0) {
            windowStartMs = now
            windowStartBytes = totalDone
            return bytesPerSecond
        }
        val elapsed = now - windowStartMs
        if (elapsed >= windowMillis) {
            val instant = (totalDone - windowStartBytes) * 1000.0 / elapsed
            smoothed = if (smoothed == 0.0) instant else smoothed * (1 - smoothing) + instant * smoothing
            windowStartMs = now
            windowStartBytes = totalDone
        }
        return bytesPerSecond
    }
}
