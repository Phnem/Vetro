package com.example.myapplication.mediacatalog

import com.example.myapplication.audiobooks.catalog.BookCatalogConfig
import com.example.myapplication.data.local.VetroLinks
import com.example.myapplication.data.models.Anime
import com.example.myapplication.data.repository.GenreRepository
import com.example.myapplication.domain.normalizeForSearch
import com.example.myapplication.media.source.await
import com.example.myapplication.network.AnimeDetails
import com.example.myapplication.network.ApiSearchResult
import com.example.myapplication.network.AppLanguage
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** `categoryType` игры в результате поиска и в записи коллекции. */
const val GAME_CATEGORY = "GAME"

/**
 * Каталог игр Vetro (`GET /v1/find?kind=game`, `GET /v1/games/{id}`). Других источников у игр нет: сбой сети даёт
 * пустую выдачу и пустую карточку.
 */
class GameCatalog(
    private val http: OkHttpClient,
    private val links: VetroLinks,
    private val genres: GenreRepository,
    private val apiV1: String = BookCatalogConfig.API_V1,
    private val covers: String = BookCatalogConfig.COVERS,
    private val coversSupported: () -> Boolean = { BookCatalogConfig.coversSupported },
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun search(query: String, language: AppLanguage, limit: Int = 30): List<ApiSearchResult> {
        val body = get(findUrl(query, limit)) ?: return emptyList()
        return parse(body, language)
    }

    /**
     * Карточка игры из коллекции. Id каталога берётся из привязки, а без неё (например, запись приехала
     * синхронизацией на другое устройство) игра ищется по названию и году.
     */
    suspend fun details(anime: Anime, language: AppLanguage): AnimeDetails? {
        val linked = links.all().firstOrNull { it.animeId == anime.id }?.vetroId?.takeIf(::isGameId)
        val id = linked ?: idByTitle(anime) ?: return null
        val url = "$apiV1/games/$id".toHttpUrlOrNull() ?: return null
        val row = get(url)?.let { runCatching { json.parseToJsonElement(it) as? JsonObject }.getOrNull() } ?: return null
        return toDetails(row, language)
    }

    private fun findUrl(query: String, limit: Int): HttpUrl? = "$apiV1/find".toHttpUrlOrNull()?.newBuilder()
        ?.addQueryParameter("q", query)?.addQueryParameter("kind", "game")?.addQueryParameter("limit", limit.toString())?.build()

    private suspend fun idByTitle(anime: Anime): String? {
        val names = listOfNotNull(anime.title, anime.titleEn, anime.titleRu)
            .map { it.normalizeForSearch() }.filter { it.isNotEmpty() }.toSet()
        val body = get(findUrl(anime.title, 10)) ?: return null
        val year = anime.releaseYear?.takeIf { it > 0 }
        val same = rows(body).filter { row ->
            listOfNotNull(row.string("ru"), row.string("en"), row.string("orig")).any { it.normalizeForSearch() in names }
        }
        return (same.firstOrNull { year == null || it.int("y") == year } ?: same.firstOrNull())?.string("id")
    }

    private suspend fun get(url: HttpUrl?): String? {
        if (url == null) return null
        return withContext(Dispatchers.IO) {
            try {
                val client = http.newBuilder().callTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS).build()
                client.newCall(Request.Builder().url(url).build()).await().use { response ->
                    if (response.isSuccessful) response.body.string() else null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun rows(body: String): List<JsonObject> = runCatching {
        ((json.parseToJsonElement(body) as? JsonObject)?.get("items") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
    }.getOrDefault(emptyList())

    internal fun parse(body: String, language: AppLanguage): List<ApiSearchResult> =
        rows(body).mapNotNull { toResult(it, language) }

    private fun toResult(o: JsonObject, language: AppLanguage): ApiSearchResult? {
        val id = o.string("id")?.takeIf(::isGameId) ?: return null
        val title = title(o, language) ?: return null
        val detail = o["detail"] as? JsonObject
        return ApiSearchResult(
            title = title,
            altTitle = altTitle(o, title),
            posterUrl = poster(o, id),
            episodes = 0,
            description = detail?.let { description(it, language) }.orEmpty(),
            type = platforms(o).ifBlank { gameLabel(language) },
            genres = detail?.let { genreLabels(it, language) }.orEmpty(),
            rating = detail?.let(::rating),
            studio = o.string("dev"),
            source = SOURCE,
            categoryType = GAME_CATEGORY,
            externalId = id,
            seasonYear = o.int("y"),
            originalTitle = o.string("orig"),
            titleEn = o.string("en"),
            titleRu = o.string("ru"),
            fromVetroCatalog = true,
            isOngoing = isOngoing(o),
            statusRaw = o.string("st"),
            extraFacts = facts(detail, language),
        )
    }

    internal fun toDetails(o: JsonObject, language: AppLanguage): AnimeDetails? {
        val id = o.string("id")?.takeIf(::isGameId) ?: return null
        val title = title(o, language) ?: return null
        val detail = o["detail"] as? JsonObject
        return AnimeDetails(
            title = title,
            altTitle = altTitle(o, title),
            description = detail?.let { description(it, language) }.orEmpty(),
            type = platforms(o).ifBlank { gameLabel(language) },
            status = o.string("st").orEmpty(),
            episodesAired = 0,
            episodesTotal = null,
            nextEpisode = null,
            genres = detail?.let { genreLabels(it, language) }.orEmpty(),
            rating = detail?.let(::rating),
            posterUrl = poster(o, id),
            source = SOURCE,
            airedOn = detail?.string("date"),
            studio = o.string("dev"),
            seasonYear = o.int("y"),
            extraFacts = facts(detail, language),
        )
    }

    /** Вышла — `false`; анонсированная и в разработке — `true` (на странице «Ongoing»); неизвестный статус — null. */
    private fun isOngoing(o: JsonObject): Boolean? = when (o.string("st")?.lowercase()) {
        null -> null
        "released" -> false
        else -> true
    }

    /**
     * Факты со страницы каталога: дата выхода, серия, режимы и оценка критиков. Платформы и разработчик уже лежат
     * в `type` и `studio`, поэтому здесь их нет.
     */
    private fun facts(detail: JsonObject?, language: AppLanguage): List<Pair<String, String>> {
        val ru = language == AppLanguage.RU
        return buildList {
            detail?.string("date")?.let { add((if (ru) "Релиз" else "Release") to it) }
            detail?.string("ser")?.let { add((if (ru) "Серия" else "Series") to it) }
            val modes = (detail?.get("modes") as? JsonArray).orEmpty()
                .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }
                .map { modeLabel(it, ru) }.distinct()
            if (modes.isNotEmpty()) add((if (ru) "Режимы" else "Modes") to modes.joinToString(", "))
            detail?.int("critic")?.takeIf { it > 0 }?.let { add((if (ru) "Критики" else "Critics") to "$it / 100") }
        }
    }

    private fun modeLabel(code: String, ru: Boolean): String = when (code.lowercase()) {
        "singleplayer" -> if (ru) "Одиночная" else "Single-player"
        "multiplayer" -> if (ru) "Мультиплеер" else "Multiplayer"
        "coop" -> if (ru) "Кооператив" else "Co-op"
        "pvp" -> "PvP"
        "splitscreen" -> if (ru) "Разделённый экран" else "Split-screen"
        "mmo" -> "MMO"
        else -> code.replaceFirstChar { it.uppercase() }
    }

    private fun gameLabel(language: AppLanguage): String = if (language == AppLanguage.RU) "Игра" else "Game"

    /** Русское название есть у меньшинства игр: в русском интерфейсе остальные идут под английским. */
    private fun title(o: JsonObject, language: AppLanguage): String? {
        val ru = o.string("ru")
        val en = o.string("en")
        val orig = o.string("orig")
        return if (language == AppLanguage.RU) ru ?: en ?: orig else en ?: orig ?: ru
    }

    private fun altTitle(o: JsonObject, title: String): String? =
        listOfNotNull(o.string("en"), o.string("ru"), o.string("orig")).firstOrNull { it != title }

    private fun poster(o: JsonObject, id: String): String? {
        val copied = ((o.int("f") ?: 0) and 1) != 0 && coversSupported()
        return if (copied) "$covers/games/large/$id.avif?v=${o.int("cv") ?: 0}" else o.string("img")
    }

    private fun platforms(o: JsonObject): String =
        (o["pl"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.take(MAX_PLATFORMS).joinToString(" · ")

    /** Описание на языке интерфейса; перевода может не быть — тогда английское. */
    private fun description(detail: JsonObject, language: AppLanguage): String {
        val desc = detail["desc"] as? JsonObject
        val text = desc?.string("t")
        val lang = desc?.string("l")?.lowercase()
        val own = text?.takeIf { lang == null || lang.startsWith(language.name.lowercase()) }
        return own ?: detail.string("descEn") ?: text.orEmpty()
    }

    /** Каталог отдаёт жанры каноническими английскими именами; подписи берутся из общего списка жанров. */
    private fun genreLabels(detail: JsonObject, language: AppLanguage): List<String> =
        (detail["gen"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }
            .map { genres.getLabel(it, language) }
            .distinct()

    /** Оценка 0..10 → шкала [ApiSearchResult.rating]: больше 10 — это десятые доли, как у остального каталога. */
    private fun rating(detail: JsonObject): Int? {
        val value = ((detail["rate"] as? JsonObject)?.get("v") as? JsonPrimitive)?.doubleOrNull?.takeIf { it > 0 } ?: return null
        return if (value > 1.0) (value * 10).roundToInt() else 1
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    private fun isGameId(id: String): Boolean = id.length == 9 && id.startsWith("G")

    private companion object {
        const val SOURCE = "Vetro"
        const val TIMEOUT_MS = 8_000L
        const val MAX_PLATFORMS = 4
    }
}
