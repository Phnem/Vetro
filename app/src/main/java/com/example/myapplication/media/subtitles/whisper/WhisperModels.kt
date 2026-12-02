package com.example.myapplication.media.subtitles.whisper

import com.example.myapplication.utils.runSuspendCatching
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Модели whisper.cpp (многоязычные, облегчённые до Q4: small Q4_K, base и tiny Q4_1) из нашего хранилища
 * на Cloudflare R2 (`tools/models-cdn`, бакет `vetro-models`). R2 только хранит и отдаёт веса, распознавание
 * целиком на телефоне. Размер и SHA-256 сняты с файлов, залитых 03.12.2026: скачанный файл, не совпавший
 * с хешем, не используется. Tiny не берёт Q4_K: ширина слоя 384 не кратна 256.
 */
enum class WhisperModel(
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
    val titleRu: String,
    val titleEn: String,
) {
    SMALL("ggml-small-q4_k.bin", 145_458_015, "72f958dd68ec1b048d10f18ed10a365fc2322d4fd23a98a5bebedb41611d45c0", "Обычная", "Standard"),
    BASE("ggml-base-q4_1.bin", 50_883_241, "13af88702ae1449effc4f7a47cdf9def3fc22333b86948ddbcb425bbf5c326d7", "Лёгкая", "Light"),
    TINY("ggml-tiny-q4_1.bin", 27_598_769, "ab31c56174eb98332972ed402ff486dd3b8c30143fc28719356aa7ee7de14470", "Минимальная", "Minimal");

    val url: String get() = "$MODELS_BASE_URL/whisper/$fileName"

    companion object {
        val DEFAULT = SMALL

        /** Хранилище весов (Worker `vetro-models-cdn`, R2 `vetro-models`). Языковые пакеты переводчика лежат там же. */
        const val MODELS_BASE_URL = "https://models.vetrostudio.bid"

        /** Файлы прежних версий (Q5_1 с Hugging Face): приложение их больше не видит, место освобождаем. */
        val LEGACY_FILES = listOf("ggml-small-q5_1.bin", "ggml-base-q5_1.bin", "ggml-tiny-q5_1.bin")
    }
}

sealed interface ModelState {
    data object Absent : ModelState
    data class Downloading(val bytes: Long, val total: Long) : ModelState {
        val percent: Int get() = if (total > 0) (bytes * 100 / total).toInt() else 0
    }
    data object Verifying : ModelState
    data class Ready(val file: File) : ModelState
    data class Failed(val reason: ModelFailure) : ModelState
}

enum class ModelFailure { NO_SPACE, NETWORK, CORRUPTED }

/**
 * Модели на устройстве (`filesDir/whisper`): докачка с места обрыва (`.part` + Range), проверка
 * SHA-256, удаление. В APK модели нет — она скачивается только по выбору пользователя.
 */
