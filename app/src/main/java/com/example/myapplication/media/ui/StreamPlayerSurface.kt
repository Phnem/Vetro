package com.example.myapplication.media.ui

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import com.example.myapplication.media.subtitles.OpenSubtitlesUi
import com.example.myapplication.media.subtitles.SubtitleMenuAction
import com.example.myapplication.media.subtitles.SubtitlePage
import com.example.myapplication.media.subtitles.sync.SyncState
import com.example.myapplication.media.subtitles.WhisperUi
import com.example.myapplication.media.subtitles.subtitleMenu
import com.example.myapplication.media.subtitles.cloud.isCloudTrackKey
import com.example.myapplication.media.subtitles.cloud.isGeneratedTrackKey
import com.example.myapplication.media.subtitles.cloud.isWyzieFileKey
import com.example.myapplication.media.subtitles.iso2
import com.example.myapplication.media.subtitles.subtitleParents
import com.example.myapplication.media.subtitles.whisper.SubtitleCue
import com.example.myapplication.media.subtitles.whisper.WhisperProgress
import com.example.myapplication.media.subtitles.whisper.WhisperStatus
import android.view.View
import android.view.ViewGroup
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.text.CueGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.myapplication.localplayer.ui.AudioTrackOption
import com.example.myapplication.localplayer.ui.SubtitleOption
import com.example.myapplication.localplayer.ui.playerIsRu
import com.example.myapplication.media.source.VetroSubtitleTrack
import com.example.myapplication.media.subtitles.SubtitleOffer
import com.example.myapplication.localplayer.ui.ImmersivePlayerWindow
import com.example.myapplication.localplayer.ui.rememberMediaSkipPlayback
import com.example.myapplication.localplayer.ui.rememberPlaybackClock
import com.example.myapplication.localplayer.ui.PlayerControlsOverlay
import com.example.myapplication.ui.shared.loading.BubbleClusterLoader
import com.example.myapplication.localplayer.ui.PlayerPinchState
import com.example.myapplication.localplayer.ui.VideoFit
import com.example.myapplication.media.source.VetroVideo
import com.example.myapplication.ui.shared.theme.MotionTokens
import kotlin.math.max

/**
 * Показ на телевизоре глазами поверхности плеера: чем управлять ([player] — телевизор как Media3
 * Player) и что написать вместо кадра.
 */
data class RemoteSurface(
    val player: Player,
    val deviceName: String,
    val status: String?,
    /** Субтитры, которые приёмник умеет показать (пусто — меню субтитров скрыто). */
    val subtitleTracks: List<com.example.myapplication.media.remote.RemoteTrack> = emptyList(),
    val activeSubtitleId: Long? = null,
    /** null — выключить субтитры на ТВ. */
    val onSelectSubtitle: (Long?) -> Unit = {},
)

