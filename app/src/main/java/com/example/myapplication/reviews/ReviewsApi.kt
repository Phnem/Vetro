package com.example.myapplication.reviews

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/*
 * Публичные отзывы под тайтлами (api.vetrostudio.bid/v1/reviews, tools/books-api/src/reviews.js).
 * Автор анонимен: сервер хранит только хеш id аккаунта и отдаёт без автора. Токен установки ставит CatalogAuthInterceptor,
 * для записи к нему добавляется токен аккаунта (заголовок X-Vetro-Account).
 */

/** Сводка по тайтлу: [average] по 10-балльной шкале (null, пока нет ни одной оценки), [histogram] — число оценок с 1 по 10 баллов. */
data class ReviewSummary(val count: Int, val rated: Int, val average: Double?, val histogram: List<Int>)

data class Review(
    val id: Long,
    /** Оценка ×10 (как в [com.example.myapplication.data.models.RatingScale]); null — отзыв без оценки. */
    val rating: Int?,
    /** Текст на языке приложения, если сервер его перевёл; иначе оригинал. */
    val text: String,
    /** Текст автора, когда [text] — перевод ИИ. */
    val original: String?,
    val translated: Boolean,
    val spoiler: Boolean,
    val watched: Int?,
    val total: Int?,
    val at: Long,
)

data class ReviewPage(val summary: ReviewSummary, val items: List<Review>, val next: String?)

data class ReviewDraft(
    val vetroId: String,
    /** Оценка ×10 или null. */
    val rating: Int?,
    val text: String,
    val spoiler: Boolean,
    val watched: Int?,
    val total: Int?,
)

sealed interface PublishOutcome {
    data class Published(val spoiler: Boolean) : PublishOutcome

    /** Сервер принял отзыв, но ИИ-модератор был недоступен: отзыв скрыт и появится после проверки (подписка не нужна). */
    data object Pending : PublishOutcome

    /** Модератор отклонил текст: [reason] — `slur`, `hate`, `threat`, `insult`, `spam`, `pii`. */
    data class Rejected(val reason: String) : PublishOutcome

    /** Сервер не принял токен аккаунта: войти заново. */
    data object AccountRequired : PublishOutcome

    /** Проверка недоступна или превышен лимит: попробовать позже. */
    data object Busy : PublishOutcome

    /** Нет сети или сервер ответил ошибкой. */
    data object Failed : PublishOutcome
}

interface ReviewsApi {
    suspend fun list(vetroId: String, lang: String, cursor: String? = null): Result<ReviewPage>
    suspend fun publish(accountToken: String, draft: ReviewDraft): PublishOutcome

    /** Удаляет свой отзыв; true, если сервер подтвердил (в том числе когда отзыва уже нет). */
    suspend fun delete(accountToken: String, vetroId: String): Boolean

    /** Удаляет все отзывы аккаунта (выход из сообщества). */
    suspend fun deleteAll(accountToken: String): Boolean
}

class HttpReviewsApi(
    http: OkHttpClient,
    private val apiV1: String,
) : ReviewsApi {
    private val json = Json { ignoreUnknownKeys = true }
    private val client by lazy { http.newBuilder().callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS).build() }

    override suspend fun list(vetroId: String, lang: String, cursor: String?): Result<ReviewPage> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "$apiV1/reviews".toHttpUrlOrNull()?.newBuilder()?.apply {
                addQueryParameter("id", vetroId)
                addQueryParameter("lang", lang)
                if (cursor != null) addQueryParameter("cursor", cursor)
            }?.build() ?: error("bad url")
            client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                parsePage(resp.body.string())
            }
        }.onFailure { if (it is CancellationException) throw it }
    }

    override suspend fun publish(accountToken: String, draft: ReviewDraft): PublishOutcome = withContext(Dispatchers.IO) {
        try {
            val body = buildJsonObject {
                put("id", draft.vetroId)
                draft.rating?.let { put("rating", it) }
                put("text", draft.text)
                put("spoiler", draft.spoiler)
                draft.watched?.let { put("watched", it) }
                draft.total?.let { put("total", it) }
            }.toString()
            val request = Request.Builder()
                .url("$apiV1/reviews")
                .header("X-Vetro-Account", accountToken)
                .post(body.toRequestBody(JSON_TYPE))
                .build()
            client.newCall(request).execute().use { resp -> parsePublish(resp.code, resp.body.string()) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            PublishOutcome.Failed
        }
    }

    override suspend fun delete(accountToken: String, vetroId: String): Boolean = withContext(Dispatchers.IO) {
        send("$apiV1/reviews".toHttpUrlOrNull()?.newBuilder()?.addQueryParameter("id", vetroId)?.build()?.toString(), accountToken)
    }

    override suspend fun deleteAll(accountToken: String): Boolean = withContext(Dispatchers.IO) { send("$apiV1/reviews/mine", accountToken) }

    private fun send(url: String?, accountToken: String): Boolean = try {
        val request = Request.Builder().url(url ?: error("bad url")).header("X-Vetro-Account", accountToken).delete().build()
        client.newCall(request).execute().use { it.isSuccessful }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    internal fun parsePage(body: String): ReviewPage = parseReviewPage(json, body)

    internal fun parsePublish(code: Int, body: String): PublishOutcome = parsePublishOutcome(json, code, body)

    companion object {
        private const val TIMEOUT_SECONDS = 20L
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull

/** Разбор ответа списка: отдельно от сети, чтобы проверять на готовых строках. */
internal fun parseReviewPage(json: Json, body: String): ReviewPage {
    val root = json.parseToJsonElement(body).jsonObject
    val s = root["summary"]?.jsonObject
    val histogram = s?.get("hist")?.jsonArray?.map { it.jsonPrimitive.intOrNull ?: 0 }.orEmpty()
    val summary = ReviewSummary(
        count = s?.int("count") ?: 0,
        rated = s?.int("rated") ?: 0,
        average = s?.get("avg")?.jsonPrimitive?.doubleOrNull,
        histogram = (histogram + List(10) { 0 }).take(10),
    )
    val items = root["items"]?.jsonArray.orEmpty().mapNotNull { element ->
        val o = element.jsonObject
        val id = o["id"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
        val text = o["text"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        Review(
            id = id,
            rating = o.int("rating"),
            text = text,
            original = o["original"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
            translated = o["translated"]?.jsonPrimitive?.booleanOrNull ?: false,
            spoiler = o["spoiler"]?.jsonPrimitive?.booleanOrNull ?: false,
            watched = o.int("watched"),
            total = o.int("total"),
            at = o["at"]?.jsonPrimitive?.longOrNull ?: 0L,
        )
    }
    return ReviewPage(summary, items, root["next"]?.jsonPrimitive?.contentOrNull)
}

internal fun parsePublishOutcome(json: Json, code: Int, body: String): PublishOutcome {
    val o = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
    return when {
        code == 202 || o?.get("pending")?.jsonPrimitive?.booleanOrNull == true -> PublishOutcome.Pending
        code in 200..299 -> PublishOutcome.Published(o?.get("spoiler")?.jsonPrimitive?.booleanOrNull ?: false)
        code == 422 -> PublishOutcome.Rejected(o?.get("reason")?.jsonPrimitive?.contentOrNull ?: "insult")
        code == 401 -> PublishOutcome.AccountRequired
        code == 429 || code == 503 -> PublishOutcome.Busy
        else -> PublishOutcome.Failed
    }
}
