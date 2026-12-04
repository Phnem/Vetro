package com.example.myapplication.media.subtitles.sync

import com.example.myapplication.media.subtitles.whisper.SubtitleCue
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Итог проверки: [verdict], окна, по которым он принят, и сколько окон пытались разобрать. */
data class SyncReport(val verdict: SyncVerdict, val windows: List<WindowShift>, val attempted: Int)

/**
 * Проверка «не съехали ли субтитры». Берёт до [SYNC_WINDOWS] отрезков серии, где реплики идут плотно,
 * для каждого вынимает звук с запасом [MARGIN_MS] вокруг, находит речь и сравнивает с репликами.
 * Каждое следующее окно центруется на сдвиге, предсказанном по прежним: так видно и дрейф, когда к концу
 * фильма субтитры уезжают на минуты (другой fps), хотя запас вокруг окна небольшой.
 */
class SubtitleSyncAnalyzer(private val detector: SpeechDetector = EnergySpeechDetector()) {
    /**
     * [audio] отдаёт звук 16 кГц моно за `[fromMs, toMs)`; ошибка чтения одного окна не роняет проверку,
     * окно просто не учитывается. [onProgress] — 0..100.
     */
    suspend fun analyze(
        cues: List<SubtitleCue>,
        durationMs: Long,
        audio: suspend (fromMs: Long, toMs: Long) -> FloatArray,
        onProgress: (Int) -> Unit = {},
    ): SyncReport {
        val starts = planSyncWindows(cues, durationMs)
        val found = ArrayList<WindowShift>()
        for ((index, cueStart) in starts.withIndex()) {
            onProgress(index * 100 / starts.size)
            val centre = cueStart + CUE_WINDOW_MS / 2
            val predicted = predictShift(found.filter { it.confident }, centre)
            val expectedStart = cueStart + predicted
            if (expectedStart < 0) continue

            // Звук начинается кратно шагу сетки до ожидаемого места реплик: так сдвиг не теряет доли шага.
            val marginBins = minOf(MARGIN_MS / ACTIVITY_STEP_MS, expectedStart / ACTIVITY_STEP_MS).toInt()
            val audioFrom = expectedStart - marginBins * ACTIVITY_STEP_MS
            val audioTo = minOf(durationMs, expectedStart + CUE_WINDOW_MS + MARGIN_MS)
            if (audioTo - audioFrom < CUE_WINDOW_MS) continue

            val pcm = try {
                audio(audioFrom, audioTo)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                continue
            }
            val match = withContext(Dispatchers.Default) {
                val speech = detector.detect(pcm)
                // Дрейф fps виден уже внутри окна: пробуем и «как есть», и типичные отношения частот кадров.
                var best: Pair<Double, ShiftEstimate>? = null
                for (scale in FPS_SCALES) {
                    val estimate = estimateShift(speech, cueActivity(cues, cueStart, CUE_BINS, scale), marginBins) ?: continue
                    if (best == null || estimate.z > best.second.z) best = scale to estimate
                }
                best
            } ?: continue
            val (scale, estimate) = match            // Сдвиг считаем в середине отрезка: по таким точкам решение строит прямую «сдвиг от времени».
            val shiftAtCentre = expectedStart + estimate.shiftMs + Math.round(CUE_WINDOW_MS / 2 * scale) - centre
            found += WindowShift(centre, shiftAtCentre, estimate.confident)
        }
        onProgress(100)
        return SyncReport(decideSync(found), found, starts.size)
    }

    private fun predictShift(confident: List<WindowShift>, at: Long): Long {
        if (confident.isEmpty()) return 0
        if (confident.size == 1) return confident[0].shiftMs
        val (a, b) = theilSen(confident) ?: return confident.last().shiftMs
        return Math.round(a + b.coerceIn(-MAX_SLOPE, MAX_SLOPE) * at)
    }
}

/** Как растягивается время реплик, если файл сделан под другую частоту кадров (25/23,976, 25/24, 29,97/23,976 и обратно). */
private val FPS_SCALES = doubleArrayOf(1.0, 1.04271, 0.95904, 1.04167, 0.96, 1.25, 0.8)

const val SYNC_WINDOWS = 5
const val CUE_WINDOW_MS = 60_000L
private const val CUE_BINS = (CUE_WINDOW_MS / ACTIVITY_STEP_MS).toInt()
/** Запас звука с каждой стороны отрезка реплик: в его пределах ищется сдвиг. */
const val MARGIN_MS = 75_000L
private const val MAX_SLOPE = 0.1
private const val SNAP_MS = 90_000L
private const val SCAN_STEP_MS = 10_000L

/**
 * Где брать отрезки реплик: пять точек от 5% до 95% серии, каждая сдвигается в пределах [SNAP_MS] к месту,
 * где реплики идут плотнее всего, но не сплошняком (чередование «говорят — молчат» и даёт привязку).
 * Возвращает начала отрезков по возрастанию; пусто, если серия короче двух отрезков или реплик нет.
 */
fun planSyncWindows(cues: List<SubtitleCue>, durationMs: Long, count: Int = SYNC_WINDOWS): List<Long> {
    val usable = durationMs - CUE_WINDOW_MS
    if (cues.isEmpty() || usable < CUE_WINDOW_MS || count < 1) return emptyList()
    val starts = sortedSetOf<Long>()
    for (k in 0 until count) {
        val share = if (count == 1) 0.5 else 0.05 + 0.9 * k / (count - 1)
        val target = (usable * share).toLong()
        var best = -1L
        var bestScore = 0.0
        var s = (target - SNAP_MS).coerceAtLeast(0)
        val end = (target + SNAP_MS).coerceAtMost(usable)
        while (s <= end) {
            val fill = cueActivity(cues, s, CUE_BINS).average()
            val score = fill * (1 - fill)
            if (fill in MIN_FILL..MAX_FILL && score > bestScore) {
                bestScore = score
                best = s
            }
            s += SCAN_STEP_MS
        }
        if (best >= 0) starts += best
    }
    return starts.toList()
}

private const val MIN_FILL = 0.2
private const val MAX_FILL = 0.9