/** The custom Exo controls applied to a remote, header-aware player. */
@Composable
fun StreamPlayerSurface(
    player: ExoPlayer,
    video: VetroVideo,
    renditions: List<VetroVideo> = emptyList(),
    onSelectRendition: (VetroVideo) -> Unit = {},
    title: String,
    episodeNumber: Int,
    malId: Int?,
    anilistId: Int?,
    /** Для IntroDB у кино и сериалов; у аниме разметку дают AniSkip/Anime-Skip. */
    imdbId: String? = null,
    seasonNumber: Int? = null,
    isMovie: Boolean = false,
    autoSkipEnabled: Boolean,
    isInPip: Boolean,
    onEnterPip: () -> Unit,
    onRotate: () -> Unit,
    onBack: () -> Unit,
    /**
     * Есть ли соседняя серия ПО НОМЕРУ (`EpisodeRange`). Доступность её ссылки — другое состояние:
     * поверхность о ней не знает, резолв живёт в активности.
     */
    hasPrevEpisode: Boolean = false,
    hasNextEpisode: Boolean = false,
    onPrevEpisode: () -> Unit = {},
    onNextEpisode: () -> Unit = {},
    /** Идёт резолв ссылки или переключение серии; показывается локальный индикатор в контролах. */
    loading: Boolean = false,
    /** Раздел OpenSubtitles меню «Субтитры» (BYOK). */
    openSubtitles: OpenSubtitlesUi = OpenSubtitlesUi(configured = false, offers = emptyList(), searching = false),
    onLoadSubtitle: (SubtitleOffer) -> Unit = {},
    /** Пользователь выбрал звуковую дорожку этого языка — запомнить для тайтла и его типа. */
    onAudioLanguageChosen: (String) -> Unit = {},
    /** Пользователь выбрал субтитры (язык) или выключил их — запомнить для тайтла и его типа. */
    onSubtitlesChosen: (language: String?, off: Boolean) -> Unit = { _, _ -> },
    /** Раздел «Создать на устройстве» (Whisper) и готовые реплики для показа поверх кадра. */
    whisper: WhisperUi? = null,
    whisperCues: List<SubtitleCue> = emptyList(),
    onSubtitleMenuAction: (SubtitleMenuAction) -> Unit = {},
    onHideWhisper: () -> Unit = {},
    /** Id подгруженной дорожки: включить, как только она появится в плеере. */
    pendingSubtitleId: String? = null,
    onPendingSubtitleApplied: () -> Unit = {},
    /** Идёт показ на ТВ: элементы управления ведут телевизор, кадр телефона скрыт. */
    remote: RemoteSurface? = null,
    /** Кнопка «Воспроизвести на…» в доке; null — нет. */
    remoteButton: com.example.myapplication.media.remote.ui.RemoteButtonState? = null,
    onRemote: () -> Unit = {},
    onRemoteLongPress: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // Кем управляют кнопки, шкала и жесты: телефоном или телевизором.
    val controlPlayer: Player = remote?.player ?: player
    var isPlaying by remember(controlPlayer) { mutableStateOf(controlPlayer.isPlaying) }
    var isBuffering by remember(controlPlayer) { mutableStateOf(controlPlayer.playbackState != Player.STATE_READY) }
    val showLoading = shouldShowStreamLoading(
        requestPending = loading,
        playerBuffering = isBuffering,
    )
    // Позицию поверхность не читает: см. PlaybackClock.
    val clock = rememberPlaybackClock(controlPlayer, isPlaying)
    var embeddedAudioTracks by remember(player) {
        mutableStateOf<List<AudioTrackOption>>(emptyList())
    }
    var tracksSnapshot by remember(player) { mutableStateOf(player.currentTracks) }
    var speed by remember(player) { mutableFloatStateOf(1f) }
    // Не привязано к player: источник меняется пересозданием плеера (озвучка, фолбэк, обновление
    // ссылки), и развёрнутый на весь экран кадр не должен сбрасываться вместе с ним. Под новое
    // соотношение сторон cropScale пересчитывается сам.
    var fit by remember { mutableStateOf(VideoFit.ORIGINAL) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    // PlayerView кадра: слой реплик (PlayerCueOverlay) включает у него SubtitleView для картиночных дорожек.
    val playerViewHolder = remember { arrayOfNulls<PlayerView>(1) }
    var videoAspect by remember(player) { mutableFloatStateOf(16f / 9f) }
    val viewportAspect = viewportSize.width.toFloat() / viewportSize.height.coerceAtLeast(1)
    val cropScale = max(
        viewportAspect / videoAspect.coerceAtLeast(0.01f),
        videoAspect / viewportAspect.coerceAtLeast(0.01f),
    ).coerceIn(1f, 2.5f)
    val animatedVideoScale by animateFloatAsState(
        targetValue = if (fit == VideoFit.CROP) cropScale else 1f,
        animationSpec = MotionTokens.standard(),
        label = "streamVideoFitScale",
    )
    val allStudioTracks = remember(renditions, video.url) {
        renditions
            .filter { !it.sourceName.isNullOrBlank() }
            .distinctBy { it.sourceName }
            // В списке озвучек сначала голоса, переводы-субтитры («… (субтитры)») — после.
            .sortedBy { it.sourceName.orEmpty().contains("субтитр", ignoreCase = true) || it.sourceName.orEmpty().contains("subtitles", ignoreCase = true) }
            .map { rendition ->
                AudioTrackOption(
                    id = "rendition:${rendition.url}",
                    label = rendition.sourceName.orEmpty(),
                    isSelected = rendition.url == video.url,
                    groupIndex = -1,
                    trackIndex = -1,
                    renditionUrl = rendition.url,
                )
            }
    }
    // Multiple embedded tracks remain available together with whole-studio renditions supplied by
    // separate providers. When there is nothing to choose between, the lone track is still listed:
    // the audio button must open a menu (with that one entry), not sit dead.
    val audioTracks = (
        allStudioTracks.takeIf { it.size > 1 }.orEmpty() +
            embeddedAudioTracks.takeIf { it.size > 1 }.orEmpty()
        ).ifEmpty { allStudioTracks.ifEmpty { embeddedAudioTracks } }

    val ru = playerIsRu()
    var subtitlePage by remember { mutableStateOf(SubtitlePage.ROOT) }
    val textTracks = remember(tracksSnapshot, ru) { tracksSnapshot.textTracks(ru) }
    val whisperUi = whisper ?: WhisperUi()
    // Дорожка OpenSubtitles включена — это отдельный источник, не «встроенная»: выбран ровно один.
    val openSubtitlesUi = remember(openSubtitles, textTracks) {
        // Файл Wyzie и ИИ-перевод файла серии — «Поиск субтитров»; перевод распознанного Whisper — «Генерация»; остальное — OpenSubtitles.
        val generatedOn = textTracks.userAdded.any { (key, option) -> isGeneratedTrackKey(key) && option.isSelected }
        val searchOn = textTracks.userAdded.any { (key, option) ->
            ((isCloudTrackKey(key) && !isGeneratedTrackKey(key)) || isWyzieFileKey(key)) && option.isSelected
        }
        val osOn = textTracks.userAdded.any { (key, option) ->
            !isCloudTrackKey(key) && !isWyzieFileKey(key) && option.isSelected
        }
        // «Синхронизация» — только когда включена подгруженная дорожка; состояние, оставшееся от другой, начинается заново.
        val selectedKey = textTracks.userAdded.entries.firstOrNull { it.value.isSelected }?.key
        val sync = openSubtitles.sync?.let { state ->
            when {
                selectedKey == null -> null
                state.keys.isEmpty() || selectedKey in state.keys -> state
                else -> SyncState.Idle
            }
        }
        openSubtitles.copy(active = osOn, cloud = openSubtitles.cloud?.copy(searchActive = searchOn, generatedActive = generatedOn), sync = sync)
    }
    val subtitleOptions = remember(subtitlePage, textTracks, openSubtitlesUi, whisperUi, ru) {
        subtitleMenu(subtitlePage, textTracks.embedded, openSubtitlesUi, whisperUi, ru).map { option ->
            // Уже подгруженное предложение OpenSubtitles выбирается как дорожка, без повторной загрузки.
            option.externalKey?.toLongOrNull()?.let(textTracks.userAdded::get) ?: option
        }
    }
    val subtitleParentRows = remember(subtitlePage, ru) {
        subtitleParents(subtitlePage, ru)
    }
    // Субтитры Whisper заменяют дорожки плеера, а не накладываются на них: пока они на экране,
    // выбранная дорожка выключается (в том числе включённая плеером сама по языку).
    val whisperShowingNow = whisperUi.showing && remote == null
    LaunchedEffect(player, tracksSnapshot, whisperShowingNow) {
        if (whisperShowingNow && tracksSnapshot.groups.any { it.type == C.TRACK_TYPE_TEXT && it.isSelected }) {
            player.disableTextTracks()
        }
    }
    // Подгруженная дорожка появляется в плеере после пересборки источника — тогда и включаем её.
    LaunchedEffect(player, tracksSnapshot, pendingSubtitleId) {
        val pending = pendingSubtitleId ?: return@LaunchedEffect
        if (player.selectTextTrackById(pending)) onPendingSubtitleApplied()
    }

    val skipPlayback = rememberMediaSkipPlayback(
        player = player,
        mediaId = video.url,
        diagnosticEpisodeKey =
            "stream:${malId ?: anilistId ?: title.hashCode()}:$episodeNumber",
        episodeNumber = episodeNumber,
        anilistId = anilistId,
        malId = malId,
        durationMs = clock.durationMs,
        positionMs = clock.position,
        // Пропуск заставок сдвигает плеер телефона; на время показа на ТВ он не работает.
        autoSkipEnabled = autoSkipEnabled && remote == null,
        exactTimestamps = video.timestamps,
        exactOrigin = video.sourceName,
        reference = video.skipReference,
        imdbId = imdbId,
        seasonNumber = seasonNumber,
        isMovie = isMovie,
    )
    val activeSegment = skipPlayback.activeSegment

    DisposableEffect(controlPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
            }
        }
        controlPlayer.addListener(listener)
        onDispose { controlPlayer.removeListener(listener) }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                embeddedAudioTracks = tracks.streamAudioOptions()
                tracksSnapshot = tracks
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) {
                    videoAspect = size.width * size.pixelWidthHeightRatio / size.height
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    // Положение кадра переживает смену серии: поверхность не пересоздаётся (меняются только url и
    // номер), а разворачивать кадр заново на каждой серии — работа, которую пользователь уже
    // сделал. Под новое соотношение сторон масштаб пересчитывает cropScale.
    val pinchState = remember { PlayerPinchState() }

    ImmersivePlayerWindow(enabled = !isInPip)

    Box(modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { viewportSize = it }
                .graphicsLayer {
                    // Единственный источник масштаба — положение кадра. Щипок и кнопка в доке
                    // меняют его же, поэтому перемножать здесь больше нечего.
                    scaleX = animatedVideoScale
                    scaleY = animatedVideoScale
                },
            factory = { context ->
                // SurfaceView (значение surface_type по умолчанию) — не менять на TextureView:
                // тот стоил бы каждого кадра воспроизведения.
                PlayerView(context).apply {
                    this.player = player
                    useController = false
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    setBackgroundColor(android.graphics.Color.BLACK)
                    // Реплики рисует PlayerCueOverlay (скруглённая подложка): у SubtitleView плеера
                    // подложка только прямоугольная. Он включается лишь для картиночных дорожек.
                    subtitleView?.visibility = View.GONE
                    playerViewHolder[0] = this
                }
            },
            update = { view ->
                view.player = player
                view.resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT

                view.keepScreenOn = isPlaying
            },
        )

        if (whisperUi.showing) {
            WhisperCueOverlay(cues = whisperCues, progress = whisperUi.progress, position = clock.position, ru = ru, inPip = isInPip)
        } else if (remote == null) {
            PlayerCueOverlay(player = player, viewHolder = playerViewHolder, inPip = isInPip)
        }

        if (remote != null) {
            RemoteNowPlaying(remote, Modifier.fillMaxSize())
        }

        if (!isInPip) {
            PlayerControlsOverlay(
                player = controlPlayer,
                title = title,
                onRotate = onRotate,
                isPlaying = isPlaying,
                isBuffering = showLoading,
                position = clock.position,
                buffered = clock.buffered,
                duration = clock.durationMs,
                hasPrev = hasPrevEpisode,
                hasNext = hasNextEpisode,
                onPrev = onPrevEpisode,
                onNext = onNextEpisode,
                pinchState = pinchState,
                audioTracks = audioTracks,
                speed = speed,
                fit = fit,
                skipVisible = remote == null && !autoSkipEnabled && activeSegment != null,
                onSkip = skipPlayback.manualSkip,
                undoOffer = skipPlayback.undoOffer,
                onUndoSkip = skipPlayback.undoSkip,
                onBack = onBack,
                onEnterPip = onEnterPip,
                onSelectSpeed = {
                    speed = it
                    player.playbackParameters = PlaybackParameters(it)
                },
                onSelectAudio = { option ->
                    val rendition = option.renditionUrl
                        ?.let { url -> renditions.firstOrNull { it.url == url } }
                    if (rendition != null) {
                        onSelectRendition(rendition)
                    } else {
                        player.applyStreamAudioOverride(option)
                        player.trackLanguage(option.groupIndex, option.trackIndex)?.let(onAudioLanguageChosen)
                    }
                },
                // Пока кадр идёт на ТВ, меню ведёт субтитры ТВ, а не плеера телефона.
                subtitleOptions = if (remote != null) remoteSubtitleOptions(remote.subtitleTracks, remote.activeSubtitleId, ru) else subtitleOptions,
                subtitleParents = if (remote != null) emptyList() else subtitleParentRows,
                onSelectSubtitle = { option ->
                    if (remote != null) {
                        remote.onSelectSubtitle(remoteSubtitleId(option))
                        subtitlePage = SubtitlePage.ROOT
                        return@PlayerControlsOverlay
                    }
                    val action = SubtitleMenuAction.decode(option.action)
                    when {
                        action is SubtitleMenuAction.Open -> subtitlePage = action.page
                        action == SubtitleMenuAction.None -> Unit
                        // Показ реплик Whisper — вместо дорожек плеера: их выключает эффект выше.
                        action != null -> onSubtitleMenuAction(action)
                        option.isOff -> {
                            player.disableTextTracks()
                            onHideWhisper()
                            onSubtitlesChosen(null, true)
                        }
                        option.externalKey != null -> {
                            openSubtitles.offers.firstOrNull { it.fileId.toString() == option.externalKey }?.let(onLoadSubtitle)
                            onHideWhisper()
                        }
                        else -> {
                            player.selectTextTrack(option.groupIndex, option.trackIndex)
                            onHideWhisper()
                            onSubtitlesChosen(player.trackLanguage(option.groupIndex, option.trackIndex), false)
                        }
                    }
                    if (!option.keepsMenuOpen) subtitlePage = SubtitlePage.ROOT
                },
                onSetFit = { fit = it },
                onSubtitlesMenuOpened = { subtitlePage = SubtitlePage.ROOT },
                remoteButton = remoteButton,
                onRemote = onRemote,
                onRemoteLongPress = onRemoteLongPress,
            )
        }

        // В PiP весь Compose-слой управления не композится, а вместе с ним пропадал бы и
        // индикатор: окно с замершим кадром неотличимо от зависшего плеера. Доки, кнопки и жесты
        // в PiP по-прежнему не появляются — только индикатор, и компактнее обычного.
        if (isInPip && showLoading) {
            BubbleClusterLoader(
                modifier = Modifier.align(Alignment.Center).size(28.dp),
                color = Color.White,
            )
        }
    }
}

