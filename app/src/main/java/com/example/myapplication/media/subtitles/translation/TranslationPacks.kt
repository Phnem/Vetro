package com.example.myapplication.media.subtitles.translation

import com.example.myapplication.media.subtitles.PackStatus
import com.example.myapplication.media.subtitles.whisper.ModelFailure
import com.example.myapplication.media.subtitles.whisper.ModelState
import com.example.myapplication.media.subtitles.whisper.ResumableDownload
import com.example.myapplication.media.subtitles.whisper.WhisperModel
import com.example.myapplication.utils.runSuspendCatching
import java.io.File
import java.util.zip.ZipInputStream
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
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Манифест моделей в нашем хранилище (`manifest.json` на models.vetrostudio.bid). Пакет — это модель-переводчик
 * en→xx; один пакет может обслуживать несколько языков (у каждого свой целевой токен).
 */
@Serializable
data class ModelManifest(
    val schema: Int = 1,
    val packs: Map<String, PackRef> = emptyMap(),
    val languages: Map<String, LanguageRef> = emptyMap(),
)

/** [url] — путь в хранилище (`translate/en-de/1.pack`) или полный адрес; [sha256] — хеш всего архива. */
@Serializable
data class PackRef(val url: String, val bytes: Long, val sha256: String)

/** Язык перевода: в каком пакете лежит модель и какой токен целевого языка подставлять перед фразой (пусто — не нужен). */
@Serializable
data class LanguageRef(val pack: String, val token: String = "")

/**
 * Состояние пакета каждого языка из манифеста для меню субтитров. Языка нет в манифесте — его нет и в карте («скоро»);
 * идущая проверка файла показывается как полное кольцо.
 */
fun packStatuses(manifest: ModelManifest?, states: Map<String, ModelState>): Map<String, PackStatus> =
    manifest?.languages.orEmpty().mapValues { (_, ref) ->
        when (val state = states[ref.pack]) {
            is ModelState.Ready -> PackStatus.Ready
            is ModelState.Downloading -> PackStatus.Loading(if (state.total > 0) state.bytes.toFloat() / state.total else 0f)
            ModelState.Verifying -> PackStatus.Loading(1f)
            else -> PackStatus.Missing
        }
    }

/**
 * Языковые пакеты переводчика на устройстве (`filesDir/translate/<id>/`): манифест из хранилища с копией на диске,
 * докачка архива, проверка SHA-256, распаковка. Голый движок в APK, веса — только по выбору пользователя.
 * Всё считается на телефоне; хранилище лишь отдаёт файлы.
 */
