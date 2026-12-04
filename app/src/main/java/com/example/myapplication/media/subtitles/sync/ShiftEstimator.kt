package com.example.myapplication.media.subtitles.sync

import kotlin.math.sqrt

/**
 * Лучшее совпадение дорожки реплик с речью. [shiftMs] > 0: реплики нужно сдвинуть позже (голос звучит
 * позже, чем написано). [peak] — коэффициент корреляции в лучшей точке, [z] — на сколько стандартных
 * отклонений пик выше среднего по всем положениям. У несвязанных дорожек z в 99% случаев меньше 3,
 * у настоящего совпадения 3,9–5 и выше. Планка окна нарочно не слишком строгая: итоговое решение
 * принимается только если несколько окон сошлись на одном сдвиге (или одной прямой).
 */
data class ShiftEstimate(val shiftMs: Long, val peak: Float, val z: Float) {
    val confident: Boolean get() = z >= MIN_Z && peak >= MIN_PEAK

    companion object {
        const val MIN_Z = 3.5f
        const val MIN_PEAK = 0.4f
    }
}

/**
 * Скользит дорожкой реплик [cue] по дорожке речи [speech] (обе в сетке [ACTIVITY_STEP_MS]) и ищет место с
 * наибольшей корреляцией Пирсона. [cueStartInSpeech] — где [cue] лежит в [speech], если бы сдвига не
 * было: найденное смещение отсчитывается от этой точки. Возможный сдвиг ограничен запасом звука вокруг.
 * Null — сравнивать нечего (нет речи, нет реплик, ровная дорожка).
 */
fun estimateShift(speech: FloatArray, cue: FloatArray, cueStartInSpeech: Int): ShiftEstimate? {
    val m = cue.size
    val positions = speech.size - m + 1
    if (m < MIN_CUE_BINS || positions < 3) return null

    val cueMean = cue.average()
    var cueVar = 0.0
    for (v in cue) cueVar += (v - cueMean) * (v - cueMean)
    if (cueVar < 1e-6) return null

    // Суммы и суммы квадратов речи на любом отрезке — через префиксы, чтобы не пересчитывать на каждом сдвиге.
    val prefix = DoubleArray(speech.size + 1)
    val prefixSq = DoubleArray(speech.size + 1)
    for (i in speech.indices) {
        prefix[i + 1] = prefix[i] + speech[i]
        prefixSq[i + 1] = prefixSq[i] + speech[i] * speech[i]
    }

    val score = FloatArray(positions)
    var comparable = false
    for (p in 0 until positions) {
        val sum = prefix[p + m] - prefix[p]
        val mean = sum / m
        val variance = prefixSq[p + m] - prefixSq[p] - m * mean * mean
        if (variance < 1e-6) continue
        comparable = true
        var dot = 0.0
        for (i in 0 until m) dot += cue[i] * speech[p + i]
        val covariance = dot - m * cueMean * mean
        score[p] = (covariance / sqrt(cueVar * variance)).toFloat()
    }
    // Речи нигде нет (тишина, ровный шум): сравнивать не с чем.
    if (!comparable) return null

    var best = 0
    var total = 0.0
    for (p in 0 until positions) {
        total += score[p]
        if (score[p] > score[best]) best = p
    }
    val mean = total / positions
    var spread = 0.0
    for (v in score) spread += (v - mean) * (v - mean)
    val deviation = sqrt(spread / positions)
    if (deviation < 1e-6) return null

    // Парабола через три точки уточняет пик до долей шага сетки.
    var fraction = 0.0
    if (best in 1 until positions - 1) {
        val a = score[best - 1].toDouble()
        val b = score[best].toDouble()
        val c = score[best + 1].toDouble()
        val denominator = a - 2 * b + c
        if (denominator < -1e-9) fraction = (0.5 * (a - c) / denominator).coerceIn(-0.5, 0.5)
    }
    val shiftMs = Math.round(((best - cueStartInSpeech) + fraction) * ACTIVITY_STEP_MS)
    return ShiftEstimate(shiftMs, score[best], ((score[best] - mean) / deviation).toFloat())
}

private const val MIN_CUE_BINS = 100