private fun Tracks.streamAudioOptions(): List<AudioTrackOption> {
    val result = ArrayList<AudioTrackOption>()
    groups.forEachIndexed { groupIndex, group ->
        if (group.type != C.TRACK_TYPE_AUDIO) return@forEachIndexed
        for (trackIndex in 0 until group.length) {
            if (!group.isTrackSupported(trackIndex)) continue
            val format = group.getTrackFormat(trackIndex)
            val label = format.label
                ?: format.language?.let {
                    java.util.Locale.forLanguageTag(it).displayLanguage.ifBlank { it }
                }
                ?: "Track ${result.size + 1}"
            result += AudioTrackOption(
                id = "$groupIndex:$trackIndex",
                label = label.replaceFirstChar { it.uppercase() },
                isSelected = group.isTrackSelected(trackIndex),
                groupIndex = groupIndex,
                trackIndex = trackIndex,
            )
        }
    }
    return result
}

/** Текстовые дорожки плеера: пришедшие с видео и подгруженные пользователем (по file_id OpenSubtitles). */
private class TextTracks(val embedded: List<SubtitleOption>, val userAdded: Map<Long, SubtitleOption>)

private fun Tracks.textTracks(ru: Boolean): TextTracks {
    val embedded = ArrayList<SubtitleOption>()
    val userAdded = HashMap<Long, SubtitleOption>()
    groups.forEachIndexed { groupIndex, group ->
        if (group.type != C.TRACK_TYPE_TEXT) return@forEachIndexed
        for (trackIndex in 0 until group.length) {
            if (!group.isTrackSupported(trackIndex)) continue
            val format = group.getTrackFormat(trackIndex)
            val label = format.label
                ?: format.language?.let {
                    java.util.Locale.forLanguageTag(it).displayLanguage.ifBlank { it }
                }
                ?: if (ru) "Дорожка ${embedded.size + 1}" else "Track ${embedded.size + 1}"
            val option = SubtitleOption(
                id = "$groupIndex:$trackIndex",
                label = label.replaceFirstChar { it.uppercase() },
                isSelected = group.isTrackSelected(trackIndex),
                groupIndex = groupIndex,
                trackIndex = trackIndex,
                language = iso2(format.language),
            )
            val fileId = format.id?.substringAfter(VetroSubtitleTrack.USER_ADDED_PREFIX, "")?.takeWhile(Char::isDigit)?.toLongOrNull()
            if (fileId != null) userAdded[fileId] = option else embedded += option
        }
    }
    return TextTracks(embedded, userAdded)
}

