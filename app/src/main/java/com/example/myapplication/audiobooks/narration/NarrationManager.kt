package com.example.myapplication.audiobooks.narration

import android.content.Context
import android.net.Uri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.myapplication.audiobooks.data.AudiobookRepository
import com.example.myapplication.audiobooks.data.OpenedBook
import com.example.myapplication.audiobooks.domain.model.NarrationId
import com.example.myapplication.audiobooks.domain.model.WorkId
import com.example.myapplication.audiobooks.domain.source.ManifestResolver
import com.example.myapplication.data.ai.AiApiStyle
import com.example.myapplication.data.ai.byok.ByokConnector
import com.example.myapplication.data.ai.byok.ByokRoute
import com.example.myapplication.reader.model.BookDocument
import com.example.myapplication.reader.net.BookFileStore
import com.example.myapplication.reader.net.BookFilesApi
import com.example.myapplication.reader.parse.BookParser
import com.example.myapplication.utils.runSuspendCatching
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/** Книга, для которой заказывают озвучку. */
data class NarrationTarget(
    val workId: String,
    val title: String,
    val authors: List<String>,
    val coverUrl: String?,
)

/** Что удалось получить из текста книги. */
sealed interface NarrationTextResult {
    class Ready(val document: BookDocument.Reflow, val language: NarrationLanguage, val chars: Int) : NarrationTextResult
    data object NoText : NarrationTextResult
    data object WrongLanguage : NarrationTextResult
    data object Unreadable : NarrationTextResult
}

/**
 * Озвучка книги ключом пользователя: текст → план → фоновая работа → озвучка в библиотеке.
 *
 * VETRO-TAIL[narration-pc]: второй исполнитель задания — Vetro Mind на ПК (режим VCA), контракт в
 * docs/audiobook-narration.md.
 */
