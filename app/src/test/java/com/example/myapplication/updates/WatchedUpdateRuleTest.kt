package com.example.myapplication.updates

import com.example.myapplication.data.models.AnimeUpdate
import com.example.myapplication.domain.seasons.SeasonEpisode
import com.example.myapplication.domain.seasons.SeasonInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchedUpdateRuleTest {

    private fun season(number: Int, episodes: Int) =
        SeasonInfo(seasonNumber = number, episodes = episodes, source = "AniList")

    /** Третий сезон выходит: расклад отстал на одну серию. */
    private val seasons = listOf(season(1, 12), season(2, 12), season(3, 9))

    private fun update(from: Int, to: Int) =
        AnimeUpdate(animeId = "a", title = "Title", currentEpisodes = from, newEpisodes = to, source = "AniList")

    @Test
    fun `franchise total counts previous seasons plus the watched episode`() {
        val watched = watchedCountForUpdate(SeasonEpisode(3, 10), seasons, ownSeasonNumber = 1, franchise = true)

        assertEquals(34, watched)
        assertNull(update(from = 27, to = 34).withoutWatched(watched))
    }

    @Test
    fun `own season record compares episode numbers of that season`() {
        val watched = watchedCountForUpdate(SeasonEpisode(3, 10), seasons, ownSeasonNumber = 3, franchise = false)

        assertEquals(10, watched)
        assertNull(update(from = 3, to = 10).withoutWatched(watched))
    }

    @Test
    fun `partly watched update starts after the last watched episode`() {
        val watched = watchedCountForUpdate(SeasonEpisode(3, 8), seasons, ownSeasonNumber = 3, franchise = false)

        assertEquals(update(from = 8, to = 10), update(from = 3, to = 10).withoutWatched(watched))
    }

    @Test
    fun `earlier season progress says nothing about the record season`() {
        val watched = watchedCountForUpdate(SeasonEpisode(2, 12), seasons, ownSeasonNumber = 3, franchise = false)

        assertNull(watched)
        assertEquals(update(from = 3, to = 10), update(from = 3, to = 10).withoutWatched(watched))
    }

    @Test
    fun `later season means the record season is behind`() {
        val watched = watchedCountForUpdate(SeasonEpisode(2, 1), seasons, ownSeasonNumber = 1, franchise = false)

        assertNull(update(from = 5, to = 12).withoutWatched(watched))
    }

    @Test
    fun `title without a season layout is its own first season`() {
        val watched = watchedCountForUpdate(SeasonEpisode(1, 7), emptyList(), ownSeasonNumber = null, franchise = false)

        assertEquals(7, watched)
    }

    @Test
    fun `unknown record season among several is not guessed`() {
        assertNull(watchedCountForUpdate(SeasonEpisode(3, 10), seasons, ownSeasonNumber = null, franchise = false))
    }

    @Test
    fun `gap in the layout keeps the notification`() {
        val withGap = listOf(season(1, 12), season(3, 10))

        assertNull(watchedCountForUpdate(SeasonEpisode(3, 10), withGap, ownSeasonNumber = 1, franchise = true))
    }
}