class TranslationPackStore(
    private val dir: File,
    private val client: OkHttpClient,
    private val scope: CoroutineScope,
    private val baseUrl: String = WhisperModel.MODELS_BASE_URL,
    private val freeBytes: (File) -> Long = { it.usableSpace },
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    private val _manifest = MutableStateFlow(readCachedManifest())
    val manifest: StateFlow<ModelManifest?> = _manifest.asStateFlow()

    private val _states = MutableStateFlow(scan(_manifest.value))
    val states: StateFlow<Map<String, ModelState>> = _states.asStateFlow()

    private val jobs = mutableMapOf<String, Job>()

    /** Язык есть в манифесте — его можно скачать и переводить на него. */
    fun supports(language: String): Boolean = manifest.value?.languages?.containsKey(language) == true

    fun refOf(language: String): LanguageRef? = manifest.value?.languages?.get(language)

    /** Состояние пакета языка; null — языка нет в манифесте. */
    fun stateOf(language: String): ModelState? = refOf(language)?.let { states.value[it.pack] ?: ModelState.Absent }

    fun readyDir(packId: String): File? = (states.value[packId] as? ModelState.Ready)?.file

    /** Свежий манифест из хранилища; без сети остаётся копия с диска. */
    suspend fun refreshManifest(): Boolean = withContext(Dispatchers.IO) {
        val result = runSuspendCatching {
            client.newCall(Request.Builder().url("$baseUrl/manifest.json").build()).execute().use { response ->
                check(response.isSuccessful) { "manifest ${response.code}" }
                response.body!!.string()
            }
        }
        val text = result.getOrNull() ?: return@withContext false
        val parsed = runSuspendCatching { json.decodeFromString(ModelManifest.serializer(), text) }.getOrNull()
            ?: return@withContext false
        dir.mkdirs()
        File(dir, MANIFEST).writeText(text)
        _manifest.value = parsed
        _states.update { old -> scan(parsed).mapValues { (id, fresh) -> if (old[id] is ModelState.Downloading) old[id]!! else fresh } }
        true
    }

    @Synchronized
    fun download(packId: String) {
        val ref = manifest.value?.packs?.get(packId) ?: return
        if (jobs[packId]?.isActive == true || states.value[packId] is ModelState.Ready) return
        jobs[packId] = scope.launch(Dispatchers.IO) {
            val state = runSuspendCatching { fetch(packId, ref) }.fold({ it }, { e ->
                if (e is CancellationException) ModelState.Absent else ModelState.Failed(ModelFailure.NETWORK)
            })
            set(packId, if (state is ModelState.Absent) scanOne(packId, manifest.value) else state)
        }
    }

    @Synchronized
    fun cancel(packId: String) {
        jobs.remove(packId)?.cancel()
    }

    fun delete(packId: String) {
        cancel(packId)
        File(dir, packId).deleteRecursively()
        File(dir, packId + PART).delete()
        set(packId, ModelState.Absent)
    }

    private suspend fun fetch(packId: String, ref: PackRef): ModelState = withContext(Dispatchers.IO) {
        val part = File(dir, packId + PART)
        val outcome = ResumableDownload.run(client, resolve(ref.url), part, ref.bytes, freeBytes) { written ->
            set(packId, ModelState.Downloading(written, ref.bytes))
        }
        when (outcome) {
            ResumableDownload.Outcome.NO_SPACE -> return@withContext ModelState.Failed(ModelFailure.NO_SPACE)
            ResumableDownload.Outcome.NETWORK -> return@withContext ModelState.Failed(ModelFailure.NETWORK)
            ResumableDownload.Outcome.DONE -> Unit
        }
        set(packId, ModelState.Verifying)
        if (part.length() != ref.bytes || ResumableDownload.sha256(part) != ref.sha256) {
            part.delete()
            return@withContext ModelState.Failed(ModelFailure.CORRUPTED)
        }
        val staging = File(dir, "$packId.new")
        staging.deleteRecursively()
        if (!unzip(part, staging)) {
            staging.deleteRecursively()
            part.delete()
            return@withContext ModelState.Failed(ModelFailure.CORRUPTED)
        }
        File(staging, SHA).writeText(ref.sha256)
        val target = File(dir, packId)
        target.deleteRecursively()
        if (!staging.renameTo(target)) return@withContext ModelState.Failed(ModelFailure.CORRUPTED)
        part.delete()
        ModelState.Ready(target)
    }

    private fun resolve(url: String): String = if (url.startsWith("http")) url else "$baseUrl/${url.trimStart('/')}"

    private fun readCachedManifest(): ModelManifest? = runCatching {
        json.decodeFromString(ModelManifest.serializer(), File(dir, MANIFEST).readText())
    }.getOrNull()

    private fun scan(manifest: ModelManifest?): Map<String, ModelState> {
        val onDisk = dir.listFiles { f -> f.isDirectory && !f.name.endsWith(".new") }?.map { it.name }.orEmpty()
        val ids = manifest?.packs?.keys.orEmpty() + onDisk
        return ids.associateWith { scanOne(it, manifest) }
    }

    /** Готов, если распакован и хеш архива в метке совпадает с манифестом (без манифеста годится любая готовая копия). */
    private fun scanOne(packId: String, manifest: ModelManifest?): ModelState {
        val folder = File(dir, packId)
        val mark = File(folder, SHA).takeIf { it.isFile }?.readText()
        val expected = manifest?.packs?.get(packId)?.sha256
        return if (mark != null && (expected == null || expected == mark)) ModelState.Ready(folder) else ModelState.Absent
    }

    private fun set(packId: String, state: ModelState) = _states.update { it + (packId to state) }

    internal companion object {
        const val MANIFEST = "manifest.json"
        const val SHA = ".sha256"
        const val PART = ".pack.part"

        /** Распаковывает архив в [into]; false — битый архив или попытка выйти за каталог (zip-slip). */
        fun unzip(zip: File, into: File): Boolean = runCatching {
            into.mkdirs()
            val root = into.canonicalFile
            ZipInputStream(zip.inputStream().buffered(1 shl 16)).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    val out = File(root, entry.name).canonicalFile
                    if (out != root && !out.path.startsWith(root.path + File.separator)) return@runCatching false
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        out.outputStream().buffered(1 shl 16).use { input.copyTo(it) }
                    }
                }
            }
            true
        }.getOrDefault(false)
    }
}
