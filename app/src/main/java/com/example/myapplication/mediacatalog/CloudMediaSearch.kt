package com.example.myapplication.mediacatalog

import com.example.myapplication.audiobooks.catalog.BookCatalogConfig
import com.example.myapplication.media.source.await
import com.example.myapplication.network.ApiSearchResult
import com.example.myapplication.network.AppContentType
import com.example.myapplication.network.AppLanguage
import com.example.myapplication.network.ExternalIds
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Облачный каталог аниме, фильмов и сериалов (`GET /v1/find?kind=`): при поиске по выбранному направлению ищет только в своей базе
 * (аниме — в аниме, фильмы — в фильмах, сериалы — в сериалах), а каждая запись приходит с пометкой `kind`.
 * Сбой сети или таймаут — пустой список: поиск идёт по прежним источникам, как до каталога.
 */
class CloudMediaSearch(
    private val http: OkHttpClient,
    private val apiV1: String = BookCatalogConfig.API_V1,
    private val covers: String = BookCatalogConfig.COVERS,
    private val coversSupported: () -> Boolean = { BookCatalogConfig.coversSupported },
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Направление поиска → базы облака (`kind` API). «TV Series» в приложении — это и сериалы, и фильмы, поэтому ищет в двух базах;
     * для манги в облаке базы нет.
     */
    fun kindsOf(contentType: AppContentType): List<String> = when (contentType) {
        AppContentType.ANIME -> listOf("anime")
        AppContentType.MOVIE -> listOf("movie")
        AppContentType.SERIES -> listOf("tv", "movie")
        else -> emptyList()
    }

    suspend fun search(query: String, contentType: AppContentType, language: AppLanguage, limit: Int = 20): List<ApiSearchResult> {
        val kinds = kindsOf(contentType)
        if (kinds.isEmpty()) return emptyList()
        return withContext(Dispatchers.IO) {
            val lists = coroutineScope { kinds.map { kind -> async { fetch(query, kind, contentType, language, limit) } }.awaitAll() }
            interleave(lists).take(limit)
        }
    }

    private fun fetch(query: String, kind: String, contentType: AppContentType, language: AppLanguage, limit: Int): List<ApiSearchResult> =
        try {
            val url = "$apiV1/find".toHttpUrlOrNull()?.newBuilder()
                ?.addQueryParameter("q", query)?.addQueryParameter("kind", kind)?.addQueryParameter("limit", limit.toString())?.build()
            if (url == null) {
                emptyList()
            } else {
                val client = http.newBuilder().callTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS).build()
                client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                    if (!resp.isSuccessful) emptyList() else parse(resp.body.string(), contentType, language)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

    internal fun parse(body: String, contentType: AppContentType, language: AppLanguage): List<ApiSearchResult> =
        json.parseToJsonElement(body).jsonObject["items"]?.jsonArray.orEmpty().mapNotNull { toResult(it.jsonObject, contentType, language) }

    internal suspend fun byVetroId(id: String, language: AppLanguage): ApiSearchResult? = withContext(Dispatchers.IO) {
        val url = "$apiV1/media/$id".toHttpUrlOrNull() ?: return@withContext null
        http.newCall(Request.Builder().url(url).build()).await().use { response ->
            if (!response.isSuccessful) return@use null
            val row = json.parseToJsonElement(response.body.string()) as? JsonObject ?: return@use null
            if (row.string("id") != id) return@use null
            val type = when (row.string("kind")) {
                "anime" -> AppContentType.ANIME
                "movie" -> AppContentType.MOVIE
                "tv" -> AppContentType.SERIES
                else -> return@use null
            }
            toResult(row, type, language, allowVetroOnly = true)
        }
    }

    /**
     * Запись облака в тот же вид, что дают прежние источники: по id в других базах (AniList, Shikimori, MAL, TMDB) результат открывается и
     * добавляется прежним путём. Записи без таких id пропускаются: открыть их было бы нечем.
     */
    internal fun toResult(
        o: JsonObject,
        contentType: AppContentType,
        language: AppLanguage,
        allowVetroOnly: Boolean = false,
    ): ApiSearchResult? {
        fun s(k: String) = o[k]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        val ext = o["ext"]?.jsonObject
        fun id(k: String) = ext?.get(k)?.jsonPrimitive?.intOrNull
        val ru = s("ru")
        val en = s("en")
        val ro = s("ro")
        val orig = s("orig")
        val title = (if (language == AppLanguage.RU) ru ?: en ?: ro ?: orig else en ?: ro ?: ru ?: orig) ?: return null
        val alt = listOfNotNull(en, ro, ru, orig).firstOrNull { it != title }
        val cloudId = s("id") ?: return null
        val cv = o["cv"]?.jsonPrimitive?.intOrNull ?: 0
        val hasCover = ((o["f"]?.jsonPrimitive?.intOrNull ?: 0) and 1) != 0 && coversSupported()
        val poster = if (hasCover) "$covers/media/large/$cloudId.avif?v=$cv" else null
        val year = o["y"]?.jsonPrimitive?.intOrNull
        val ids = ExternalIds(
            anilist = id("anilist"), mal = id("mal"), shikimori = id("shikimori"),
            tmdb = id("tmdb"), imdb = ext?.get("imdb")?.jsonPrimitive?.contentOrNull, tvdb = id("tvdb"),
        )
        val externalSource = when (contentType) {
            AppContentType.ANIME -> when {
                ids.anilist != null -> "AniList" to ids.anilist.toString()
                ids.shikimori != null -> "Shikimori" to ids.shikimori.toString()
                ids.mal != null -> "MAL" to ids.mal.toString()
                else -> null
            }
            AppContentType.MOVIE, AppContentType.SERIES -> ids.tmdb?.let { "TMDB" to it.toString() }
            else -> return null
        }
        val (source, externalId) = externalSource ?: if (allowVetroOnly) "Vetro" to cloudId else return null
        // Вкладка «TV Series» отдаёт и фильмы: у каждой записи свой тип по базе, из которой она пришла (id TMDB фильма и сериала не совпадают по смыслу).
        val itemType = when {
            contentType == AppContentType.ANIME -> AppContentType.ANIME
            s("kind") == "movie" -> AppContentType.MOVIE
            s("kind") == "tv" -> AppContentType.SERIES
            else -> contentType
        }
        val detail = o["detail"] as? JsonObject
        val status = detail?.string("st")?.lowercase()
        val total = (detail?.get("eps") as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }
        // У выходящего или анонсированного аниме `eps` — план, а не вышедшее: счётчиком коллекции он стать не должен.
        val notAired = itemType == AppContentType.ANIME && status in NOT_FINISHED
        return ApiSearchResult(
            title = title,
            altTitle = alt,
            posterUrl = poster,
            episodes = if (itemType == AppContentType.MOVIE) 1 else total?.takeUnless { notAired } ?: 0,
            description = detail?.let { description(it, language) }.orEmpty(),
            type = when (itemType) {
                AppContentType.ANIME -> "ANIME"
                AppContentType.MOVIE -> "Movie"
                else -> "TV"
            },
            genres = detail?.let { genres(it, itemType == AppContentType.ANIME, language) }.orEmpty(),
            rating = detail?.let { rating(it) },
            isOngoing = when (status) {
                "ongoing", "current" -> true
                "released" -> false
                else -> null
            },
            totalEpisodes = total.takeUnless { itemType == AppContentType.MOVIE },
            statusRaw = status,
            studio = detail?.let { it.strings("stu").firstOrNull() ?: it.strings("prod").firstOrNull() },
            source = source,
            categoryType = itemType.name,
            externalId = externalId,
            malId = ids.mal,
            format = s("st")?.uppercase(),
            seasonYear = year,
            originalTitle = orig,
            titleEn = en,
            titleRu = ru,
            externalIds = ids,
            fromVetroCatalog = true,
        )
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.strings(key: String): List<String> =
        (this[key] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank) }

    /** Описание только на языке интерфейса (или без пометки языка). */
    private fun description(detail: JsonObject, language: AppLanguage): String? {
        val desc = detail["desc"] as? JsonObject ?: return null
        val lang = desc.string("l")?.lowercase()
        return desc.string("t")?.takeIf { lang == null || lang.startsWith(language.name.lowercase()) }
    }

    /**
     * В `gen` вперемешку жанры и мелкие метки каталогов, на двух языках. У аниме жанры записаны с заглавной (метки — строчными);
     * у фильмов и сериалов жанры бывают и строчными. Из подходящих берутся записанные на языке интерфейса, если такие есть.
     */
    private fun genres(detail: JsonObject, anime: Boolean, language: AppLanguage): List<String> {
        val all = detail.strings("gen")
        val named = all.filter { it.first().isUpperCase() }.ifEmpty { if (anime) emptyList() else all }
        val own = named.filter { name -> name.any { it in 'Ѐ'..'ӿ' } == (language == AppLanguage.RU) }
        return own.ifEmpty { named }.map { it.replaceFirstChar(Char::titlecase) }.distinct()
    }

    /** Оценка каталога 0..10 → шкала [ApiSearchResult.rating]: больше 10 — это десятые доли, иначе целые баллы. */
    private fun rating(detail: JsonObject): Int? {
        val value = ((detail["rate"] as? JsonObject)?.get("v") as? JsonPrimitive)?.doubleOrNull?.takeIf { it > 0 } ?: return null
        return if (value > 1.0) (value * 10).roundToInt() else 1
    }

    companion object {
        private const val TIMEOUT_MS = 2500L
        private val NOT_FINISHED = setOf("ongoing", "current", "announced", "tba")

        /** Списки баз по очереди, лучший из каждой первым: порядок внутри базы сохраняется. */
        internal fun <T> interleave(lists: List<List<T>>): List<T> {
            val out = ArrayList<T>()
            var i = 0
            while (lists.any { i < it.size }) {
                lists.forEach { if (i < it.size) out += it[i] }
                i++
            }
            return out
        }

        /**
         * Облачная выдача — первой (она быстрее и уже отфильтрована по базе), остальное из прежних источников следом. Если запись есть и там,
         * и там (совпал id любой из баз), остаётся прежняя: у неё богаче постер, описание и жанры, а место и подпись берутся облачные.
         * Остальные копии того же тайтла из прежних источников убираются.
         */
        fun mergeCloudFirst(cloud: List<ApiSearchResult>, existing: List<ApiSearchResult>): List<ApiSearchResult> {
            if (cloud.isEmpty()) return existing
            val index = HashMap<String, MutableList<Int>>()
            existing.forEachIndexed { i, r -> identityKeys(r).forEach { index.getOrPut(it) { mutableListOf() }.add(i) } }
            val used = HashSet<Int>()
            val head = cloud.mapNotNull { c ->
                val matches = identityKeys(c).flatMap { index[it].orEmpty() }.distinct()
                if (matches.isEmpty()) return@mapNotNull c
                // Все совпадения уже заняты записью выше — это тот же тайтл, второй раз он не нужен.
                val free = matches.filter { it !in used }
                used += free
                val best = free.firstOrNull { existing[it].episodes > 0 } ?: free.firstOrNull()
                best?.let { filledFrom(existing[it], c) }
            }
            return head + existing.filterIndexed { i, _ -> i !in used }
        }

        /** Запись прежнего источника с подписью каталога; чего у неё нет, берётся из каталога. */
        private fun filledFrom(own: ApiSearchResult, cloud: ApiSearchResult) = own.copy(
            fromVetroCatalog = true,
            posterUrl = own.posterUrl ?: cloud.posterUrl,
            // Ноль серий у выходящего тайтла — «пока неизвестно», планом каталога его не заменить.
            episodes = if (own.episodes <= 0 && own.isOngoing != true) cloud.episodes else own.episodes,
            description = own.description.ifBlank { cloud.description },
            genres = own.genres.ifEmpty { cloud.genres },
            rating = own.rating?.takeIf { it > 0 } ?: cloud.rating,
            studio = own.studio ?: cloud.studio,
            seasonYear = own.seasonYear ?: cloud.seasonYear,
            isOngoing = own.isOngoing ?: cloud.isOngoing,
            statusRaw = own.statusRaw ?: cloud.statusRaw,
            totalEpisodes = own.totalEpisodes ?: cloud.totalEpisodes,
            // Каталог знает id всех баз. Без них склеенная карточка (скажем, от AniList) не узнавала
            // тайтл, сохранённый с одним shikimoriId, и предлагала добавить его ещё раз.
            malId = own.malId ?: cloud.malId,
            externalIds = own.externalIds.copy(
                anilist = own.externalIds.anilist ?: cloud.externalIds.anilist,
                mal = own.externalIds.mal ?: cloud.externalIds.mal,
                shikimori = own.externalIds.shikimori ?: cloud.externalIds.shikimori,
                tmdb = own.externalIds.tmdb ?: cloud.externalIds.tmdb,
                imdb = own.externalIds.imdb ?: cloud.externalIds.imdb,
                tvdb = own.externalIds.tvdb ?: cloud.externalIds.tvdb,
            ),
        )

        /**
         * Все id записи с пометкой базы и типа. Тип входит в ключ: у TMDB фильм 550 и сериал 550 — разные тайтлы. У аниме id TMDB не
         * берётся: он общий для всех сезонов.
         */
        private fun identityKeys(r: ApiSearchResult): List<String> {
            val perSeason = r.categoryType == "ANIME" || r.categoryType == "MANGA"
            return listOfNotNull(
                r.externalId?.let { r.source to it },
                r.externalIds.anilist?.let { "anilist" to it.toString() },
                r.externalIds.shikimori?.let { "shikimori" to it.toString() },
                (r.externalIds.mal ?: r.malId)?.let { "mal" to it.toString() },
                r.externalIds.tmdb?.takeUnless { perSeason }?.let { "tmdb" to it.toString() },
            ).map { (source, id) ->
                val base = source.lowercase().let { if (it == "jikan") "mal" else it }
                "$base:${r.categoryType}:$id"
            }.distinct()
        }
    }
}
