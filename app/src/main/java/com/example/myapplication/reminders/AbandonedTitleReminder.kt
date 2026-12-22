package com.example.myapplication.reminders

import com.example.myapplication.data.models.Anime
import com.example.myapplication.data.local.AnimeLocalDataSource
import com.example.myapplication.data.local.SeasonEpisodesStore
import com.example.myapplication.data.local.SeriesSeasonsStore
import com.example.myapplication.data.models.MediaType
import com.example.myapplication.data.models.effectiveWatchStatus
import com.example.myapplication.domain.seasons.SeasonEpisode
import com.example.myapplication.domain.seasons.counterIsWatchedMark
import com.example.myapplication.domain.seasons.regularSeasons
import com.example.myapplication.domain.seasons.watchedThroughPosition
import com.example.myapplication.domain.status.AutoWatchStatusResolver
import com.example.myapplication.manga.data.MangaReadingStore
import com.example.myapplication.media.progress.EpisodePlaybackStore
import com.example.myapplication.network.AppLanguage
import com.example.myapplication.network.EpisodeCheckMedia
import kotlinx.coroutines.flow.first
import java.util.Calendar

/**
 * Фоновая проверка «не бросили ли что-то на полпути». Вызывается из `AnimeUpdateWorker` ПОСЛЕ проверки
 * новых серий, глав и обновления раскладов сезонов, поэтому счётчики вышедшего к этому моменту свежие:
 * это и есть обязательная проверка «не закончился ли тайтл» (см. [AbandonedTitleRules.hasEpisodesAhead]).
 *
 * За один вызов показывается не больше одного напоминания, и только в дневное окно по местному времени.
 */
