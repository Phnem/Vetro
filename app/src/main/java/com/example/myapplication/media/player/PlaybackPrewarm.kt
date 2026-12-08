package com.example.myapplication.media.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.myapplication.media.prefs.PlaybackChoice
import com.example.myapplication.media.source.VetroVideo
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient

/**
 * Прогрев плеера до открытия экрана. Пока на острове идут фразы «ищем поток», Details сам собирает ExoPlayer из найденной ссылки,
 * доводит его до READY (на паузе) и отдаёт экрану плеера: тот забирает готовую сессию вместо своей, и видео идёт сразу.
 * Загрузка получается одна, а не две подряд.
 *
 * Всё живёт на главном потоке: ExoPlayer привязан к потоку создания, а [warm] и [claim] зовут из корутин и композиции на нём.
 * Если экран не забрал сессию за [CLAIM_WINDOW_MS] (пользователь отменил, событие потерялось), она освобождается сама.
 * Любая неудача прогрева — это просто «ничего не прогрето»: экран плеера создаёт свою сессию, как раньше, со всей своей логикой
 * запасных ссылок и сторожа буферизации.
 */
internal object PlaybackPrewarm {
    /** Сколько ждём READY до открытия плеера; не дождались — отдаём плееру то, что уже грузится, и он дожидается сам. */
    const val READY_TIMEOUT_MS = 8_000L

    private const val CLAIM_WINDOW_MS = 30_000L

    private class Slot(val url: String, val session: StreamingPlaybackSession)

    private val slots = HashMap<String, Slot>()
    private val main = Handler(Looper.getMainLooper())

    /**
     * Готовит плеер для [video] с позиции [startPositionMs] и предпочтений [choice] (язык звука и субтитров). Возвращает токен для
     * [claim] или null, если прогреть не вышло (плеер освобождён).
     */
    suspend fun warm(
        context: Context,
        client: OkHttpClient,
        video: VetroVideo,
        startPositionMs: Long,
        choice: PlaybackChoice?,
        timeoutMs: Long = READY_TIMEOUT_MS,
    ): String? {
        val appContext = context.applicationContext
        val session = try {
            StreamingPlaybackSessionFactory.createSession(
                appContext,
                client,
                video,
                cache = StreamDiskCache.forPlayback(appContext),
            )
        } catch (_: Exception) {
            return null
        }
        val player = session.player
        var handedOver = false
        try {
            applyChoice(player, choice)
            player.playWhenReady = false
            if (startPositionMs > 0L) player.seekTo(startPositionMs)
            player.prepare()
            // false — плеер упал; null — не дождались: поток уже грузится, пусть доберёт экран плеера.
            if (withTimeoutOrNull(timeoutMs) { awaitReady(player) } == false) return null
            val token = UUID.randomUUID().toString()
            slots[token] = Slot(video.url, session)
            main.postDelayed({ slots.remove(token)?.session?.player?.release() }, CLAIM_WINDOW_MS)
            handedOver = true
            return token
        } finally {
            // Отмена (ушли с экрана), ошибка плеера и любое исключение: недоставленный плеер не должен остаться жить.
            if (!handedOver) player.release()
        }
    }

    /** Забирает прогретую сессию по [token], если она для [url]; чужую или просроченную освобождает. null — прогрева нет. */
    fun claim(token: String?, url: String): StreamingPlaybackSession? {
        token ?: return null
        val slot = slots.remove(token) ?: return null
        if (slot.url != url) {
            slot.session.player.release()
            return null
        }
        return slot.session
    }

    private suspend fun awaitReady(player: ExoPlayer): Boolean {
        if (player.playbackState == Player.STATE_READY) return true
        val result = CompletableDeferred<Boolean>()
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) result.complete(true)
            }

            override fun onPlayerError(error: PlaybackException) {
                result.complete(false)
            }
        }
        player.addListener(listener)
        try {
            return result.await()
        } finally {
            player.removeListener(listener)
        }
    }

    /** Те же предпочтения звука и субтитров, что экран плеера ставит после старта, но до prepare(): дорожка выбирается один раз. */
    private fun applyChoice(player: ExoPlayer, choice: PlaybackChoice?) {
        choice ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().apply {
            choice.audioLanguage?.let { setPreferredAudioLanguage(it) }
            when {
                choice.subtitlesOff == true -> setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                choice.subtitleLanguage != null -> {
                    setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    setPreferredTextLanguage(choice.subtitleLanguage)
                }
            }
        }.build()
    }
}
