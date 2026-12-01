package com.example.myapplication.mediacatalog

import com.example.myapplication.data.models.Anime
import com.example.myapplication.data.models.MediaType
import com.example.myapplication.domain.search.isInCollection
import com.example.myapplication.network.ApiSearchResult
import com.example.myapplication.network.AppContentType
import com.example.myapplication.network.AppLanguage
import com.example.myapplication.network.ExternalIds
import com.example.myapplication.network.sourceLabel
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudMediaSearchTest {
    private val search = CloudMediaSearch(OkHttpClient(), "https://api.test/v1", "https://api.test/covers") { true }

    private val body = """{"q":"x","kind":"anime","items":[
        {"kind":"anime","id":"A00000050","t":"anime","ru":"Атака титанов","en":"Attack on Titan","ro":"Shingeki no Kyojin","y":2013,"st":"tv","f":3,"cv":7597630,
         "ext":{"mal":16498,"shikimori":16498,"anilist":16498}},
        {"kind":"anime","id":"A00000099","t":"anime","en":"Only Shikimori","y":2020,"st":"ova","f":0,"cv":0,"ext":{"shikimori":777}},
        {"kind":"anime","id":"A00000100","t":"anime","en":"No ids at all","f":0,"cv":0}
    ]}"""

    @Test fun `anime hits open through the source they carry an id of, and ones without an id are dropped`() {
        val out = search.parse(body, AppContentType.ANIME, AppLanguage.RU)
        assertEquals(2, out.size)
        val first = out[0]
        assertEquals("Атака титанов", first.title)
        assertEquals("Attack on Titan", first.altTitle)
        assertEquals("AniList", first.source)
        assertEquals("16498", first.externalId)
        assertEquals("ANIME", first.categoryType)
        assertEquals("TV", first.format)
        assertEquals(2013, first.seasonYear)
        assertEquals("https://api.test/covers/media/large/A00000050.avif?v=7597630", first.posterUrl)
        assertEquals("Shikimori", out[1].source)
        assertEquals("777", out[1].externalId)
        assertNull(out[1].posterUrl)
    }

    @Test fun `the title follows the app language`() {
        assertEquals("Attack on Titan", search.parse(body, AppContentType.ANIME, AppLanguage.EN)[0].title)
    }

    @Test fun `films and series open through TMDB and need its id`() {
        val movies = """{"items":[{"kind":"movie","id":"M00000001","t":"movie","en":"Naruto","y":2002,"st":"movie","f":0,"cv":0,"ext":{"tmdb":46260,"imdb":"tt0409591"}},
            {"kind":"movie","id":"M00000002","t":"movie","en":"No tmdb","f":0,"cv":0,"ext":{"imdb":"tt1"}}]}"""
        val out = search.parse(movies, AppContentType.MOVIE, AppLanguage.EN)
        assertEquals(1, out.size)
        assertEquals("TMDB", out[0].source)
        assertEquals("46260", out[0].externalId)
        assertEquals(46260, out[0].externalIds.tmdb)
        assertEquals("tt0409591", out[0].externalIds.imdb)
        assertEquals("MOVIE", out[0].categoryType)
        assertEquals(1, out[0].episodes)
    }

    @Test fun `manga has no cloud database and covers are skipped where AVIF is unreadable`() {
        assertTrue(search.kindsOf(AppContentType.MANGA).isEmpty())
        assertTrue(search.parse(body, AppContentType.MANGA, AppLanguage.EN).isEmpty())
        val old = CloudMediaSearch(OkHttpClient(), "https://api.test/v1", "https://api.test/covers") { false }
        assertNull(old.parse(body, AppContentType.ANIME, AppLanguage.EN)[0].posterUrl)
        assertEquals(listOf("anime"), search.kindsOf(AppContentType.ANIME))
    }

    @Test fun `the TV Series direction searches series and films, and each hit keeps the type of its own database`() {
        assertEquals(listOf("tv", "movie"), search.kindsOf(AppContentType.SERIES))
        val mixed = """{"items":[
            {"kind":"tv","id":"S00000001","t":"tv_series","en":"Death Note","f":0,"cv":0,"ext":{"tmdb":13916}},
            {"kind":"movie","id":"M00000001","t":"movie","en":"Death Note: Light Up the New World","f":0,"cv":0,"ext":{"tmdb":415}}]}"""
        val out = search.parse(mixed, AppContentType.SERIES, AppLanguage.EN)
        assertEquals(listOf("SERIES", "MOVIE"), out.map { it.categoryType })
        assertEquals(listOf("TV", "Movie"), out.map { it.type })
        assertEquals(listOf(0, 1), out.map { it.episodes })
    }

    @Test fun `bases are interleaved best-first and a film and a series with the same TMDB id are different titles`() {
        assertEquals(listOf(1, 10, 2, 20, 3), CloudMediaSearch.interleave(listOf(listOf(1, 2, 3), listOf(10, 20))))
        fun tmdb(id: String, category: String, title: String) = hit("TMDB", id, title).copy(categoryType = category)
        val merged = CloudMediaSearch.mergeCloudFirst(
            listOf(tmdb("550", "SERIES", "Series 550"), tmdb("550", "MOVIE", "Film 550")),
            listOf(tmdb("550", "MOVIE", "Rich film 550")),
        )
        assertEquals(listOf("Series 550", "Rich film 550"), merged.map { it.title })
    }

    private fun hit(source: String, id: String, title: String, poster: String? = null) = ApiSearchResult(
        title = title, altTitle = null, posterUrl = poster, episodes = 0, description = "", type = "ANIME", genres = emptyList(), rating = null,
        source = source, categoryType = "ANIME", externalId = id,
    )

    @Test fun `cloud results come first, the same title from an older source replaces the thin one, the rest follows`() {
        val cloud = listOf(hit("AniList", "1", "Cloud A"), hit("Shikimori", "2", "Cloud B"))
        val existing = listOf(hit("Jikan", "9", "Other"), hit("anilist", "1", "Rich A", "https://poster/a.jpg"))
        val merged = CloudMediaSearch.mergeCloudFirst(cloud, existing)
        assertEquals(listOf("Rich A", "Cloud B", "Other"), merged.map { it.title })
        assertEquals(existing, CloudMediaSearch.mergeCloudFirst(emptyList(), existing))
    }

    private val carded = """{"items":[
        {"kind":"anime","id":"A00000001","ru":"Готовое","ext":{"anilist":1},"detail":{"eps":8,"st":"released","rate":{"v":7.37,"n":4},
         "gen":["4-koma manga","comedy","Сёдзё","Комедия","Comedy","Romance"],"desc":{"t":"Про школу","l":"ru"},"stu":["Studio A"]}},
        {"kind":"anime","id":"A00000002","en":"Airing","ext":{"anilist":2},"detail":{"eps":24,"st":"ongoing","gen":["pirate"]}}
    ]}"""

    @Test fun `the card of a hit fills episodes, rating, genres, description and studio`() {
        val (done, airing) = search.parse(carded, AppContentType.ANIME, AppLanguage.RU)
        assertEquals(8, done.episodes)
        assertEquals(74, done.rating)
        assertEquals(listOf("Сёдзё", "Комедия"), done.genres)
        assertEquals("Про школу", done.description)
        assertEquals("Studio A", done.studio)
        assertEquals(false, done.isOngoing)
        // A planned count of an airing anime is not an episode counter, and lowercase catalogue tags are not genres.
        assertEquals(0, airing.episodes)
        assertEquals(24, airing.totalEpisodes)
        assertEquals(emptyList<String>(), airing.genres)

        val english = search.parse(carded, AppContentType.ANIME, AppLanguage.EN)[0]
        assertEquals(listOf("Comedy", "Romance"), english.genres)
        assertEquals("", english.description)
    }

    @Test fun `an older source that lacks data takes it from the catalogue`() {
        val cloud = search.parse(carded, AppContentType.ANIME, AppLanguage.RU).take(1)
        val merged = CloudMediaSearch.mergeCloudFirst(cloud, listOf(hit("AniList", "1", "Thin").copy(rating = 0))).single()
        assertEquals("Thin", merged.title)
        assertEquals(8, merged.episodes)
        assertEquals(74, merged.rating)
        assertEquals(listOf("Сёдзё", "Комедия"), merged.genres)
    }

    @Test fun `a title found under another database id is one card, with the richer data and the Vetro label`() {
        val cloud = search.parse(body, AppContentType.ANIME, AppLanguage.RU).take(1)
        val existing = listOf(
            hit("Shikimori", "16498", "Rich").copy(episodes = 25),
            hit("Jikan", "16498", "Thin copy"),
            hit("Shikimori", "999", "Other"),
        )
        val merged = CloudMediaSearch.mergeCloudFirst(cloud, existing)
        assertEquals(listOf("Rich", "Other"), merged.map { it.title })
        assertEquals(listOf("Vetro", "Shikimori"), merged.map { it.sourceLabel })
        assertEquals("Shikimori", merged[0].source)
    }

    @Test fun `merged card keeps the catalog ids, so a title saved from another database is recognised`() {
        val cloud = hit("AniList", "129898", "Каталог").copy(externalIds = ExternalIds(anilist = 129898, mal = 47790, shikimori = 47790))
        // Выигрывает копия AniList: свой id у неё один.
        val merged = CloudMediaSearch.mergeCloudFirst(listOf(cloud), listOf(hit("AniList", "129898", "Из AniList"))).single()
        val saved = Anime(
            id = "1", title = "Старое название", episodes = 12, rating = 0f, imageFileName = null,
            orderIndex = 0, dateAdded = 0L, shikimoriId = 47790, mediaType = MediaType.ANIME,
        )
        assertEquals("Из AniList", merged.title)
        assertTrue(merged.isInCollection(listOf(saved)))
    }

    @Test fun `two cloud records matching one older result do not repeat it, and anime seasons sharing a TMDB id stay apart`() {
        val first = hit("AniList", "1", "Cloud").copy(externalIds = ExternalIds(anilist = 1, mal = 5, tmdb = 77))
        val twin = hit("AniList", "2", "Twin").copy(externalIds = ExternalIds(anilist = 2, mal = 5))
        val season2 = hit("Shikimori", "6", "Season 2").copy(externalIds = ExternalIds(tmdb = 77))
        val merged = CloudMediaSearch.mergeCloudFirst(listOf(first, twin), listOf(hit("MAL", "5", "Old"), season2))
        assertEquals(listOf("Old", "Season 2"), merged.map { it.title })
    }
}
