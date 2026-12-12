package com.example.myapplication.mediacatalog

import com.example.myapplication.data.local.VetroLink
import com.example.myapplication.data.local.VetroLinks
import com.example.myapplication.data.repository.GenreRepository
import com.example.myapplication.network.AppLanguage
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Test

/** Разбор ответа `GET /v1/find?kind=game` в форме, которую отдаёт сервер (`tools/books-api/src/games.js`). */
class GameCatalogTest {

    private val catalog = GameCatalog(
        http = OkHttpClient(),
        links = NoLinks,
        genres = GenreRepository(),
        apiV1 = "https://example.test/v1",
        covers = "https://example.test/covers",
        coversSupported = { true },
    )

    private val witcher = """
        {"kind":"game","id":"G00005245","ru":"Ведьмак 3: Дикая Охота","en":"The Witcher 3: Wild Hunt",
         "y":2016,"st":"released","dev":"CD Projekt RED","img":"https://img.test/w.jpg","f":2,"cv":0,
         "pl":["PC","Deck","PS4","PS5","XOne"],
         "detail":{"desc":{"t":"Описание","l":"ru"},"descEn":"Description","gen":["RPG","Adventure"],
                   "date":"2016-08-29","rate":{"v":9.7,"n":0}}}
    """

    private fun items(vararg rows: String) = """{"items":[${rows.joinToString(",")}]}"""

    @Test
    fun russian_interface_takes_russian_text_and_labels() {
        val game = catalog.parse(items(witcher), AppLanguage.RU).single()

        assertEquals("Ведьмак 3: Дикая Охота", game.title)
        assertEquals("Описание", game.description)
        assertEquals(GAME_CATEGORY, game.categoryType)
        assertEquals("PC · Deck · PS4 · PS5", game.type)
        assertEquals(97, game.rating)
        assertEquals(2016, game.seasonYear)
        assertEquals(0, game.episodes)
        assertEquals("G00005245", game.externalId)
        assertEquals("https://img.test/w.jpg", game.posterUrl)
    }

    @Test
    fun english_interface_takes_english_description() {
        val game = catalog.parse(items(witcher), AppLanguage.EN).single()

        assertEquals("The Witcher 3: Wild Hunt", game.title)
        assertEquals("Description", game.description)
    }

    @Test
    fun cover_copied_to_the_server_wins_over_the_source_link() {
        val copied = witcher.replace("\"f\":2,\"cv\":0", "\"f\":3,\"cv\":4")

        val game = catalog.parse(items(copied), AppLanguage.EN).single()

        assertEquals("https://example.test/covers/games/large/G00005245.avif?v=4", game.posterUrl)
    }

    @Test
    fun rows_of_another_kind_are_skipped() {
        val anime = """{"kind":"anime","id":"A00000058","en":"Naruto"}"""

        assertEquals(listOf("G00005245"), catalog.parse(items(anime, witcher), AppLanguage.EN).map { it.externalId })
    }

    private object NoLinks : VetroLinks {
        override suspend fun all(): List<VetroLink> = emptyList()
        override suspend fun vetroIds(): Set<String> = emptySet()
        override suspend fun putAll(links: Collection<VetroLink>) = Unit
        override suspend fun delete(animeIds: Collection<String>) = Unit
    }
}
