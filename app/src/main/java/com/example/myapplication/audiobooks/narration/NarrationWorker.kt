package com.example.myapplication.audiobooks.narration

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.example.myapplication.network.di.BYOK_HTTP_CLIENT
import com.phnem.vetro.R
import com.example.myapplication.audiobooks.narration.vca.VcaException
import io.ktor.client.HttpClient
import java.io.IOException
import kotlinx.coroutines.CancellationException
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.koin.core.component.inject

/**
 * Озвучка книги в фоне. Обрыв сети и квоты — повтор позже с того же места; отказ ключа, деньги и
 * отказ провайдера — остановка с причиной, продолжить можно со страницы книги.
 */
class NarrationWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params), KoinComponent {

    private val store: NarrationStore by inject()
    private val manager: NarrationManager by inject()

    override suspend fun doWork(): Result {
        val workId = inputData.getString(KEY_WORK_ID) ?: return Result.failure()
        val job = store.job(workId) ?: return Result.success()
        if (job.engine == NarrationEngine.PC) return narrateOnPc(job)
        val plan = store.plan(workId) ?: return stop(workId, NarrationJob.Problem.STORAGE, "plan.json")
        val route = manager.route(job.profileId) ?: return stop(workId, NarrationJob.Problem.KEY, null)

        var percent = (job.fraction * 100).toInt()
        promote(job, percent)
        store.update(workId) { it.copy(status = NarrationJob.Status.RUNNING, problem = null, detail = null) }

        val client = NarrationTtsClient(get<HttpClient>(BYOK_HTTP_CLIENT))
        val generator = NarrationGenerator(
            synthesizer = { text ->
                client.synthesize(job.engine, route.config.baseUrl.trimEnd('/'), route.apiKey, job.voice, text)
            },
            encoder = AacChapterEncoder(),
        )
        return try {
            generator.generate(plan, store.directory(workId)) { done, eta ->
                val updated = store.update(workId) { it.copy(doneChars = done, etaSeconds = eta ?: it.etaSeconds) }
                if (updated != null) {
                    val now = (updated.fraction * 100).toInt()
                    if (now != percent) {
                        percent = now
                        notifications().notify(notificationId(workId), notification(updated, percent))
                    }
                }
            }
            manager.register(workId)
            store.update(workId) { it.copy(status = NarrationJob.Status.DONE, doneChars = it.totalChars, etaSeconds = 0) }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: TtsException) {
            when (e.kind) {
                TtsException.Kind.AUTH -> stop(workId, NarrationJob.Problem.KEY, e.message)
                TtsException.Kind.CREDITS -> stop(workId, NarrationJob.Problem.CREDITS, e.message)
                TtsException.Kind.REJECTED -> stop(workId, NarrationJob.Problem.REJECTED, e.message)
                // Суточная квота восстановится сама: ждём сколько угодно.
                TtsException.Kind.RATE_LIMITED -> later(workId, NarrationJob.Problem.LIMIT, e.message, giveUp = false)
                TtsException.Kind.SERVER, TtsException.Kind.FORMAT ->
                    later(workId, NarrationJob.Problem.NETWORK, e.message, giveUp = runAttemptCount >= MAX_ATTEMPTS)
            }
        } catch (e: IOException) {
            if (applicationContext.filesDir.usableSpace < MIN_FREE_BYTES) {
                stop(workId, NarrationJob.Problem.STORAGE, e.message)
            } else {
                later(workId, NarrationJob.Problem.NETWORK, e.message, giveUp = false)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Narration failed", e)
            stop(workId, NarrationJob.Problem.STORAGE, e.message)
        }
    }

    /** Синтез идёт на ПК: здесь только следим за ходом и забираем главы. */
    private suspend fun narrateOnPc(job: NarrationJob): Result {
        val workId = job.workId
        val host = manager.pcHost() ?: return stop(workId, NarrationJob.Problem.UNPAIRED, null)
        var percent = (job.fraction * 100).toInt()
        promote(job, percent)
        store.update(workId) { it.copy(status = NarrationJob.Status.RUNNING, problem = null, detail = null) }
        return try {
            manager.narrateOnPc(host, job) { updated ->
                val now = (updated.fraction * 100).toInt()
                if (now != percent) {
                    percent = now
                    notifications().notify(notificationId(workId), notification(updated, percent))
                }
            }
            // Задание могли удалить, пока забирали последнюю главу.
            if (store.job(workId) != null) {
                manager.register(workId)
                store.update(workId) { it.copy(status = NarrationJob.Status.DONE, doneChars = it.totalChars, etaSeconds = 0) }
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: VcaException) {
            when (e.kind) {
                VcaException.Kind.UNPAIRED -> stop(workId, NarrationJob.Problem.UNPAIRED, null)
                // Компьютер выключен или телефон вне связи: ждём сколько угодно.
                VcaException.Kind.UNREACHABLE ->
                    if (applicationContext.filesDir.usableSpace < MIN_FREE_BYTES) {
                        stop(workId, NarrationJob.Problem.STORAGE, e.message)
                    } else {
                        later(workId, NarrationJob.Problem.OFFLINE, null, giveUp = false)
                    }
                VcaException.Kind.REJECTED, VcaException.Kind.GONE, VcaException.Kind.FAILED ->
                    stop(workId, NarrationJob.Problem.PC, e.message)
            }
        } catch (e: Exception) {
            Log.w(TAG, "PC narration failed", e)
            stop(workId, NarrationJob.Problem.STORAGE, e.message)
        }
    }

    private fun stop(workId: String, problem: NarrationJob.Problem, detail: String?): Result {
        store.update(workId) { it.copy(status = NarrationJob.Status.FAILED, problem = problem, detail = detail) }
        return Result.failure()
    }

    private fun later(workId: String, problem: NarrationJob.Problem, detail: String?, giveUp: Boolean): Result {
        if (giveUp) return stop(workId, problem, detail)
        store.update(workId) { it.copy(status = NarrationJob.Status.WAITING, problem = problem, detail = detail) }
        return Result.retry()
    }

    /** Без переднего плана система остановит долгую работу через 10 минут; отказ не фатален — продолжим позже. */
    private suspend fun promote(job: NarrationJob, percent: Int) {
        try {
            val id = notificationId(job.workId)
            val notification = notification(job, percent)
            setForeground(
                when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                        ForegroundInfo(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                        ForegroundInfo(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                    else -> ForegroundInfo(id, notification)
                },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Foreground promotion rejected", e)
        }
    }

    private fun notifications() = applicationContext.getSystemService(NotificationManager::class.java)

    private fun notification(job: NarrationJob, percent: Int): Notification {
        notifications().createNotificationChannel(
            NotificationChannel(CHANNEL, "AI narration", NotificationManager.IMPORTANCE_LOW),
        )
        return NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ph_waveform)
            .setContentTitle(job.title)
            .setContentText("$percent%")
            .setProgress(100, percent, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun notificationId(workId: String): Int = "narration_$workId".hashCode()

    companion object {
        const val KEY_WORK_ID = "work_id"
        private const val TAG = "NarrationWorker"
        private const val CHANNEL = "narration"
        private const val MAX_ATTEMPTS = 20
        private const val MIN_FREE_BYTES = 100L * 1024 * 1024
    }
}