private fun ExoPlayer.disableTextTracks() {
    trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
}

/**
 * Реплики Whisper поверх кадра: распознанное появляется по мере готовности, без пересборки источника.
 * Вид — как у субтитров плеера: белый текст на полупрозрачной подложке у нижнего края.
 */
@Composable
private fun BoxScope.WhisperCueOverlay(
    cues: List<SubtitleCue>,
    progress: WhisperProgress?,
    position: () -> Long,
    ru: Boolean,
    inPip: Boolean,
) {
    val text by remember(cues) {
        derivedStateOf {
            val p = position()
            cues.lastOrNull { it.startMs <= p && p < it.endMs }?.text?.trim()
        }
    }
    // Пока на текущем месте ничего не распознано — плашка «Генерируем…», чтобы было видно, что субтитры включены.
    val notice by remember(progress) {
        derivedStateOf {
            when {
                progress == null -> null
                progress.status == WhisperStatus.RUNNING && !progress.covers(position()) -> WhisperNotice.GENERATING
                progress.status == WhisperStatus.FAILED && !progress.covers(position()) -> WhisperNotice.FAILED
                else -> null
            }
        }
    }
    val shown = text
    if (shown != null) {
        SubtitleBlock(shown, inPip)
    } else {
        notice?.let { WhisperNoticePill(it, ru, inPip) }
    }
}

