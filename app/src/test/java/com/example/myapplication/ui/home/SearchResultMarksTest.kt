package com.example.myapplication.ui.home

import com.example.myapplication.data.models.Anime
import com.example.myapplication.data.models.MediaType
import com.example.myapplication.domain.search.isInCollection
import com.example.myapplication.network.ApiSearchResult
import com.example.myapplication.network.ExternalIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchResultMarksTest {

    private val second = "Лучший в мире ассасин, переродившийся в другом мире как аристократ 2"

    @Test
    fun `announced status is recognised for every source`() {
        listOf("anons", "NOT_YET_RELEASED", "Not yet aired", "announced", "tba")
            .forEach { assertTrue(it, isNotYetReleased(it)) }
        listOf(null, "", "released", "ongoing", "FINISHED").forEach { assertFalse("$it", isNotYetReleased(it)) }
    }

    @Test
    fun `season tail is the part that tells seasons apart`() {
        assertEquals(" 2", seasonTail(second))
        assertEquals(" Season 3", seasonTail("Sekai Saikou no Ansatsusha Season 3"))
        assertEquals(" 2nd Season", seasonTail("Sekai Saikou no Ansatsusha 2nd Season"))
        assertEquals(" II", seasonTail("Overlord II"))
        assertNull(seasonTail("Mob Psycho 100"))
        assertNull(seasonTail("Лучший результат"))
    }

    @Test
    fun `cut title keeps the season number`() {
        val shown = fitKeepingTail(second, " 2") { it.length <= 30 }
        assertTrue(shown, shown.endsWith("… 2"))
        assertTrue(shown, shown.length <= 30)
        assertEquals("Overlord II", fitKeepingTail("Overlord II", " II") { true })
    }

    @Test
    fun `catalog result is recognised by any id it knows`() {
        // Запись добавлена из Shikimori с одним shikimoriId, название тогда было другим.
        val saved = Anime(
            id = "1", title = "Старое название", episodes = 12, rating = 0f, imageFileName = null,
            orderIndex = 0, dateAdded = 0L, shikimoriId = 47790, mediaType = MediaType.ANIME,
        )
        val fromCatalog = ApiSearchResult(
            title = "Новое название", altTitle = null, posterUrl = null, episodes = 12, description = "",
            type = "ANIME", genres = emptyList(), rating = null, source = "AniList", categoryType = "ANIME",
            externalId = "129898", malId = 47790,
            externalIds = ExternalIds(anilist = 129898, mal = 47790, shikimori = 47790),
        )
        assertTrue(fromCatalog.isInCollection(listOf(saved)))
    }
}
