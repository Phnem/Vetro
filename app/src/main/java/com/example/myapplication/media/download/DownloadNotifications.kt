package com.example.myapplication.media.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat

/** Уведомления загрузки: идущая (полоса, «Пауза», «Отменить») и стоящая на паузе («Продолжить»). */
object DownloadNotifications {

    fun idFor(jobId: String): Int = (jobId.hashCode() and Int.MAX_VALUE).coerceAtLeast(1)

    /** Пока процент неизвестен (источник не назвал размер) — бегущая полоса, дальше 1…100%. */
    fun progress(context: Context, jobId: String, episode: Int, percent: Int): Notification =
        builder(context)
            .setContentText(text("Загрузка видео", episode, percent))
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setProgress(100, percent, percent <= 0)
            .addAction(0, "Пауза", action(context, ACTION_PAUSE, jobId))
            .addAction(0, "Отменить", action(context, ACTION_CANCEL, jobId))
            .build()

    fun showPaused(context: Context, record: DownloadJobRecord, interrupted: Boolean) {
        val title = if (interrupted) "Загрузка прервалась, пауза" else "Загрузка на паузе"
        val notification = builder(context)
            .setContentText(text(title, record.episode, record.percent))
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .addAction(0, "Продолжить", action(context, ACTION_RESUME, record.jobId))
            .addAction(0, "Отменить", action(context, ACTION_CANCEL, record.jobId))
            .build()
        runCatching { manager(context).notify(PAUSED_TAG, idFor(record.jobId), notification) }
    }

    /**
     * Android исчерпал квоту фоновой загрузки. Кнопки «Продолжить» здесь нет: пока приложение не
     * открыли, загрузка всё равно не пойдёт, а после открытия продолжится сама.
     */
    fun showPausedByDailyLimit(context: Context, record: DownloadJobRecord) {
        val message = text("Лимит фоновой загрузки Android", record.episode, record.percent) +
            ". Откройте Vetro — загрузка продолжится"
        val builder = builder(context)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .addAction(0, "Отменить", action(context, ACTION_CANCEL, record.jobId))
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let { launch ->
            builder.setContentIntent(
                PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE),
            )
        }
        runCatching { manager(context).notify(PAUSED_TAG, idFor(record.jobId), builder.build()) }
    }

    fun dismissPaused(context: Context, jobId: String) {
        runCatching { manager(context).cancel(PAUSED_TAG, idFor(jobId)) }
    }

    /** Убирает уведомление идущей загрузки, если его успели обновить после остановки. */
    fun dismissProgress(context: Context, jobId: String) {
        runCatching { manager(context).cancel(idFor(jobId)) }
    }

    fun notifyProgress(context: Context, jobId: String, episode: Int, percent: Int) {
        runCatching { manager(context).notify(idFor(jobId), progress(context, jobId, episode, percent)) }
    }

    private fun text(title: String, episode: Int, percent: Int): String = buildString {
        append(title)
        if (episode > 1) append(" · серия ").append(episode)
        if (percent > 0) append(" · ").append(percent).append('%')
    }

    private fun builder(context: Context): NotificationCompat.Builder {
        ensureChannel(context)
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setContentTitle("Vetro")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOnlyAlertOnce(true)
    }

    private fun action(context: Context, action: String, jobId: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, DownloadControlReceiver::class.java)
                .setAction(action)
                // Разный data делает PendingIntent разных загрузок разными объектами.
                .setData(Uri.fromParts("vetro-download", jobId, null)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun ensureChannel(context: Context) {
        val manager = manager(context)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Загрузки видео", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Прогресс загрузки эпизодов"
                setShowBadge(false)
            }
        )
    }

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    const val ACTION_PAUSE = "com.phnem.vetro.download.PAUSE"
    const val ACTION_RESUME = "com.phnem.vetro.download.RESUME"
    const val ACTION_CANCEL = "com.phnem.vetro.download.CANCEL"

    private const val CHANNEL_ID = "vetro_media_download"
    private const val PAUSED_TAG = "download_paused"
}

/** Кнопки в уведомлении. Файлы стираются не на главном потоке. */
class DownloadControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val jobId = intent.data?.schemeSpecificPart ?: return
        val app = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                when (intent.action) {
                    DownloadNotifications.ACTION_PAUSE -> DownloadControl.pause(app, jobId)
                    DownloadNotifications.ACTION_RESUME -> DownloadControl.resume(app, jobId)
                    DownloadNotifications.ACTION_CANCEL -> DownloadControl.cancel(app, jobId)
                }
            } finally {
                pending.finish()
            }
        }.start()
    }
}
