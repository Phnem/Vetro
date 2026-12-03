package com.example.myapplication.media.subtitles.whisper

import com.example.myapplication.utils.runSuspendCatching
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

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
    /** Файл той же модели из прежней версии (Q5_1): рабочий, поэтому пользователю его не пересылаем заново. */
    val legacyFileName: String,
) {
    SMALL("ggml-small-q4_k.bin", 145_458_015, "72f958dd68ec1b048d10f18ed10a365fc2322d4fd23a98a5bebedb41611d45c0", "Обычная", "Standard", "ggml-small-q5_1.bin"),
    BASE("ggml-base-q4_1.bin", 50_883_241, "13af88702ae1449effc4f7a47cdf9def3fc22333b86948ddbcb425bbf5c326d7", "Лёгкая", "Light", "ggml-base-q5_1.bin"),
    TINY("ggml-tiny-q4_1.bin", 27_598_769, "ab31c56174eb98332972ed402ff486dd3b8c30143fc28719356aa7ee7de14470", "Минимальная", "Minimal", "ggml-tiny-q5_1.bin");

    val url: String get() = "$MODELS_BASE_URL/whisper/$fileName"

    companion object {
        val DEFAULT = SMALL

        /** Хранилище весов (Worker `vetro-models-cdn`, R2 `vetro-models`). Языковые пакеты переводчика лежат там же. */
        const val MODELS_BASE_URL = "https://models.vetrostudio.bid"

        /** Файлы прежних версий (Q5_1 с Hugging Face): годятся как скачанная модель, удаляются только вместе с ней. */
        val LEGACY_FILES: List<String> get() = entries.map { it.legacyFileName }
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
        File(dir, model.legacyFileName).delete()
        set(model, ModelState.Absent)
    }

    private suspend fun fetch(model: WhisperModel): ModelState = withContext(Dispatchers.IO) {
        val part = File(dir, model.fileName + PART)
        // Место: вся оставшаяся часть модели и запас на систему (внутри загрузчика).
        when (
            ResumableDownload.run(client, model.url, part, model.sizeBytes, freeBytes) { written ->
                set(model, ModelState.Downloading(written, model.sizeBytes))
            }
        ) {
            ResumableDownload.Outcome.NO_SPACE -> return@withContext ModelState.Failed(ModelFailure.NO_SPACE)
            ResumableDownload.Outcome.NETWORK -> return@withContext ModelState.Failed(ModelFailure.NETWORK)
            ResumableDownload.Outcome.DONE -> Unit
        }
        set(model, ModelState.Verifying)
        if (part.length() != model.sizeBytes || ResumableDownload.sha256(part) != model.sha256) {
            part.delete()
            return@withContext ModelState.Failed(ModelFailure.CORRUPTED)
        }
        val target = File(dir, model.fileName)
        if (!part.renameTo(target)) return@withContext ModelState.Failed(ModelFailure.CORRUPTED)
        // Новая модель на месте — старый файл (если был) больше не нужен.
        File(dir, model.legacyFileName).delete()
        ModelState.Ready(target)
    }

    private fun scan(): Map<WhisperModel, ModelState> {
        // Хвосты докачки Q5_1 прежней версии не продолжить; сами готовые Q5_1-файлы остаются рабочими моделями.
        WhisperModel.LEGACY_FILES.forEach { name -> File(dir, name + PART).delete() }
        return WhisperModel.entries.associateWith(::scanOne)
    }

    /**
     * Скачанное остаётся скачанным: файл не удаляется и не перекачивается из-за смены версии приложения или
     * сервера. Готовая модель проверена при загрузке; здесь — только размер, чтобы не хешировать 145 МБ на старте.
     */
    private fun scanOne(model: WhisperModel): ModelState {
        val file = File(dir, model.fileName)
        if (file.isFile && file.length() == model.sizeBytes) return ModelState.Ready(file)
        // Q5_1 из прежней версии: докачивался и переименовывался только целиком, поэтому непустой файл — готовый.
        val legacy = File(dir, model.legacyFileName)
        return if (legacy.isFile && legacy.length() > 0) ModelState.Ready(legacy) else ModelState.Absent
    }

    private fun set(model: WhisperModel, state: ModelState) = _states.update { it + (model to state) }

    private companion object {
        const val PART = ".part"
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