/**
 * Реплики текстовых дорожек плеера (встроенные, OpenSubtitles) с той же скруглённой подложкой, что у
 * генерации. Картиночные дорожки (PGS, DVB) текстом не нарисовать — для них включается SubtitleView
 * плеера. Слушатель держит только эта функция: смена реплики перерисовывает лишь её.
 */
@Composable
private fun BoxScope.PlayerCueOverlay(player: ExoPlayer, viewHolder: Array<PlayerView?>, inPip: Boolean) {
    var cues by remember(player) { mutableStateOf(player.currentCues.cues) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onCues(cueGroup: CueGroup) {
                cues = cueGroup.cues
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    val hasImages = cues.any { it.bitmap != null }
    SideEffect { viewHolder[0]?.subtitleView?.visibility = if (hasImages) View.VISIBLE else View.GONE }
    val text = remember(cues) {
        cues.filter { it.bitmap == null }
            .mapNotNull { it.text?.toString()?.trim()?.takeIf(String::isNotEmpty) }
            .joinToString("\n")
            .ifEmpty { null }
    }
    SubtitleBlock(text ?: return, inPip)
}

/** Текст субтитров у нижнего края на скруглённой полупрозрачной подложке. */
@Composable
private fun BoxScope.SubtitleBlock(text: String, inPip: Boolean) {
    Text(
        text = text,
        color = Color.White,
        fontSize = if (inPip) 10.sp else 17.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(horizontal = 48.dp, vertical = if (inPip) 6.dp else 36.dp)
            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(if (inPip) 8.dp else 18.dp))
            .padding(horizontal = if (inPip) 8.dp else 16.dp, vertical = if (inPip) 3.dp else 8.dp),
    )
}

/** Язык дорожки (как его отдаёт контейнер: «ru», «eng», «ja»); null — не указан. */
private fun ExoPlayer.trackLanguage(groupIndex: Int, trackIndex: Int): String? =
    currentTracks.groups.getOrNull(groupIndex)
        ?.takeIf { trackIndex in 0 until it.length }
        ?.getTrackFormat(trackIndex)
        ?.language
        ?.takeIf { it.isNotBlank() && it != "und" }

private fun ExoPlayer.selectTextTrack(groupIndex: Int, trackIndex: Int) {
    val group = currentTracks.groups.getOrNull(groupIndex) ?: return
    trackSelectionParameters = trackSelectionParameters.buildUpon()
        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
        .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(trackIndex)))
        .build()
}

