package com.example.myapplication.reminders

import com.example.myapplication.data.models.AiringProgress
import com.example.myapplication.data.models.WatchStatus
import com.example.myapplication.domain.seasons.SeasonEpisode
import com.example.myapplication.domain.seasons.SeasonEpisodesEntry
import com.example.myapplication.domain.seasons.isAiringNow
import com.example.myapplication.domain.seasons.latestSeasonEpisode
import com.example.myapplication.domain.seasons.regularSeasons
import com.example.myapplication.network.EpisodeCheckMedia

/** Чем считается прогресс тайтла: серии (аниме, сериал) или главы (манга). */
enum class ReminderUnit { EPISODES, CHAPTERS }

/** Тайтл, о котором можно напомнить: прошёл отбор по правилам, но ещё не по истории напоминаний. */
data class AbandonedCandidate(
    val animeId: String,
    val title: String,
    val unit: ReminderUnit,
    /** Сколько серий досмотрено или глав прочитано. */
    val doneCount: Int,
    /** Подпись места остановки: «S1 E5», «E5» или null (у манги её нет, есть число глав). */
    val position: String?,
    val lastActivityAt: Long,
    val idleDays: Int,
    /** Место остановки по сериям; у манги null. */
    val stoppedAt: SeasonEpisode? = null,
    val anilistId: Int? = null,
    val malId: Int? = null,
)

/** Что уже напоминали об одном тайтле. */
data class ReminderRecord(val lastAt: Long, val count: Int)

/**
 * Правила напоминаний о заброшенных тайтлах: чистые функции без Android, чтобы их можно было
 * проверить тестами.
 *
 * Тайтл заброшен, если: просмотрено (прочитано) минимум [MIN_UNITS], с последней активности прошло
 * от [MIN_IDLE_DAYS] до [MAX_IDLE_DAYS], пользователь не отметил его «Просмотрено» или «Брошено», и ПОСЛЕ места
 * остановки есть вышедший материал. Последнее и есть проверка «не закончился ли тайтл»: если
 * дальше смотреть нечего, напоминать не о чем.
 */
object AbandonedTitleRules {
    const val MIN_UNITS = 2
    const val MIN_IDLE_DAYS = 21

    /** Дальше этого простоя тайтл не «на паузе», а оставлен: напоминание только раздражает. */
    const val MAX_IDLE_DAYS = 90

    /** Не чаще одного напоминания на всё приложение за это время. */
    const val GLOBAL_COOLDOWN_DAYS = 3

    /** О том же тайтле повторно не раньше, чем через столько дней. */
    const val TITLE_COOLDOWN_DAYS = 45

    /** Сколько раз можно напомнить об одном и том же простое: дальше человек, видимо, не хочет. */
    const val MAX_PER_TITLE = 2

    /** Окно показа по местному времени: ночью и рано утром не будим. */
    const val WINDOW_START_HOUR = 10
    const val WINDOW_END_HOUR = 21

    private const val DAY_MS = 24L * 60L * 60L * 1000L

    fun idleDays(lastActivityAt: Long, now: Long): Int =
        ((now - lastActivityAt).coerceAtLeast(0L) / DAY_MS).toInt()

    fun isIdleForReminder(lastActivityAt: Long, now: Long): Boolean =
        lastActivityAt > 0L && idleDays(lastActivityAt, now) in MIN_IDLE_DAYS..MAX_IDLE_DAYS

    /** Явно завершённое или брошенное пользователем не трогаем. «Авто» (null) подходит. */
    fun isStatusEligible(status: WatchStatus?): Boolean =
        status != WatchStatus.COMPLETED && status != WatchStatus.DROPPED

    fun isInWindow(hourOfDay: Int): Boolean = hourOfDay in WINDOW_START_HOUR until WINDOW_END_HOUR