class NarrationManager(
    private val context: Context,
    private val store: NarrationStore,
    private val connector: ByokConnector,
    private val filesApi: BookFilesApi,
    private val fileStore: BookFileStore,
    private val repository: AudiobookRepository,
    private val resolver: ManifestResolver,
    private val files: NarrationFilesSource,
) {
    val jobs: StateFlow<Map<String, NarrationJob>> = store.jobs

    /** Подключения, у которых есть свой синтез речи. */
    fun routes(): Map<NarrationEngine, ByokRoute> {
        val all = connector.allRoutes()
        val gemini = all.firstOrNull { it.config.apiStyle == AiApiStyle.GEMINI }
        val openRouter = all.firstOrNull { it.config.baseUrl.trimEnd('/') == OPENROUTER_BASE }
        return buildMap {
            if (gemini != null) put(NarrationEngine.GEMINI, gemini)
            if (openRouter != null) put(NarrationEngine.OPENROUTER, openRouter)
        }
    }

    /** Есть ключ, но, возможно, без синтеза речи (например, только Claude). */
    fun hasAnyKey(): Boolean = connector.allRoutes().isNotEmpty()

    fun route(profileId: String): ByokRoute? = connector.allRoutes().firstOrNull { it.profileId == profileId }

    /** Текст из каталога Vetro: сперва издание на языке названия, EPUB раньше FB2 и TXT. */
    suspend fun catalogText(vetroId: String, preferredLanguage: String): NarrationTextResult {
        val links = filesApi.files(vetroId).orEmpty()
            .filter { it.format.extension != "pdf" }
            .sortedWith(compareBy({ it.language != preferredLanguage }, { it.format.ordinal }))
        var result: NarrationTextResult = NarrationTextResult.NoText
        for (link in links.take(LINK_ATTEMPTS)) {
            val file = runSuspendCatching { fileStore.fetch(link) }.getOrNull() ?: continue
            result = inspect(file)
            if (result is NarrationTextResult.Ready) return result
        }
        return result
    }

    /** Файл, выбранный пользователем. */
    suspend fun pickedText(uri: Uri): NarrationTextResult = withContext(Dispatchers.IO) {
        val copy = File(context.cacheDir, "narration-picked")
        try {
            if (copyLimited(uri, copy)) inspect(copy) else NarrationTextResult.Unreadable
        } catch (_: IOException) {
            NarrationTextResult.Unreadable
        } catch (_: SecurityException) {
            NarrationTextResult.Unreadable
        } finally {
            copy.delete()
        }
    }

    /** false — файла нет или он больше [MAX_PICKED_BYTES]. */
    private fun copyLimited(uri: Uri, into: File): Boolean {
        val input = context.contentResolver.openInputStream(uri) ?: return false
        input.use {
            into.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) return true
                    total += read
                    if (total > MAX_PICKED_BYTES) return false
                    output.write(buffer, 0, read)
                }
            }
        }
    }

    private suspend fun inspect(file: File): NarrationTextResult {
        val document = runSuspendCatching { BookParser.open(file) }.getOrNull() as? BookDocument.Reflow
            ?: return NarrationTextResult.Unreadable
        return withContext(Dispatchers.Default) {
            val chapters = NarrationText.chapters(document, NarrationEngine.OPENROUTER.maxChunkChars) { "$it" }
            val chars = chapters.sumOf { it.chars }
            val language = NarrationText.detectLanguage(NarrationText.sample(chapters))
            when {
                chars < MIN_BOOK_CHARS -> NarrationTextResult.Unreadable
                language == null -> NarrationTextResult.WrongLanguage
                else -> NarrationTextResult.Ready(document, language, chars)
            }
        }
    }

    /** false — ключ за это время отключили. */
    suspend fun start(
        target: NarrationTarget,
        text: NarrationTextResult.Ready,
        engine: NarrationEngine,
        voice: String,
    ): Boolean {
        // Ключи читаются из шифрованного хранилища — не на главном потоке.
        val route = withContext(Dispatchers.IO) { routes()[engine] } ?: return false
        // Переозвучка поверх готовой: прежние файлы и вариант убираются.
        remove(target.workId)
        withContext(Dispatchers.IO) {
            val part = if (text.language == NarrationLanguage.RU) "Часть" else "Part"
            val chapters = NarrationText.chapters(text.document, engine.maxChunkChars) { "$part $it" }
            val total = chapters.sumOf { it.chars }
            store.create(
                NarrationJob(
                    workId = target.workId,
                    title = target.title,
                    authors = target.authors,
                    coverUrl = target.coverUrl,
                    language = text.language,
                    engine = engine,
                    voice = voice,
                    profileId = route.profileId,
                    totalChars = total,
                    etaSeconds = NarrationEstimate.processingSeconds(engine, total),
                ),
                chapters,
            )
        }
        enqueue(target.workId)
        return true
    }

    /** Продолжить остановившееся: уже озвученные куски не оплачиваются повторно. */
    fun resume(workId: String) {
        val engine = store.job(workId)?.engine ?: return
        // Ключ могли заменить — берём тот, что подключён сейчас.
        val profile = routes()[engine]?.profileId
        store.update(workId) {
            it.copy(status = NarrationJob.Status.QUEUED, problem = null, detail = null, profileId = profile ?: it.profileId)
        }
        enqueue(workId)
    }

    /** Отмена или удаление готовой озвучки: файлы удаляются, в библиотеке вариант помечается недоступным. */
    suspend fun remove(workId: String) {
        val job = store.job(workId) ?: return
        WorkManager.getInstance(context).cancelUniqueWork(workName(workId))
        if (job.variantId != null) {
            val variant = NarrationFilesSource.variantOf(workId)
            repository.removeFiles(variant)
            resolver.invalidate(variant)
        }
        withContext(Dispatchers.IO) { store.delete(workId) }
    }

    /** Готовые главы → ещё одна озвучка книги. */
    suspend fun register(workId: String) {
        val job = store.job(workId) ?: return
        val variant = NarrationFilesSource.variantOf(workId)
        resolver.invalidate(variant)
        val manifest = resolver.manifest(variant)
        val durations = manifest.tracks.mapNotNull { it.durationMs }
        val opened = repository.attachFiles(
            workId = WorkId(workId),
            variantId = variant,
            narrator = "AI · ${job.voice.replaceFirstChar(Char::titlecase)}",
            folderUri = Uri.fromFile(files.folder(workId)).toString(),
            durationMs = durations.takeIf { it.size == manifest.tracks.size }?.sum(),
            chapterCount = manifest.tracks.size,
        )
        repository.setInLibrary(opened.workId, true)
        store.update(workId) { it.copy(narrationId = opened.narrationId.value, variantId = variant.value) }
    }

    fun opened(job: NarrationJob): OpenedBook? {
        val narration = job.narrationId ?: return null
        return OpenedBook(WorkId(job.workId), NarrationId(narration), NarrationFilesSource.variantOf(job.workId))
    }

    private fun enqueue(workId: String) {
        val request = OneTimeWorkRequestBuilder<NarrationWorker>()
            .setInputData(workDataOf(NarrationWorker.KEY_WORK_ID to workId))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(workName(workId), ExistingWorkPolicy.REPLACE, request)
    }

    private fun workName(workId: String) = "narration_$workId"

    private companion object {
        const val OPENROUTER_BASE = "https://openrouter.ai/api/v1"
        const val LINK_ATTEMPTS = 3
        const val MIN_BOOK_CHARS = 500
        const val MAX_PICKED_BYTES = 64L * 1024 * 1024
        const val BACKOFF_SECONDS = 60L
    }
}
