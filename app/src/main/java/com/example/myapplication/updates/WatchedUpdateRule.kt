package com.example.myapplication.updates

import com.example.myapplication.data.local.SeasonEpisodesStore
import com.example.myapplication.data.models.Anime
import com.example.myapplication.data.models.AnimeUpdate
import com.example.myapplication.domain.seasons.SeasonEpisode
import com.example.myapplication.domain.seasons.SeasonInfo
import com.example.myapplication.domain.seasons.regularSeasons
import com.example.myapplication.media.progress.EpisodePlaybackStore
import kotlinx.coroutines.flow.first

/*
 * Проверка новых серий сравнивает вышедшее со счётчиком тайтла, а просмотр в плеере счётчик не
 * двигает: досмотренные серии приходили уведомлением как новые. Здесь прогресс плеера переводится
 * в шкалу [AnimeUpdate.newEpisodes].
 */

/**
 * Сколько серий досмотрено в той же шкале, что [AnimeUpdate.newEpisodes].
 *
 * @param watched самая дальняя ДОСМОТРЕННАЯ серия.
 * @param ownSeasonNumber сезон расклада, которому соответствует сама запись тайтла.
 * @param franchise newEpisodes — сумма по франшизе, а не серии своей записи.
 * @return null — шкалы не сопоставить (номера сезонов не сходятся, в раскладе дыра): уведомляем как раньше.
 */
fun watchedCountForUpdate(
    watched: SeasonEpisode,
    seasons: List<SeasonInfo>,
    ownSeasonNumber: Int?,
    franchise: Boolean,
): Int? {
    val regular = seasons.filter { !it.isSpecial && it.episodes > 0 }
    if (watched.season < 1) return null
    if (!franchise) {
        val own = ownSeasonNumber
            ?: if (regular.size <= 1) regular.firstOrNull()?.seasonNumber ?: 1 else return null
        return when {
            watched.season == own -> watched.episode
            // Досмотрели следующий сезон — свой уже пройден целиком.
            watched.season > own -> Int.MAX_VALUE
            else -> null
        }
    }
    val before = regular.filter { it.seasonNumber in 1 until watched.season }
    if (before.map { it.seasonNumber }.distinct().size != watched.season - 1) return null
    return before.sumOf { it.episodes } + watched.episode
}

/** null — всё вышедшее уже досмотрено; иначе «новые» считаются с первой недосмотренной. */
fun AnimeUpdate.withoutWatched(watchedCount: Int?): AnimeUpdate? = when {
    watchedCount == null -> this
    watchedCount >= newEpisodes -> null
    else -> copy(currentEpisodes = maxOf(currentEpisodes, watchedCount))
}

/** [watchedCountForUpdate] по сохранённым прогрессу плеера и раскладу сезонов тайтла. */
suspend fun playerWatchedCount(
    anime: Anime,
    franchise: Boolean,
    playback: EpisodePlaybackStore,
    seasonEpisodes: SeasonEpisodesStore,
): Int? {
    val key = playback.furthestEpisodeFlow(listOf(anime.id), completedOnly = true).first()[anime.id]
        ?: return null
    seasonEpisodes.ensureLoaded()
    val seasons = seasonEpisodes.entryFor(anime.id).regularSeasons()
    val own = seasons.firstOrNull {
        (anime.anilistId != null && it.anilistId == anime.anilistId) ||
            (anime.malId != null && it.malId == anime.malId)
    }?.seasonNumber
    return watchedCountForUpdate(SeasonEpisode(key.season, key.episode), seasons, own, franchise)
}
