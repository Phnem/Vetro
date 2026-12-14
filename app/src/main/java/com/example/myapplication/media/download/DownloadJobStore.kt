package com.example.myapplication.media.download

import android.content.Context
import com.example.myapplication.network.AppJson
import kotlinx.serialization.Serializable
import java.io.File

enum class DownloadJobState { QUEUED, RUNNING, PAUSED }

/** Всё, что нужно, чтобы показать загрузку после перезапуска приложения и запустить её заново. */
@Serializable
data class DownloadJobRecord(
    val jobId: String,
    val animeId: String,
    val outDir: String,
    val episode: Int,
    val url: String,
    val label: String,
    val quality: String,
    val durationSec: Int = -1,
    val headersJson: String = "",
    val candidatesJson: String = "",
    val state: DownloadJobState = DownloadJobState.QUEUED,
    val percent: Int = 0,
    /** На паузу поставил Android: кончилась квота фоновой загрузки. Продолжится при открытии приложения. */
    val waitsForForeground: Boolean = false,
) {
    /**
     * Android 15+ даёт фоновым загрузкам 6 часов в сутки и сбрасывает счёт, когда приложение
     * открывают, поэтому до этого момента продолжать бесполезно.
     */
    fun pausedByDailyLimit() = copy(state = DownloadJobState.PAUSED, waitsForForeground = true)
}

enum class DownloadStart { RUN, STAY_PAUSED, PAUSE_AFTER_CRASH }

/**
 * Запускать ли загрузку. [state] = RUNNING значит, что прошлый запуск не дошёл ни до конца, ни до
 * штатной остановки — процесс умер вместе с ним. Такую загрузку само приложение не поднимает:
 * иначе вылет на ней повторялся бы при каждом входе. То же для загрузки из старой версии без
 * записи, которая уже запускалась ([runAttempt] > 0).
 */
fun decideDownloadStart(state: DownloadJobState?, runAttempt: Int): DownloadStart = when {
    state == DownloadJobState.PAUSED -> DownloadStart.STAY_PAUSED
    state == DownloadJobState.RUNNING -> DownloadStart.PAUSE_AFTER_CRASH
    state == null && runAttempt > 0 -> DownloadStart.PAUSE_AFTER_CRASH
    else -> DownloadStart.RUN
}

/** По файлу на загрузку. Записи лежат вне резервной копии: в них ссылки и заголовки источника. */
class DownloadJobStore(private val dir: File) {

    fun read(jobId: String): DownloadJobRecord? = synchronized(LOCK) { load(file(jobId)) }

    fun waitsForForeground(jobId: String): Boolean = read(jobId)?.waitsForForeground == true

    fun all(): List<DownloadJobRecord> = synchronized(LOCK) {
        dir.listFiles { file -> file.extension == "json" }.orEmpty().mapNotNull(::load)
    }

    fun save(record: DownloadJobRecord): Unit = synchronized(LOCK) {
        dir.mkdirs()
        val target = file(record.jobId)
        val tmp = File(dir, "${record.jobId}.tmp")
        tmp.writeText(AppJson.encodeToString(DownloadJobRecord.serializer(), record))
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    /** Меняет существующую запись; отменённая (удалённая) загрузка этим не воскресает. */
    fun update(jobId: String, change: (DownloadJobRecord) -> DownloadJobRecord): DownloadJobRecord? =
        synchronized(LOCK) { load(file(jobId))?.let(change)?.also(::save) }

    fun remove(jobId: String): Unit = synchronized(LOCK) {
        file(jobId).delete()
    }

    private fun file(jobId: String) = File(dir, "$jobId.json")

    private fun load(file: File): DownloadJobRecord? = runCatching {
        AppJson.decodeFromString(DownloadJobRecord.serializer(), file.readText())
    }.getOrNull()

    companion object {
        private val LOCK = Any()

        fun from(context: Context) = DownloadJobStore(File(context.noBackupFilesDir, "download_jobs"))
    }
}
