package com.example.myapplication.ui.design

import androidx.compose.animation.core.SpringSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.first

/**
 * Значение на пружине, цель которой может двигаться каждый кадр: за пальцем или за перелистываемой страницей.
 * `Animatable` с каждой новой целью начинает заново и стоял бы на месте, пока цель движется.
 */
@Stable
internal class Follower(initial: Float, spec: SpringSpec<Float>) {
    private val stiffness = spec.stiffness
    private val friction = 2f * spec.dampingRatio * sqrt(spec.stiffness)
    var value by mutableFloatStateOf(initial)
        private set
    /** Единиц в секунду. */
    var velocity by mutableFloatStateOf(0f)
        private set

    suspend fun follow(target: () -> Float) {
        // «Отключить анимации» в системе: значение сразу встаёт на место.
        val still = currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f
        while (true) {
            val goal = snapshotFlow(target).first { abs(it - value) > REST || abs(velocity) > REST }
            if (still) { value = goal; velocity = 0f; continue }
            var last = withFrameNanos { it }
            do {
                val now = withFrameNanos { it }
                step(target(), ((now - last) / 1_000_000L).toInt().coerceIn(0, 64))
                last = now
            } while (abs(target() - value) > REST || abs(velocity) > REST * 20f)
            value = target(); velocity = 0f
        }
    }

    private fun step(target: Float, millis: Int) {
        var at = value
        var speed = velocity
        // Шаг в миллисекунду: хватает самой жёсткой пружине и ничего не стоит рядом с работой кадра.
        repeat(millis) {
            speed += (stiffness * (target - at) - friction * speed) * .001f
            at += speed * .001f
        }
        value = at; velocity = speed
    }

    private companion object { const val REST = .0005f }
}

@Composable
internal fun rememberFollower(spec: SpringSpec<Float>, target: () -> Float): Follower {
    val goal by rememberUpdatedState(target)
    val follower = remember { Follower(target(), spec) }
    LaunchedEffect(follower) { follower.follow { goal() } }
    return follower
}
