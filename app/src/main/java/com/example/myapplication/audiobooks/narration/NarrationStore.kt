package com.example.myapplication.audiobooks.narration

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
data class NarrationJob(
    val workId: String,
    val title: String,
    val authors: List<String>,
    val coverUrl: String?,
    val language: NarrationLanguage,
    val engine: NarrationEngine,
    val voice: String,
    /** Подключение из BYOK; сам ключ в задание не пишется. */
    val profileId: String,
    val totalChars: Int,
    val doneChars: Int = 0,
    val etaSeconds: Long? = null,
    val status: Status = Status.QUEUED,
    val problem: Problem? = null,
    val detail: String? = null,
    /** Заполняются, когда готовая озвучка подключена к книге. */
    val narrationId: String? = null,
    val variantId: String? = null,
    /** Только для озвучки на ПК: задание на компьютере и чем он сейчас занят. */
    val remoteId: String? = null,
    val stage: String? = null,
    val downloadPercent: Int? = null,
) {
    enum class Status { QUEUED, RUNNING, WAITING, FAILED, DONE }
    enum class Problem { KEY, CREDITS, LIMIT, NETWORK, REJECTED, STORAGE, UNPAIRED, OFFLINE, PC }

    val fraction: Float get() = if (totalChars <= 0) 0f else (doneChars.toFloat() / totalChars).coerceIn(0f, 1f)
}

/**
 * Задания озвучки на диске: `<root>/<workId>/{job.json, plan.json, chunks/, book/}`. Одно задание на книгу.
 * Воркер и экран живут в одном процессе, поэтому экран видит ход работы через [jobs].
 */
class NarrationStore(private val root: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val state = MutableStateFlow(load())

    val jobs: StateFlow<Map<String, NarrationJob>> = state.asStateFlow()

    fun job(workId: String): NarrationJob? = state.value[workId]

    fun directory(workId: String): File {
        require(workId.matches(SAFE_ID)) { "Bad work id" }
        return File(root, workId)
    }

    @Synchronized
    fun create(job: NarrationJob, plan: List<NarrationChapter>) {
        val directory = directory(job.workId)
        directory.deleteRecursively()
        check(directory.mkdirs()) { "Cannot create the narration directory" }
        write(File(directory, PLAN), json.encodeToString(ListSerializer(NarrationChapter.serializer()), plan))
        save(job)
    }

    fun plan(workId: String): List<NarrationChapter>? = runCatching {
        json.decodeFromString(ListSerializer(NarrationChapter.serializer()), File(directory(workId), PLAN).readText())
    }.getOrNull()

    /** Задание уже удалено пользователем — ничего не пишем: опоздавший прогресс не должен его воскрешать. */
    @Synchronized
    fun update(workId: String, change: (NarrationJob) -> NarrationJob): NarrationJob? {
        val current = state.value[workId] ?: return null
        return change(current).also(::save)
    }

    @Synchronized
    fun delete(workId: String) {
        directory(workId).deleteRecursively()
        state.update { it - workId }
    }

    private fun save(job: NarrationJob) {
        write(File(directory(job.workId), JOB), json.encodeToString(NarrationJob.serializer(), job))
        state.update { it + (job.workId to job) }
    }

    private fun write(file: File, text: String) {
        val part = File(file.parentFile, file.name + ".part")
        part.writeText(text)
        Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private fun load(): Map<String, NarrationJob> = root.listFiles().orEmpty()
        .mapNotNull { directory ->
            runCatching { json.decodeFromString(NarrationJob.serializer(), File(directory, JOB).readText()) }.getOrNull()
        }
        .associateBy { it.workId }

    private companion object {
        const val JOB = "job.json"
        const val PLAN = "plan.json"
        val SAFE_ID = Regex("[A-Za-z0-9_-]{1,128}")
    }
}
