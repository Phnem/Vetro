package com.example.myapplication.media.subtitles.cloud

import com.example.myapplication.audiobooks.catalog.BookCatalogConfig
import com.example.myapplication.media.source.VetroSubtitleTrack
import com.example.myapplication.media.source.await
import com.example.myapplication.media.subtitles.SubtitleLanguages
import com.example.myapplication.media.subtitles.SubtitleLoad
import com.example.myapplication.media.subtitles.SubtitleOffer
import java.io.File
import java.io.IOException
import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/*
 * Облачный перевод субтитров ИИ (api.vetrostudio.bid/v1/subs, tools/books-api/src/subs.js, скилл tools/books-api/skills/subtitle-translate).
 * Доступен только по подписке: сервер сам решает, есть ли права у установки (токен ставит CatalogAuthInterceptor).
 * VETRO-TAIL[subtitle-sources]: файл для перевода пока берётся из OpenSubtitles ([CloudSubtitleService.loadSource]); новые источники
 * (Wyzie, Jimaku) подключаются там же: достаточно отдать SubtitleLoad с файлом.
 */

/** Что показывать в меню: пункт «Перевод ИИ» виден только при [Entitled]. */
sealed interface CloudStatus {
    /** Сеть или сервер недоступны. */
    data object Unavailable : CloudStatus

    /** Сервер выключил перевод (подписка ещё не запущена). */
    data object Disabled : CloudStatus
    data object NotEntitled : CloudStatus
    /** [sources] — на сервере подключены файлы субтитров Wyzie: перевод работает и без аккаунта OpenSubtitles. */
    data class Entitled(val plan: String, val used: Int, val limit: Int, val sources: Boolean = false) : CloudStatus
}

/** Файл субтитров на сервере (Wyzie); [ref] непрозрачная ссылка, по ней Worker сам скачивает файл. */
data class WyzieOffer(val ref: String, val language: String, val release: String?, val hearingImpaired: Boolean)

data class WyzieQuery(val imdbId: String?, val tmdbId: Int?, val season: Int?, val episode: Int?, val languages: List<String>)

/** Откуда взят файл для перевода. [key] — число в номере дорожки плеера (см. [cloudTrackKey]). */
sealed interface CloudSource {
    val key: Long
    val language: String

    data class OpenSubtitles(val offer: SubtitleOffer) : CloudSource {
        override val key get() = offer.fileId
        override val language get() = offer.language
    }

    data class Wyzie(val offer: WyzieOffer) : CloudSource {
        // Номера файлов OpenSubtitles меньше 2·10⁹: пространства не пересекаются. hashCode строки стабилен между запусками.
        override val key get() = WYZIE_KEY_BASE + (offer.ref.hashCode().toLong() and 0x7fffffffL)
        override val language get() = offer.language
    }

    /**
     * Субтитры, которые распознал облачный Whisper: готовый SRT на телефоне, [id] — серия + озвучка (из него ключ дорожки).
     * [language] — язык речи, который определил Whisper.
     */
    data class Generated(val id: String, override val language: String, val srt: String) : CloudSource {
        override val key get() = GENERATED_KEY_BASE + (id.hashCode().toLong() and 0x7fffffffL)
    }
}

private const val WYZIE_KEY_BASE = 2_000_000_000L
private const val GENERATED_KEY_BASE = 10_000_000_000L

enum class CloudFailure { SUBSCRIPTION_REQUIRED, QUOTA_EXCEEDED, DISABLED, RATE_LIMITED, TOO_LARGE, NO_CUES, NETWORK, SERVER }

data class CloudCue(val startMs: Long, val endMs: Long, val text: String)

/** Описание тайтла: из него Worker берёт имена, обращения и тон. Все поля необязательны. */
data class CloudMeta(
    val title: String? = null,
    val titleRu: String? = null,
    val year: Int? = null,
    /** `movie` | `series`. */
    val type: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val synopsis: String? = null,
    val vetroId: String? = null,
)

/** Либо [srt] (файл скачан на телефоне), либо [sourceRef] (файл скачает Worker): ровно одно из двух. */
data class CloudRequest(
    val srt: String?,
    val sourceRef: String? = null,
    val target: String,
    /** Язык файла по данным провайдера; null — пусть определит Worker. */
    val providerLanguage: String?,
    val fromMs: Long,
    val meta: CloudMeta,
)