/** Включить текстовую дорожку по id формата; false — её в плеере ещё нет. */
private fun ExoPlayer.selectTextTrackById(id: String): Boolean {
    currentTracks.groups.forEachIndexed { groupIndex, group ->
        if (group.type != C.TRACK_TYPE_TEXT) return@forEachIndexed
        for (trackIndex in 0 until group.length) {
            if (group.getTrackFormat(trackIndex).id?.contains(id) == true) {
                selectTextTrack(groupIndex, trackIndex)
                return true
            }
        }
    }
    return false
}

private fun ExoPlayer.applyStreamAudioOverride(option: AudioTrackOption) {
    val group = currentTracks.groups.getOrNull(option.groupIndex) ?: return
    trackSelectionParameters = trackSelectionParameters.buildUpon()
        .setOverrideForType(
            TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex))
        )
        .build()
}

/** Вместо кадра, пока идёт показ на телевизоре: куда ушло видео и что с ним. */
@Composable
private fun RemoteNowPlaying(remote: RemoteSurface, modifier: Modifier = Modifier) {
    val ru = playerIsRu()
    androidx.compose.foundation.layout.Column(
        modifier = modifier.background(Color.Black),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        androidx.compose.material3.Icon(
            painter = androidx.compose.ui.res.painterResource(com.phnem.vetro.R.drawable.ph_television_simple_fill),
            contentDescription = null,
            tint = com.example.myapplication.ui.shared.theme.BrandOrangeBright,
            modifier = Modifier.size(56.dp),
        )
        androidx.compose.foundation.layout.Spacer(Modifier.size(14.dp))
        androidx.compose.material3.Text(
            text = if (ru) "Показ на «${remote.deviceName}»" else "Playing on “${remote.deviceName}”",
            color = Color.White,
            fontFamily = com.example.myapplication.ui.shared.theme.SnProFamily,
            fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            fontSize = androidx.compose.ui.unit.TextUnit(18f, androidx.compose.ui.unit.TextUnitType.Sp),
        )
        remote.status?.let {
            androidx.compose.foundation.layout.Spacer(Modifier.size(6.dp))
            androidx.compose.material3.Text(
                text = it,
                color = Color.White.copy(alpha = 0.62f),
                fontFamily = com.example.myapplication.ui.shared.theme.SnProFamily,
                fontSize = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp),
            )
        }
    }
}
