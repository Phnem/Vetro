package com.example.myapplication.media.download

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.myapplication.media.StorageCleanup
import java.io.File

/** Запуск, пауза, продолжение и отмена загрузки — общие для экрана серий и уведомления. */
object DownloadControl {

    fun start(context: Context, record: DownloadJobRecord) {
        DownloadJobStore.from(context)
            .save(record.copy(state = DownloadJobState.QUEUED, waitsForForeground = false))
        MediaJobBus.clearCancel(record.jobId)
        MediaJobBus.setStatus(record.jobId, "queued")
        DownloadNotifications.dismissPaused(context, record.jobId)
        val request = OneTimeWorkRequestBuilder<MediaDownloadWorker>()
            .setInputData(
                workDataOf(
                    MediaDownloadWorker.KEY_JOB_ID to record.jobId,
                    MediaDownloadWorker.KEY_URL to record.url,
                    MediaDownloadWorker.KEY_LABEL to record.label,
                    MediaDownloadWorker.KEY_OUT_DIR to record.outDir,
                    MediaDownloadWorker.KEY_EPISODE to record.episode,
                    MediaDownloadWorker.KEY_ANIME_ID to record.animeId,
                    MediaDownloadWorker.KEY_QUALITY to record.quality,
                    MediaDownloadWorker.KEY_DURATION_SEC to record.durationSec,
                    MediaDownloadWorker.KEY_HEADERS_JSON to record.headersJson,
                    MediaDownloadWorker.KEY_CANDIDATES_JSON to record.candidatesJson,
                )
            )
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(MediaDownloadWorker.WORK_NAME)
            .addTag(record.jobId)
            .build()
        WorkManager.getInstance(context)
            .enqueueUniqueWork(workName(record.jobId), ExistingWorkPolicy.REPLACE, request)
    }

    fun pause(context: Context, jobId: String) {
        val record = DownloadJobStore.from(context)
            .update(jobId) { it.copy(state = DownloadJobState.PAUSED) } ?: return
        MediaJobBus.requestStop(jobId, "paused")
        WorkManager.getInstance(context).cancelUniqueWork(workName(jobId))
        DownloadNotifications.showPaused(context, record, interrupted = false)
    }

    fun resume(context: Context, jobId: String) {
        val record = DownloadJobStore.from(context).read(jobId) ?: return
        start(context, record)
    }

    /** Приложение снова на экране: квота сброшена, остановленные по ней загрузки идут дальше. */
    fun resumeWaitingForForeground(context: Context) {
        DownloadJobStore.from(context).all()
            .filter { it.waitsForForeground && it.state == DownloadJobState.PAUSED }
            .forEach { start(context, it) }
    }

    fun cancel(context: Context, jobId: String) {
        val store = DownloadJobStore.from(context)
        val record = store.read(jobId)
        stop(context, store, jobId)
        if (record != null) deletePartials(context, record)
    }

    /** Новая загрузка той же серии вытесняет прежнюю: писать в одни файлы вдвоём нельзя. */
    fun supersede(context: Context, record: DownloadJobRecord) {
        val store = DownloadJobStore.from(context)
        store.all()
            .filter { it.jobId != record.jobId && it.outDir == record.outDir && it.episode == record.episode }
            .forEach { stop(context, store, it.jobId) }
    }

    /** Стирает недокачанное. Торрент-папка общая на сезон — пока ею кто-то пользуется, она остаётся. */
    fun deletePartials(context: Context, record: DownloadJobRecord) {
        val outDir = File(record.outDir)
        DownloadPartials.delete(DownloadPartials.episodeFile(outDir, record.episode))
        val shared = DownloadJobStore.from(context).all().any { it.outDir == record.outDir }
        if (!shared) {
            StorageCleanup.torrentDownloadDir(context.noBackupFilesDir, outDir).deleteRecursively()
        }
    }

    private fun stop(context: Context, store: DownloadJobStore, jobId: String) {
        store.remove(jobId)
        MediaJobBus.requestStop(jobId, "cancelled")
        WorkManager.getInstance(context).cancelUniqueWork(workName(jobId))
        DownloadNotifications.dismissPaused(context, jobId)
    }

    private fun workName(jobId: String) = "${MediaDownloadWorker.WORK_NAME}_$jobId"
}
