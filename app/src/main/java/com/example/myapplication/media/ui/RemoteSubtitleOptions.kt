package com.example.myapplication.media.ui

import com.example.myapplication.localplayer.ui.SubtitleOption
import com.example.myapplication.media.remote.RemoteTrack

private const val REMOTE_PREFIX = "remote:"

/**
 * Меню субтитров на время показа на ТВ: дорожки, о которых сообщил сам приёмник (свои файлы Vetro и
 * найденные им в потоке), и «Выкл.». Дорожки телефона тут не годятся — кадр идёт на ТВ, и включённые
 * на телефоне субтитры там не появятся. Пусто, если приёмник дорожек не сообщил.
 */
internal fun remoteSubtitleOptions(tracks: List<RemoteTrack>, activeId: Long?, ru: Boolean): List<SubtitleOption> {
    if (tracks.isEmpty()) return emptyList()
    val active = activeId?.takeIf { id -> tracks.any { it.id == id } }
    return buildList {
        add(SubtitleOption(id = "${REMOTE_PREFIX}off", label = if (ru) "Выкл." else "Off", isSelected = active == null, isOff = true))
        tracks.forEach { add(SubtitleOption(id = "$REMOTE_PREFIX${it.id}", label = it.label, isSelected = it.id == active)) }
    }
}

/** Id дорожки приёмника из пункта меню; null — «Выкл.» или чужой пункт. */
internal fun remoteSubtitleId(option: SubtitleOption): Long? =
    if (option.isOff) null else option.id.takeIf { it.startsWith(REMOTE_PREFIX) }?.removePrefix(REMOTE_PREFIX)?.toLongOrNull()