class WhisperModelStore(
    private val dir: File,
    private val client: OkHttpClient,
    private val scope: CoroutineScope,
    private val freeBytes: (File) -> Long = { it.usableSpace },
) {
    private val _states = MutableStateFlow(scan())
    val states: StateFlow<Map<WhisperModel, ModelState>> = _states.asStateFlow()
    private val jobs = mutableMapOf<WhisperModel, Job>()

    fun readyFile(model: WhisperModel): File? = (states.value[model] as? ModelState.Ready)?.file

    /** Скачанная модель, начиная с предпочитаемой. */
    fun anyReady(preferred: WhisperModel): Pair<WhisperModel, File>? =
        (listOf(preferred) + WhisperModel.entries).firstNotNullOfOrNull { m -> readyFile(m)?.let { m to it } }

    @Synchronized
    fun download(model: WhisperModel) {
        if (jobs[model]?.isActive == true || states.value[model] is ModelState.Ready) return
        jobs[model] = scope.launch(Dispatchers.IO) {
            val result = runSuspendCatching { fetch(model) }
            val state = result.fold({ it }, { e ->
                if (e is CancellationException) ModelState.Absent else ModelState.Failed(ModelFailure.NETWORK)
            })
            set(model, if (state is ModelState.Absent) scanOne(model) else state)
        }
    }

    @Synchronized
    fun cancel(model: WhisperModel) {
        jobs.remove(model)?.cancel()
    }

    fun delete(model: WhisperModel) {
        cancel(model)
        File(dir, model.fileName).delete()
        File(dir, model.fileName + PART).delete()
        set(model, ModelState.Absent)
    }

    private suspend fun fetch(model: WhisperModel): ModelState = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val part = File(dir, model.fileName + PART)
        val have = part.length()
        // Место: вся оставшаяся часть модели и запас на систему.
        if (freeBytes(dir) < model.sizeBytes - have + SPACE_MARGIN) return@withContext ModelState.Failed(ModelFailure.NO_SPACE)
        set(model, ModelState.Downloading(have, model.sizeBytes))
        val request = Request.Builder().url(model.url).apply { if (have > 0) header("Range", "bytes=$have-") }.build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@withContext ModelState.Failed(ModelFailure.NETWORK)
            // Сервер мог проигнорировать Range — тогда пишем с нуля.
            val append = have > 0 && response.code == 206
            val body = response.body ?: return@withContext ModelState.Failed(ModelFailure.NETWORK)
            RandomAccessFile(part, "rw").use { out ->
                if (!append) out.setLength(0)
                out.seek(out.length())
                var written = out.length()
                val buffer = ByteArray(256 * 1024)
                var lastReport = 0L
                body.byteStream().use { input ->
                    while (isActive) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        written += n
                        if (written - lastReport > REPORT_STEP) {
                            lastReport = written
                            set(model, ModelState.Downloading(written, model.sizeBytes))
                        }
                    }
                }
            }
        }
        set(model, ModelState.Verifying)
        if (part.length() != model.sizeBytes || sha256(part) != model.sha256) {
            part.delete()
            return@withContext ModelState.Failed(ModelFailure.CORRUPTED)
        }
        val target = File(dir, model.fileName)
        if (!part.renameTo(target)) return@withContext ModelState.Failed(ModelFailure.CORRUPTED)
        ModelState.Ready(target)
    }

    private fun scan(): Map<WhisperModel, ModelState> {
        // Q5_1-файлы прежней версии не подходят ни одной модели: удаляем вместе с хвостами докачки.
        WhisperModel.LEGACY_FILES.forEach { name ->
            File(dir, name).delete()
            File(dir, name + PART).delete()
        }
        return WhisperModel.entries.associateWith(::scanOne)
    }

    private fun scanOne(model: WhisperModel): ModelState {
        val file = File(dir, model.fileName)
        // Готовая модель проверена при загрузке; здесь — только размер, чтобы не хешировать 145 МБ на старте.
        return if (file.isFile && file.length() == model.sizeBytes) ModelState.Ready(file) else ModelState.Absent
    }

    private fun set(model: WhisperModel, state: ModelState) = _states.update { it + (model to state) }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(1 shl 20).use { input ->
            val buffer = ByteArray(1 shl 20)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val PART = ".part"
        const val SPACE_MARGIN = 200L * 1024 * 1024
        const val REPORT_STEP = 2L * 1024 * 1024
    }
}

/**
 * Чего ждать от устройства. Whisper на телефоне работает на ядрах CPU (NEON): памяти нужно примерно
 * размер модели ×2, а скорость упирается в число «больших» ядер. Слабому устройству предлагаем
 * модель полегче вместо той, что будет считать медленнее самого видео.
 */
object WhisperDeviceProfile {
    private const val GB = 1024L * 1024 * 1024

    fun recommended(totalRamBytes: Long, cores: Int, arm64: Boolean): WhisperModel = when {
        !arm64 || totalRamBytes < 3 * GB || cores < 6 -> WhisperModel.TINY
        totalRamBytes < 6 * GB || cores < 8 -> WhisperModel.BASE
        else -> WhisperModel.SMALL
    }

    /** Модель тяжелее рекомендованной — предупредить перед загрузкой. */
    fun isTooHeavy(model: WhisperModel, recommended: WhisperModel): Boolean = model.ordinal < recommended.ordinal

    /** Потоки: не больше числа ядер минус одно (интерфейс и плеер), не больше 6 — дальше прироста нет. */
    fun threads(cores: Int): Int = (cores - 1).coerceIn(1, 6)
}