sealed interface CloudTranslation {
    /** [failed] — сколько реплик остались на языке оригинала. */
    data class Done(val cues: List<CloudCue>, val failed: Int, val src: String?) : CloudTranslation
    data class SameLanguage(val src: String?) : CloudTranslation
    data class Failure(val reason: CloudFailure, val used: Int = 0, val limit: Int = 0) : CloudTranslation
}

interface CloudSubtitleApi {
    suspend fun status(): CloudStatus
    suspend fun translate(request: CloudRequest): CloudTranslation

    /** Файлы субтитров на сервере для серии; сбой сети или пустой ответ — пустой список. */
    suspend fun sources(query: WyzieQuery): List<WyzieOffer>

    /** Файл Wyzie как есть (`GET /v1/subs/file`), без перевода и без траты квоты. */
    suspend fun file(ref: String): CloudFile = CloudFile.Failed(CloudTranslation.Failure(CloudFailure.SERVER))
}

sealed interface CloudFile {
    data class Text(val text: String) : CloudFile
    data class Failed(val failure: CloudTranslation.Failure) : CloudFile
}

/** Разбор ответов Worker: отдельно от сети, чтобы проверять на готовых строках. */
internal object CloudProtocol {
    private val json = Json { ignoreUnknownKeys = true }

    private fun obj(body: String): JsonObject? = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
    private fun JsonObject.str(key: String) = this[key]?.jsonPrimitive?.contentOrNull

    fun status(code: Int, body: String): CloudStatus {
        if (code !in 200..299) return CloudStatus.Unavailable
        val o = obj(body) ?: return CloudStatus.Unavailable
        return when {
            o["enabled"]?.jsonPrimitive?.booleanOrNull != true -> CloudStatus.Disabled
            o["entitled"]?.jsonPrimitive?.booleanOrNull != true -> CloudStatus.NotEntitled
            else -> CloudStatus.Entitled(
                plan = o.str("plan").orEmpty(),
                used = o["used"]?.jsonPrimitive?.intOrNull ?: 0,
                limit = o["limit"]?.jsonPrimitive?.intOrNull ?: 0,
                sources = o["sources"]?.jsonPrimitive?.booleanOrNull == true,
            )
        }
    }

    fun sources(code: Int, body: String): List<WyzieOffer> {
        if (code !in 200..299) return emptyList()
        val items = obj(body)?.get("items")?.jsonArray ?: return emptyList()
        return items.mapNotNull { item ->
            val o = item.jsonObject
            val ref = o.str("ref")?.takeIf { it.isNotBlank() }
            val lang = o.str("lang")?.takeIf { it.isNotBlank() }
            if (ref == null || lang == null) {
                null
            } else {
                WyzieOffer(ref, lang, o.str("release")?.takeIf { it.isNotBlank() }, o["hi"]?.jsonPrimitive?.booleanOrNull == true)
            }
        }
    }

    fun failure(code: Int, body: String): CloudTranslation.Failure {
        val o = obj(body)
        return when {
            code == 402 -> CloudTranslation.Failure(CloudFailure.SUBSCRIPTION_REQUIRED)
            code == 429 && o?.str("error") == "quota_exceeded" -> CloudTranslation.Failure(
                CloudFailure.QUOTA_EXCEEDED, o["used"]?.jsonPrimitive?.intOrNull ?: 0, o["limit"]?.jsonPrimitive?.intOrNull ?: 0,
            )
            code == 429 -> CloudTranslation.Failure(CloudFailure.RATE_LIMITED)
            code == 413 -> CloudTranslation.Failure(CloudFailure.TOO_LARGE)
            code == 422 -> CloudTranslation.Failure(CloudFailure.NO_CUES)
            // 401/403: у установки нет токена (аттестация не прошла) — для пользователя то же, что «сервис выключен».
            code == 503 || code == 401 || code == 403 -> CloudTranslation.Failure(CloudFailure.DISABLED)
            else -> CloudTranslation.Failure(CloudFailure.SERVER)
        }
    }

    /** Ответ без потока: язык файла уже равен целевому. */
    fun single(body: String): CloudTranslation {
        val o = obj(body)
        return if (o?.get("same_language")?.jsonPrimitive?.booleanOrNull == true) {
            CloudTranslation.SameLanguage(o.str("src"))
        } else {
            CloudTranslation.Failure(CloudFailure.SERVER)
        }
    }

