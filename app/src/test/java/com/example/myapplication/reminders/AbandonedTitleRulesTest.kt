package com.example.myapplication.reminders

import com.example.myapplication.data.models.AiringProgress
import com.example.myapplication.data.models.WatchStatus
import com.example.myapplication.domain.seasons.SeasonEpisode
import com.example.myapplication.domain.seasons.SeasonEpisodesEntry
import com.example.myapplication.domain.seasons.SeasonInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AbandonedTitleRulesTest {
    private val day = 24L * 60L * 60L * 1000L
    private val now = 100L * day

    @Test
    fun idleThresholdIsThreeWeeks() {
        assertFalse(AbandonedTitleRules.isIdleLongEnough(now - 20 * day, now))
        assertTrue(AbandonedTitleRules.isIdleLongEnough(now - 21 * day, now))
        assertFalse(AbandonedTitleRules.isIdleLongEnough(0L, now))
    }

    @Test
    fun completedAndDroppedAreSkippedAutoIsFine() {
        assertFalse(AbandonedTitleRules.isStatusEligible(WatchStatus.COMPLETED))
        assertFalse(AbandonedTitleRules.isStatusEligible(WatchStatus.DROPPED))
        assertTrue(AbandonedTitleRules.isStatusEligible(null))
        assertTrue(AbandonedTitleRules.isStatusEligible(WatchStatus.ON_HOLD))
        assertTrue(AbandonedTitleRules.isStatusEligible(WatchStatus.WATCHING))
    }

    private fun layout(vararg episodes: Int) = SeasonEpisodesEntry(
        animeId = "a",
        seasons = episodes.mapIndexed { i, n -> SeasonInfo(seasonNumber = i + 1, episodes = n, source = "AniList") },
    )

    private fun ahead(
        season: Int,
        episode: Int,
        layout: SeasonEpisodesEntry?,
        airing: AiringProgress? = null,
        stored: Int = 0,
    ) = AbandonedTitleRules.hasEpisodesAhead(SeasonEpisode(season, episode), layout, airing, stored)

    @Test
    fun lastEpisodeOfLastSeasonLeavesNothingAheadEvenWithSkippedEarlierSeasons() {
        val bookworm = layout(14, 12, 10, 24)
        assertFalse(ahead(4, 24, bookworm))
        assertFalse(ahead(4, 24, bookworm, stored = 60))
        assertTrue(ahead(4, 23, bookworm))
        assertTrue(ahead(3, 10, bookworm))
    }

    @Test
    fun airingSnapshotAddsOnlyWhatIsReallyNewer() {
        val running = AiringProgress("a", 2, airedEpisodes = 9, totalEpisodes = 12, updatedAt = 0L)
        assertTrue(ahead(2, 8, layout(12, 8), running))
        // Закрытый снимок с номером сезона дальше расклада — промах нумерации, а не новый сезон.
        val misnumbered = AiringProgress("a", 5, airedEpisodes = 24, totalEpisodes = 24, updatedAt = 0L)
        assertFalse(ahead(4, 24, layout(14, 12, 10, 24), misnumbered))
    }

    @Test
    fun foreignNumberingAndSilentSourcesDoNotRemind() {
        // У источника сезон на 24 серии, расклад режет его пополам.
        assertFalse(ahead(4, 24, layout(14, 12, 10, 12, 12)))
        assertFalse(ahead(1, 5, null))
        assertFalse(ahead(4, 24, null, stored = 60))
        assertTrue(ahead(1, 5, null, stored = 12))
        assertFalse(ahead(1, 12, null, stored = 12))
    }

    @Test
    fun finishedOrUnknownTitleIsNotUnfinished() {
        assertTrue(AbandonedTitleRules.hasUnfinishedContent(12, 5))
        assertFalse(AbandonedTitleRules.hasUnfinishedContent(12, 12))
        assertFalse(AbandonedTitleRules.hasUnfinishedContent(null, 5))
    }

    @Test
    fun historyLimitsRepeats() {
        val last = now - 100 * day
        assertTrue(AbandonedTitleRules.passesHistory(null, last, now))
        // Недавно напоминали и с тех пор тайтл не открывали.
        assertFalse(AbandonedTitleRules.passesHistory(ReminderRecord(now - 10 * day, 1), last, now))
        // Прошло достаточно, но уже напоминали дважды.
        assertFalse(AbandonedTitleRules.passesHistory(ReminderRecord(now - 60 * day, 2), last, now))
        assertTrue(AbandonedTitleRules.passesHistory(ReminderRecord(now - 60 * day, 1), last, now))
        // Человек вернулся к тайтлу после напоминания: счёт начинается заново.
        assertTrue(AbandonedTitleRules.passesHistory(ReminderRecord(now - 60 * day, 2), now - 30 * day, now))
    }

    @Test
    fun globalCooldownAndWindow() {
        assertFalse(AbandonedTitleRules.passesGlobalCooldown(now - 2 * day, now))
        assertTrue(AbandonedTitleRules.passesGlobalCooldown(now - 3 * day, now))
        assertTrue(AbandonedTitleRules.passesGlobalCooldown(0L, now))
        assertFalse(AbandonedTitleRules.isInWindow(9))
        assertTrue(AbandonedTitleRules.isInWindow(10))
        assertTrue(AbandonedTitleRules.isInWindow(20))
        assertFalse(AbandonedTitleRules.isInWindow(21))
    }

    @Test
    fun pickPrefersMoreEngagedThenLaterAbandoned() {
        val a = AbandonedCandidate("a", "A", ReminderUnit.EPISODES, 5, "E5", 10L, 30)
        val b = AbandonedCandidate("b", "B", ReminderUnit.EPISODES, 9, "E9", 5L, 40)
        val c = AbandonedCandidate("c", "C", ReminderUnit.EPISODES, 9, "E9", 8L, 35)
        assertEquals("c", AbandonedTitleRules.pick(listOf(a, b, c))?.animeId)
        assertNull(AbandonedTitleRules.pick(emptyList()))
    }
}