class AbandonedTitleReminder(
    private val localDataSource: AnimeLocalDataSource,
    private val playback: EpisodePlaybackStore,
    private val reading: MangaReadingStore,
    private val seasonEpisodes: SeasonEpisodesStore,
    private val seriesSeasons: SeriesSeasonsStore,
    private val autoStatus: AutoWatchStatusResolver,
    private val store: AbandonedReminderStore,
    private val notifier: AbandonedTitleNotifier,
    /** Записи каталога по id тайтлов; пустой список — спросить не удалось. */
    private val catalog: suspend (anilistIds: List<Int>, malIds: List<Int>) -> List<EpisodeCheckMedia> =
        { _, _ -> emptyList() },
    private val now: () -> Long = System::currentTimeMillis,
    private val hourOfDay: () -> Int = { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) },
    /** false — раздел тайтла выключен в настройках, напоминать о нём нечего. */
    private val visible: (Anime) -> Boolean = { true },
) {
    /**
     * @param hidden тайтлы секретной папки и с выключенным колокольчиком: о них не напоминаем,
     *   как и не шлём о них пуши о новых сериях.
     * @return показано ли напоминание.
     */
    suspend fun remindIfDue(language: AppLanguage, hidden: Set<String>): Boolean {
        if (!store.isEnabled()) return false
        if (!AbandonedTitleRules.isInWindow(hourOfDay())) return false
        val t = now()
        val history = store.history()
        if (!AbandonedTitleRules.passesGlobalCooldown(history.lastGlobalAt, t)) return false
        val candidate = findCandidate(hidden, history, t) ?: return false
        if (!notifier.show(candidate, language)) return false
        store.record(candidate.animeId, t)
        return true
    }

    private suspend fun findCandidate(
        hidden: Set<String>,
        history: AbandonedReminderStore.History,
        t: Long,
    ): AbandonedCandidate? {
        // Статус тот же, что видит пользователь (выбранный вручную или авто по прогрессу): тайтл, который
        // приложение само считает «Просмотрено», продолжать не зовём.
        val auto = autoStatus.statusSnapshot()
        val titles = localDataSource.getAllAnimeList()
            .filter { visible(it) && it.id !in hidden && AbandonedTitleRules.isStatusEligible(it.effectiveWatchStatus(auto[it.id])) }
        val found = ArrayList<AbandonedCandidate>()
        found += episodeCandidates(
            titles.filter { it.mediaType == MediaType.ANIME || it.mediaType == MediaType.SERIES },
            history,
            t,
        )
        found += mangaCandidates(titles.filter { it.mediaType == MediaType.MANGA }, history, t)
        return AbandonedTitleRules.pick(withoutFinished(found))
    }

    /** Убирает досмотренные до финала по данным каталога, см. [AbandonedTitleRules.isFinaleReached]. */
    private suspend fun withoutFinished(found: List<AbandonedCandidate>): List<AbandonedCandidate> {
        val asked = found.filter { it.stoppedAt?.season == 1 }
        if (asked.isEmpty()) return found
        val media = catalog(
            asked.mapNotNull { it.anilistId },
            asked.filter { it.anilistId == null }.mapNotNull { it.malId },
        )
        return found.filterNot { candidate ->
            val stoppedAt = candidate.stoppedAt ?: return@filterNot false
            val entry = media.firstOrNull {
                if (candidate.anilistId != null) {
                    it.anilistId == candidate.anilistId
                } else {
                    candidate.malId != null && it.malId == candidate.malId
                }
            } ?: return@filterNot false
            AbandonedTitleRules.isFinaleReached(entry, stoppedAt)
        }
    }

    private suspend fun episodeCandidates(
        titles: List<com.example.myapplication.data.models.Anime>,
        history: AbandonedReminderStore.History,
        t: Long,
    ): List<AbandonedCandidate> {
        if (titles.isEmpty()) return emptyList()
        val progress = playback.snapshotAll(titles.map { it.id })
        val layouts = seriesSeasons.flow.first() + seasonEpisodes.flow.first()
        val airing = localDataSource.observeAiringProgress().first()
        return titles.mapNotNull { anime ->
            val entries = progress[anime.id] ?: return@mapNotNull null
            val watched = entries.filterValues { it.watched }
            if (watched.size < AbandonedTitleRules.MIN_UNITS) return@mapNotNull null
            // Случайные открытия серии на пару секунд (проба источника) активностью не считаем.
            val last = entries.values
                .filter { it.watched || it.positionMs >= MEANINGFUL_WATCH_MS }
                .maxOfOrNull { it.updatedAt } ?: return@mapNotNull null
            if (!AbandonedTitleRules.isIdleForReminder(last, t)) return@mapNotNull null
            val layout = layouts[anime.id]
            val seasons = layout.regularSeasons()
            val fromPlayback = watched.keys.maxWithOrNull(compareBy({ it.season }, { it.episode }))
                ?: return@mapNotNull null
            // Место остановки то же, что в списке серий: у аниме учитывается и счётчик тайтла.
            val furthest = watchedThroughPosition(
                countsAsWatched = anime.mediaType == MediaType.ANIME && anime.counterIsWatchedMark(),
                count = anime.episodes,
                seasons = seasons,
                ownSeasonNumber = seasons.firstOrNull { s ->
                    (anime.anilistId != null && s.anilistId == anime.anilistId) ||
                        (anime.malId != null && s.malId == anime.malId)
                }?.seasonNumber,
                playbackFurthest = SeasonEpisode(fromPlayback.season, fromPlayback.episode),
            ) ?: return@mapNotNull null
            if (!AbandonedTitleRules.hasEpisodesAhead(furthest, layout, airing[anime.id], anime.episodes)) {
                return@mapNotNull null
            }
            if (!AbandonedTitleRules.passesHistory(history.perTitle[anime.id], last, t)) return@mapNotNull null
            val multiSeason = seasons.size > 1 || furthest.season > 1
            AbandonedCandidate(
                animeId = anime.id,
                title = anime.title,
                unit = ReminderUnit.EPISODES,
                doneCount = watched.size,
                position = if (multiSeason) "S${furthest.season} E${furthest.episode}" else "E${furthest.episode}",
                lastActivityAt = last,
                idleDays = AbandonedTitleRules.idleDays(last, t),
                stoppedAt = furthest,
                // Id сериала из TMDB к аниме-каталогу не относится.
                anilistId = anime.anilistId.takeIf { anime.mediaType == MediaType.ANIME },
                malId = anime.malId.takeIf { anime.mediaType == MediaType.ANIME },
            )
        }
    }

    private suspend fun mangaCandidates(
        titles: List<com.example.myapplication.data.models.Anime>,
        history: AbandonedReminderStore.History,
        t: Long,
    ): List<AbandonedCandidate> {
        if (titles.isEmpty()) return emptyList()
        val summaries = autoStatus.mangaReadingSnapshot()
        val progress = reading.snapshotAll(titles.map { it.id })
        return titles.mapNotNull { anime ->
            val summary = summaries[anime.id] ?: return@mapNotNull null
            if (summary.readChapters < AbandonedTitleRules.MIN_UNITS) return@mapNotNull null
            // Оглавление неизвестно, значит, и «закончился ли тайтл» проверить нечем.
            val total = summary.totalChapters ?: return@mapNotNull null
            if (!AbandonedTitleRules.hasUnfinishedContent(total, summary.readChapters)) return@mapNotNull null
            val last = progress[anime.id]?.values?.filter { it.read }?.maxOfOrNull { it.updatedAt }
                ?: return@mapNotNull null
            if (!AbandonedTitleRules.isIdleForReminder(last, t)) return@mapNotNull null
            if (!AbandonedTitleRules.passesHistory(history.perTitle[anime.id], last, t)) return@mapNotNull null
            AbandonedCandidate(
                animeId = anime.id,
                title = anime.title,
                unit = ReminderUnit.CHAPTERS,
                doneCount = summary.readChapters,
                position = null,
                lastActivityAt = last,
                idleDays = AbandonedTitleRules.idleDays(last, t),
            )
        }
    }

    private companion object {
        /** Меньше минуты в серии — проба источника, а не просмотр (как в EpisodePlaybackStore). */
        const val MEANINGFUL_WATCH_MS = 60_000L
    }
}