    /** Поток NDJSON: порции собираются, пока не придёт `done`; обрыв без `done` — сбой сети. */
    fun stream(lines: Sequence<String>): CloudTranslation {
        val cues = mutableListOf<CloudCue>()
        var src: String? = null
        var done: JsonObject? = null
        for (line in lines) {
            val o = if (line.isBlank()) null else obj(line)
            when (o?.str("t")) {
                "meta" -> src = o.str("src")
                "batch" -> o["cues"]?.jsonArray?.forEach { c ->
                    val cue = c.jsonObject
                    val a = cue["a"]?.jsonPrimitive?.longOrNull
                    val b = cue["b"]?.jsonPrimitive?.longOrNull
                    val x = cue.str("x")
                    if (a != null && b != null && !x.isNullOrBlank()) cues += CloudCue(a, b, x)
                }
                "same_language" -> return CloudTranslation.SameLanguage(src)
                "error" -> return CloudTranslation.Failure(CloudFailure.SERVER)
                "done" -> done = o
            }
        }
        val finished = done ?: return CloudTranslation.Failure(CloudFailure.NETWORK)
        if (cues.isEmpty()) return CloudTranslation.Failure(CloudFailure.SERVER)
        return CloudTranslation.Done(
            cues = cues.sortedBy { it.startMs },
            failed = finished["failed"]?.jsonArray?.size ?: 0,
            src = finished.str("src") ?: src,
        )
    }
}

/** Клиент с токеном установки (CATALOG_HTTP): без него Worker отвечает 401. */
class HttpCloudSubtitleApi(
    http: OkHttpClient,
    private val apiV1: String = BookCatalogConfig.API_V1,
) : CloudSubtitleApi {
    // Серия переводится порциями за 10–40 секунд: общий срок длиннее обычных запросов каталога, а тишина в потоке — нет.
    private val client by lazy {
        http.newBuilder().callTimeout(4, TimeUnit.MINUTES).readTimeout(90, TimeUnit.SECONDS).build()
    }

    override suspend fun status(): CloudStatus = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url("$apiV1/subs/status").build()).await().use { CloudProtocol.status(it.code, it.body.string()) }
        } catch (_: IOException) {
            CloudStatus.Unavailable
        }
    }

    override suspend fun sources(query: WyzieQuery): List<WyzieOffer> = withContext(Dispatchers.IO) {
        val ids = when {
            query.imdbId != null -> "imdb" to query.imdbId
            query.tmdbId != null -> "tmdb" to query.tmdbId.toString()
            else -> return@withContext emptyList()
        }
        try {
            val url = "$apiV1/subs/sources".toHttpUrl().newBuilder().addQueryParameter(ids.first, ids.second).apply {
                if (query.season != null && query.episode != null) {
                    addQueryParameter("season", query.season.toString())
                    addQueryParameter("episode", query.episode.toString())
                }
                addQueryParameter("languages", query.languages.joinToString(","))
            }.build()
            client.newCall(Request.Builder().url(url).build()).await().use { CloudProtocol.sources(it.code, it.body.string()) }
        } catch (_: IOException) {
            emptyList()
        }
    }

    override suspend fun file(ref: String): CloudFile = withContext(Dispatchers.IO) {
        try {
            val url = "$apiV1/subs/file".toHttpUrl().newBuilder().addQueryParameter("ref", ref).build()
            client.newCall(Request.Builder().url(url).build()).await().use { resp ->
                val body = resp.body.string()
                if (resp.isSuccessful && body.isNotBlank()) CloudFile.Text(body) else CloudFile.Failed(CloudProtocol.failure(resp.code, body))
            }
        } catch (_: IOException) {
            CloudFile.Failed(CloudTranslation.Failure(CloudFailure.NETWORK))
        }
    }

    override suspend fun translate(request: CloudRequest): CloudTranslation = withContext(Dispatchers.IO) {
        try {
            val payload = buildJsonObject {
                request.srt?.let { put("srt", it) }
                request.sourceRef?.let { put("source_ref", it) }
                put("target", request.target)
                request.providerLanguage?.let { put("provider_language", it) }
                put("from_ms", request.fromMs)
                request.meta.title?.let { put("title", it) }
                request.meta.titleRu?.let { put("titleRu", it) }
                request.meta.year?.let { put("year", it) }
                request.meta.type?.let { put("type", it) }
                request.meta.season?.let { put("season", it) }
                request.meta.episode?.let { put("episode", it) }
                request.meta.synopsis?.let { put("synopsis", it) }
                request.meta.vetroId?.let { put("vetro_id", it) }
            }.toString()
            val call = Request.Builder().url("$apiV1/subs/translate")
                .post(payload.toRequestBody("application/json".toMediaType())).build()
            client.newCall(call).await().use { resp ->
                when {
                    !resp.isSuccessful -> CloudProtocol.failure(resp.code, resp.body.string())
                    resp.header("content-type")?.contains("ndjson") != true -> CloudProtocol.single(resp.body.string())
                    else -> {
                        val source = resp.body.source()
                        CloudProtocol.stream(generateSequence { source.readUtf8Line() })
                    }
                }
            }
        } catch (_: IOException) {
            CloudTranslation.Failure(CloudFailure.NETWORK)
        }
    }
}

