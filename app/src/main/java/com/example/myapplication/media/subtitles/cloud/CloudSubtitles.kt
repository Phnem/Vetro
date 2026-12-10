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
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/*
 * Субтитры из облака. Сервер Vetro (api.vetrostudio.bid/v1/subs, tools/books-api/src/subs.js) отдаёт всем установкам файлы субтитров
 * (Wyzie): ключ провайдера лежит на сервере и приложению не виден, токен установки ставит CatalogAuthInterceptor. Перевод ИИ делает
 * телефон на ключе самого пользователя (BYOK, [ByokSubtitleTranslator]), сервер ничего не переводит.
 * VETRO-TAIL[subtitle-sources]: файл для перевода пока берётся из OpenSubtitles ([CloudSubtitleService.loadSource]); новые источники
 * (Wyzie, Jimaku) подключаются там же: достаточно отдать SubtitleLoad с файлом.
 */

/**
 * Что умеет облачная часть меню. [sources] — сервер отдаёт файлы субтитров (работает у всех установок); [translate] — подключён ключ,
 * на котором телефон переводит субтитры ИИ.
 */
data class CloudStatus(val sources: Boolean = false, val translate: Boolean = false) {
    /** Хоть что-то из облака доступно: раздел «Поиск субтитров» рисует облачную часть. */
    val any: Boolean get() = sources || translate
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

/** [NO_KEY] — для ИИ-перевода или распознавания речи не подключён ключ. */
enum class CloudFailure { NO_KEY, DISABLED, RATE_LIMITED, TOO_LARGE, NO_CUES, NETWORK, SERVER }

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
    data class Failure(val reason: CloudFailure) : CloudTranslation
}

interface CloudSubtitleApi {
    suspend fun status(): CloudStatus
    suspend fun translate(request: CloudRequest): CloudTranslation

    /** Файлы субтитров на сервере для серии; сбой сети или пустой ответ — пустой список. */
    suspend fun sources(query: WyzieQuery): List<WyzieOffer>

    /** Файл Wyzie как есть (`GET /v1/subs/file`), без перевода. */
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

    /** Ответ `/v1/subs/status`: `{enabled, sources}`. Старый ответ с правами и тарифом читается так же: нужны только эти два поля. */
    fun status(code: Int, body: String): CloudStatus {
        if (code !in 200..299) return CloudStatus()
        val o = obj(body) ?: return CloudStatus()
        val enabled = o["enabled"]?.jsonPrimitive?.booleanOrNull == true
        return CloudStatus(sources = enabled && o["sources"]?.jsonPrimitive?.booleanOrNull == true)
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

    fun failure(code: Int, body: String): CloudTranslation.Failure = when (code) {
        429 -> CloudTranslation.Failure(CloudFailure.RATE_LIMITED)
        413 -> CloudTranslation.Failure(CloudFailure.TOO_LARGE)
        422 -> CloudTranslation.Failure(CloudFailure.NO_CUES)
        // 401/402/403: у установки нет токена (аттестация не прошла) или старый сервер ещё просит права: для пользователя то же, что «сервис выключен».
        503, 401, 402, 403 -> CloudTranslation.Failure(CloudFailure.DISABLED)
        else -> CloudTranslation.Failure(CloudFailure.SERVER)
    }
}

/** Клиент с токеном установки (CATALOG_HTTP): без него Worker отвечает 401. Статус, поиск и скачивание файлов субтитров. */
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
            CloudStatus()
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

    /** Сервер субтитры не переводит: перевод идёт на ключе пользователя ([ByokAwareCloudSubtitleApi]). */
    override suspend fun translate(request: CloudRequest): CloudTranslation = CloudTranslation.Failure(CloudFailure.NO_KEY)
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
