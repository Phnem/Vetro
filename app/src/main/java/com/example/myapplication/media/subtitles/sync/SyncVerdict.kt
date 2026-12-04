package com.example.myapplication.media.subtitles.sync

import kotlin.math.abs
import kotlin.math.roundToLong

/** Сдвиг по одному окну: [atMs] — где в серии оно (центр отрезка реплик), [shiftMs] — на сколько сдвинуть реплики. */
data class WindowShift(val atMs: Long, val shiftMs: Long, val confident: Boolean)

/** Как исправить время реплики: `t' = t * scale + offsetMs`. Постоянный сдвиг — scale = 1. */
data class SyncCorrection(val offsetMs: Long, val scale: Double = 1.0) {
    fun map(ms: Long): Long = (ms * scale + offsetMs).roundToLong()
}

sealed interface SyncVerdict {
    /** Реплики совпадают с речью (расхождение меньше [IN_SYNC_MS]). */
    data object InSync : SyncVerdict

    /** Расходятся. [drift] — расхождение растёт по ходу серии (другой fps), а не постоянное. */
    data class NeedsFix(val correction: SyncCorrection, val drift: Boolean) : SyncVerdict

    /** Уверенных окон мало или они противоречат друг другу: честно не знаем. */
    data object Unknown : SyncVerdict
}

const val IN_SYNC_MS = 500L
private const val MIN_CONFIDENT_WINDOWS = 3
private const val AGREE_MS = 400.0
private const val AGREE_SHARE = 0.6
private const val MIN_DRIFT_MS = 1500.0
private const val MAX_DRIFT_SLOPE = 0.1

/**
 * Решение по окнам. Сначала проверяет постоянный сдвиг (большинство окон сходится к одному числу), затем
 * линейный дрейф (сдвиг растёт со временем: прямая из пар окон по Тейлу–Сену). Дрейф выбирается, только
 * если он за серию набирает не меньше [MIN_DRIFT_MS] и объясняет окна лучше постоянного сдвига.
 */
fun decideSync(windows: List<WindowShift>): SyncVerdict {
    val confident = windows.filter { it.confident }
    if (confident.size < MIN_CONFIDENT_WINDOWS) return SyncVerdict.Unknown

    val medianShift = median(confident.map { it.shiftMs.toDouble() })
    val constantInliers = confident.filter { abs(it.shiftMs - medianShift) <= AGREE_MS }

    val line = theilSen(confident)
    val span = (confident.maxOf { it.atMs } - confident.minOf { it.atMs }).toDouble()
    val lineInliers = line?.let { (a, b) -> confident.filter { abs(it.shiftMs - (a + b * it.atMs)) <= AGREE_MS } }.orEmpty()

    if (line != null && abs(line.second) * span >= MIN_DRIFT_MS && abs(line.second) <= MAX_DRIFT_SLOPE &&
        lineInliers.size >= confident.size * AGREE_SHARE && lineInliers.size > constantInliers.size
    ) {
        return SyncVerdict.NeedsFix(SyncCorrection(Math.round(line.first), 1.0 + line.second), drift = true)
    }

    if (constantInliers.size >= confident.size * AGREE_SHARE) {
        val offset = Math.round(median(constantInliers.map { it.shiftMs.toDouble() }))
        return if (abs(offset) < IN_SYNC_MS) SyncVerdict.InSync else SyncVerdict.NeedsFix(SyncCorrection(offset), drift = false)
    }
    return SyncVerdict.Unknown
}

private fun median(values: List<Double>): Double {
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2
}

/** Прямая `shift = a + b * t` по медиане наклонов всех пар точек; null, если все окна в один момент. */
internal fun theilSen(points: List<WindowShift>): Pair<Double, Double>? {
    val slopes = ArrayList<Double>()
    for (i in points.indices) for (j in i + 1 until points.size) {
        val dt = (points[j].atMs - points[i].atMs).toDouble()
        if (abs(dt) > 1.0) slopes += (points[j].shiftMs - points[i].shiftMs) / dt
    }
    if (slopes.isEmpty()) return null
    val slope = median(slopes)
    val intercept = median(points.map { it.shiftMs - slope * it.atMs })
    return intercept to slope
}