object CloudSrt {
    fun encode(cues: List<CloudCue>): String = buildString {
        cues.forEachIndexed { n, c ->
            append(n + 1).append('\n').append(time(c.startMs)).append(" --> ").append(time(c.endMs)).append('\n').append(c.text).append("\n\n")
        }
    }

    internal fun time(ms: Long): String {
        val t = ms.coerceAtLeast(0)
        return "%02d:%02d:%02d,%03d".format(t / 3_600_000, t / 60_000 % 60, t / 1000 % 60, t % 1000)
    }
}

/** Номер дорожки в плеере: цифры после `opensubtitles:` (так меню находит загруженную дорожку), не пересекается с файлами OpenSubtitles. */
fun cloudTrackKey(sourceFileId: Long, target: String): Long {
    val language = SubtitleLanguages.all.indexOfFirst { it.code == target } + 1
    return CLOUD_KEY_BASE + sourceFileId * 1000 + language
}

private const val CLOUD_KEY_BASE = 1_000_000_000_000L

/** Ключ дорожки в плеере принадлежит облачному переводу (не файлу OpenSubtitles). */
fun isCloudTrackKey(key: Long): Boolean = key >= CLOUD_KEY_BASE

/** Перевод субтитров, которые распознал Whisper («Генерация»), а не файла серии из поиска. */
fun isGeneratedTrackKey(key: Long): Boolean = key >= GENERATED_TRACK_KEY_MIN

/** Файл Wyzie включён как есть, без перевода («Поиск субтитров»). */
fun isWyzieFileKey(key: Long): Boolean = key in WYZIE_FILE_KEY_RANGE

private const val GENERATED_TRACK_KEY_MIN = CLOUD_KEY_BASE + 10_000_000_000L * 1000
private val WYZIE_FILE_KEY_RANGE = 2_000_000_000L until 4_200_000_000L

sealed interface CloudResult {
    data class Loaded(val track: VetroSubtitleTrack) : CloudResult

    /** Файл для перевода не получен (учётка OpenSubtitles, квота, сеть). */
    data class SourceFailed(val load: SubtitleLoad) : CloudResult
    data class Cloud(val failure: CloudTranslation.Failure) : CloudResult

    /** Файл уже на целевом языке. */
    data object SameLanguage : CloudResult
}

/**
 * Перевод субтитров серии: исходный файл → Worker → SRT на диске → дорожка плеера. Готовый перевод лежит в [dir] и повторно не запрашивается;
 * с нераспознанными репликами (оригинал вместо перевода) он не кэшируется, чтобы следующая попытка получила их заново.
 */
