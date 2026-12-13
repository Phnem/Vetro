package com.example.myapplication.media.download

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

data class MediaJobProgress(
    val jobId: String,
    val status: String, // queued | downloading | paused | success | failed | cancelled
    val progressPct: Int = 0,
    val filePath: String? = null,
    val error: String? = null,
)

/** Общий процент по нескольким загрузкам: уже скачанные серии идут за 100, ждущие очереди — за 0. */
fun overallDownloadPercent(active: List<Int>, finished: Int = 0, queued: Int = 0): Int {
    val count = active.size + finished + queued
    return if (count == 0) 0 else (active.sum() + finished * 100) / count
}

/** In-memory job progress bus for MediaDownloadWorker ↔ UI. */
object MediaJobBus {
    private val flows = ConcurrentHashMap<String, MutableStateFlow<MediaJobProgress>>()
    private val cancelSet = ConcurrentHashMap.newKeySet<String>()

    fun flow(jobId: String): StateFlow<MediaJobProgress> =
        flows.getOrPut(jobId) {
            MutableStateFlow(MediaJobProgress(jobId = jobId, status = "queued"))
        }.asStateFlow()

    fun update(progress: MediaJobProgress) {
        val state = flows.getOrPut(progress.jobId) {
            MutableStateFlow(progress)
        }
        state.value = progress
    }

    /** Начальное состояние загрузки из записи на диске; живое состояние не перетирает. */
    fun seed(progress: MediaJobProgress) {
        flows.putIfAbsent(progress.jobId, MutableStateFlow(progress))
    }

    /** Меняет статус, сохраняя уже набранный процент. */
    fun setStatus(jobId: String, status: String) {
        val prev = flows[jobId]?.value ?: MediaJobProgress(jobId, status)
        update(prev.copy(status = status, error = null))
    }

    fun isCancelRequested(jobId: String): Boolean = cancelSet.contains(jobId)

    /** Просит воркер остановиться (пауза или отмена). */
    fun requestStop(jobId: String, status: String) {
        cancelSet.add(jobId)
        setStatus(jobId, status)
    }

    fun clearCancel(jobId: String) {
        cancelSet.remove(jobId)
    }
}