    /**
     * Вышло ли что-то ПОСЛЕ места остановки [watched]. Сравниваются позиции, а не количества: серии,
     * пропущенные до этого места (смотрели в другом приложении), отметок не имеют, и счёт «отметок
     * меньше, чем вышло» звал продолжать досмотренный до конца тайтл.
     *
     * Последняя вышедшая серия берётся как у карточки ([latestSeasonEpisode]); без расклада и номера
     * сезона это счётчик первого сезона. Всё неясное (источники молчат, номер серии не помещается в
     * свой сезон) = false: тогда не напоминаем.
     */
    fun hasEpisodesAhead(
        watched: SeasonEpisode,
        layout: SeasonEpisodesEntry?,
        airing: AiringProgress?,
        stored: Int,
    ): Boolean {
        val seasons = layout.regularSeasons()
        // Закрытый снимок с сезоном дальше расклада — промах нумерации по цепочке приквелов.
        val fresh = airing?.takeUnless { a ->
            val last = seasons.lastOrNull() ?: return@takeUnless false
            !a.isAiringNow() && (a.seasonNumber ?: 0) > last.seasonNumber
        }
        val latest = latestSeasonEpisode(layout, fresh)
            ?: (fresh?.airedEpisodes?.takeIf { it > 0 } ?: stored.takeIf { it > 0 })
                ?.let { SeasonEpisode(1, it) }
            ?: return false
        val ahead = compareValuesBy(latest, watched, { it.season }, { it.episode }) > 0
        val own = seasons.firstOrNull { it.seasonNumber == watched.season }
        // Серий просмотрено больше, чем в сезоне есть: у источника своя нумерация, и «следующий
        // сезон» расклада может быть уже виденным. Верим только свежему снимку того же сезона.
        if (own != null && watched.episode > own.episodes) return ahead && latest.season == watched.season
        return ahead
    }

    /**
     * Каталог говорит: тайтл закончен, серия [stoppedAt] в нём последняя и продолжения сериями нет.
     * Страховка от расклада и счётчиков на телефоне: им случается насчитать лишнюю серию, и тогда
     * напоминание звало «продолжить» досмотренное. Только для первого сезона — id тайтла указывает
     * на него, а позиция в дальних сезонах к этой записи не относится.
     */
    fun isFinaleReached(media: EpisodeCheckMedia, stoppedAt: SeasonEpisode): Boolean {
        val total = media.totalEpisodes ?: return false
        if (stoppedAt.season != 1 || media.status != "FINISHED" || total <= 0) return false
        if (stoppedAt.episode < total) return false
        return media.relations.none {
            it.relationType == "SEQUEL" && it.format in SERIES_FORMATS && it.airedEpisodes > 0
        }
    }

    private val SERIES_FORMATS = setOf("TV", "TV_SHORT", "ONA")

    /** Для манги: вышедшего больше, чем прочитано. Неизвестное число = нет. */
    fun hasUnfinishedContent(released: Int?, done: Int): Boolean = released != null && released > done

    /** Можно ли напомнить об этом тайтле с учётом истории. */
    fun passesHistory(record: ReminderRecord?, lastActivityAt: Long, now: Long): Boolean {
        if (record == null) return true
        // Человек возвращался к тайтлу после прошлого напоминания: это уже другой простой.
        if (lastActivityAt > record.lastAt) return true
        if (record.count >= MAX_PER_TITLE) return false
        return now - record.lastAt >= TITLE_COOLDOWN_DAYS * DAY_MS
    }

    fun passesGlobalCooldown(lastGlobalAt: Long, now: Long): Boolean =
        lastGlobalAt <= 0L || now - lastGlobalAt >= GLOBAL_COOLDOWN_DAYS * DAY_MS

    /** Из подходящих берём самый «вовлечённый» тайтл, при равенстве тот, что бросили позже. */
    fun pick(candidates: List<AbandonedCandidate>): AbandonedCandidate? =
        candidates.maxWithOrNull(compareBy({ it.doneCount }, { it.lastActivityAt }))
}