class CloudSubtitleService(
    private val api: CloudSubtitleApi,
    private val loadSource: suspend (SubtitleOffer) -> SubtitleLoad,
    private val dir: File,
) {
    suspend fun status(): CloudStatus = api.status()

    suspend fun translate(offer: SubtitleOffer, target: String, meta: CloudMeta, fromMs: Long, ru: Boolean): CloudResult =
        translate(CloudSource.OpenSubtitles(offer), target, meta, fromMs, ru)

    suspend fun sources(query: WyzieQuery): List<WyzieOffer> = api.sources(query)

    /** Файл Wyzie скачивает сам Worker (приложению он не нужен), файл OpenSubtitles скачивается на телефоне аккаунтом пользователя. */
    suspend fun translate(source: CloudSource, target: String, meta: CloudMeta, fromMs: Long, ru: Boolean): CloudResult {
        val key = cloudTrackKey(source.key, target)
        val cached = File(dir, "cloud-${source.key}-$target.srt")
        if (cached.isFile && cached.length() > 0) return CloudResult.Loaded(track(cached, key, target, ru))

        val request = when (source) {
            is CloudSource.Wyzie -> CloudRequest(srt = null, sourceRef = source.offer.ref, target = target, providerLanguage = source.language, fromMs = fromMs, meta = meta)
            is CloudSource.Generated -> CloudRequest(srt = source.srt, target = target, providerLanguage = source.language.takeIf { it.isNotBlank() }, fromMs = fromMs, meta = meta)
            is CloudSource.OpenSubtitles -> {
                val file = when (val load = loadSource(source.offer)) {
                    is SubtitleLoad.Loaded -> load.track
                    else -> return CloudResult.SourceFailed(load)
                }
                val text = withContext(Dispatchers.IO) { decode(File(URI(file.url)).readBytes(), source.language) }
                CloudRequest(srt = text, target = target, providerLanguage = source.language, fromMs = fromMs, meta = meta)
            }
        }
        return when (val result = api.translate(request)) {
            is CloudTranslation.Done -> {
                val file = if (result.failed == 0) cached else File(dir, "cloud-${source.key}-$target-partial.srt")
                withContext(Dispatchers.IO) {
                    dir.mkdirs()
                    val tmp = File(dir, "${file.name}.tmp")
                    tmp.writeText(CloudSrt.encode(result.cues), Charsets.UTF_8)
                    file.delete()
                    tmp.renameTo(file)
                }
                CloudResult.Loaded(track(file, key, target, ru))
            }
            is CloudTranslation.SameLanguage -> CloudResult.SameLanguage
            is CloudTranslation.Failure -> CloudResult.Cloud(result)
        }
    }

    /** Файл Wyzie без перевода: скачивает Worker, на диске лежит как пришёл (SRT, VTT или ASS), дорожка плеера со своим языком. */
    suspend fun loadWyzie(offer: WyzieOffer, ru: Boolean): CloudResult {
        val source = CloudSource.Wyzie(offer)
        val file = File(dir, "wyzie-${source.key}.sub")
        if (!(file.isFile && file.length() > 0)) {
            val text = when (val got = api.file(offer.ref)) {
                is CloudFile.Text -> got.text
                is CloudFile.Failed -> return CloudResult.Cloud(got.failure)
            }
            withContext(Dispatchers.IO) {
                dir.mkdirs()
                val tmp = File(dir, "${file.name}.tmp")
                tmp.writeText(text, Charsets.UTF_8)
                file.delete()
                tmp.renameTo(file)
            }
        }
        val head = withContext(Dispatchers.IO) { file.bufferedReader().use { it.readText().take(400) } }
        val mime = when {
            head.trimStart('\uFEFF', ' ', '\n', '\r').startsWith("WEBVTT") -> "text/vtt"
            head.contains("[Script Info]") -> "text/x-ssa"
            else -> "application/x-subrip"
        }
        return CloudResult.Loaded(
            VetroSubtitleTrack(
                url = file.toURI().toString(),
                lang = offer.language,
                mimeType = mime,
                id = "${VetroSubtitleTrack.USER_ADDED_PREFIX}${source.key}",
                label = SubtitleLanguages.byCode(offer.language)?.label(ru) ?: offer.language,
            ),
        )
    }

    private fun track(file: File, key: Long, target: String, ru: Boolean) = VetroSubtitleTrack(
        url = file.toURI().toString(),
        lang = target,
        mimeType = "application/x-subrip",
        id = "${VetroSubtitleTrack.USER_ADDED_PREFIX}$key",
        label = (if (ru) "ИИ · " else "AI · ") + (SubtitleLanguages.byCode(target)?.label(ru) ?: target),
    )

    internal companion object {
        /** Файлы OpenSubtitles бывают не в UTF-8: строгая проверка, иначе однобайтная кодировка по языку. */
        fun decode(bytes: ByteArray, language: String): String {
            val body = if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) bytes.copyOfRange(3, bytes.size) else bytes
            return try {
                Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(body)).toString()
            } catch (_: CharacterCodingException) {
                val fallback = if (language.substringBefore('-') in CYRILLIC) "windows-1251" else "windows-1252"
                String(body, Charset.forName(fallback))
            }
        }

        private val CYRILLIC = setOf("ru", "uk", "be", "bg", "mk")
    }
}
