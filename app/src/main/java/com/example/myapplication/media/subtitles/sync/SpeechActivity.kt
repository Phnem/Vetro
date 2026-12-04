package com.example.myapplication.media.subtitles.sync

import com.example.myapplication.media.subtitles.whisper.SubtitleCue
import kotlin.math.log10

/** Шаг дорожек активности: всё сравнение «речь против реплик» идёт в такой сетке. */
const val ACTIVITY_STEP_MS = 100

/**
 * Где в звуке говорят. Результат — по одному числу 0..1 на каждые [ACTIVITY_STEP_MS] от начала [pcm]
 * (16 кГц, моно). Не распознавание: важно только «есть голос / нет».
 *
 * VETRO-TAIL[speech-activity]: сейчас [EnergySpeechDetector] (энергия речевой полосы, без модели).
 * Точнее будет Silero VAD через whisper.cpp (`whisper_vad_*` уже собран, JNI-обёртки нет): класс с этим
 * интерфейсом и замена в `SubtitleSyncAnalyzer` — остальная цепочка не меняется.
 */
interface SpeechDetector {
    fun detect(pcm: FloatArray, sampleRate: Int = SYNC_SAMPLE_RATE): FloatArray
}

const val SYNC_SAMPLE_RATE = 16_000

/**
 * Детектор по громкости: предыскажение (срезает гул и низкий шум), уровень в децибелах на каждые 100 мс,
 * порог между «полом» (10-й перцентиль) и «потолком» (95-й). Музыка и взрывы дают ложные «голоса», поэтому
 * решение по сдвигу принимается по нескольким окнам, а не по одному.
 */
class EnergySpeechDetector : SpeechDetector {
    override fun detect(pcm: FloatArray, sampleRate: Int): FloatArray {
        val bin = sampleRate * ACTIVITY_STEP_MS / 1000
        val bins = pcm.size / bin
        if (bins < MIN_BINS) return FloatArray(bins)

        val db = FloatArray(bins)
        var previous = 0f
        for (b in 0 until bins) {
            var sum = 0.0
            for (i in b * bin until (b + 1) * bin) {
                val emphasized = pcm[i] - PRE_EMPHASIS * previous
                previous = pcm[i]
                sum += emphasized * emphasized
            }
            db[b] = (10 * log10(sum / bin + 1e-10)).toFloat()
        }

        val sorted = db.sortedArray()
        val floor = sorted[(bins * 0.10f).toInt()]
        val ceiling = sorted[((bins * 0.95f).toInt()).coerceAtMost(bins - 1)]
        val range = ceiling - floor
        // Ровный шум или тишина: различить нечего, пусть окно отсеется как неуверенное.
        if (range < MIN_RANGE_DB) return FloatArray(bins)

        val threshold = floor + 0.35f * range
        val ramp = 0.15f * range
        val raw = FloatArray(bins) { ((db[it] - threshold) / ramp).coerceIn(0f, 1f) }
        return smooth(raw, SMOOTH_BINS)
    }

    private fun smooth(values: FloatArray, width: Int): FloatArray {
        val half = width / 2
        return FloatArray(values.size) { i ->
            val from = (i - half).coerceAtLeast(0)
            val to = (i + half).coerceAtMost(values.lastIndex)
            var sum = 0f
            for (j in from..to) sum += values[j]
            sum / (to - from + 1)
        }
    }

    private companion object {
        const val PRE_EMPHASIS = 0.97f
        const val MIN_BINS = 50
        const val MIN_RANGE_DB = 6f
        // Реплика покрывает фразу целиком, с паузами между словами: речь сглаживаем до ~0,7 с.
        const val SMOOTH_BINS = 7
    }
}

/**
 * Дорожка реплик в той же сетке: 1 там, где идёт хотя бы одна реплика, иначе 0. [fromMs] — начало
 * окна, [bins] — сколько ячеек. [timeScale] растягивает время реплик от [fromMs] (1,0427 — файл под
 * 23,976 к/с на видео в 25): так сравнивается дорожка, у которой сдвиг растёт прямо внутри окна.
 */
fun cueActivity(cues: List<SubtitleCue>, fromMs: Long, bins: Int, timeScale: Double = 1.0): FloatArray {
    val track = FloatArray(bins)
    for (cue in cues) {
        val first = Math.floor((cue.startMs - fromMs) * timeScale / ACTIVITY_STEP_MS).toInt().coerceAtLeast(0)
        val last = Math.floor(((cue.endMs - fromMs) * timeScale - 1) / ACTIVITY_STEP_MS).toInt().coerceAtMost(bins - 1)
        for (i in first..last) track[i] = 1f
    }
    return track
}
