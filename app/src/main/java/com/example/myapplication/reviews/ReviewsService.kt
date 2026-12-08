package com.example.myapplication.reviews

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.example.myapplication.data.local.VetroLinks
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Что пользователь решил про публикацию своего отзыва тайтла. */
sealed interface ReviewShareState {
    /** Ещё не спрашивали. */
    data object None : ReviewShareState

    /** Отзыв опубликован: правки комментария уходят на сервер сами, а удаление комментария убирает и отзыв. */
    data object Shared : ReviewShareState

    /** Отказался для текста с таким хешем; про другой текст спросим снова. */
    data class Declined(val textHash: String) : ReviewShareState
}

/**
 * Решение «поделиться / нет» по тайтлу. Лежит рядом с настройками по одному ключу на тайтл (как [com.example.myapplication.data.local.CardCommentStore]):
 * решение локально для устройства, миграция БД ему не нужна.
 */
class ReviewShareStore(private val dataStore: DataStore<Preferences>) {

    fun observe(animeId: String): Flow<ReviewShareState> = dataStore.data.map { decode(it[key(animeId)]) }.distinctUntilChanged()

    suspend fun get(animeId: String): ReviewShareState = decode(dataStore.data.first()[key(animeId)])

    suspend fun markShared(animeId: String) = dataStore.edit { it[key(animeId)] = SHARED }

    suspend fun markDeclined(animeId: String, text: String) = dataStore.edit { it[key(animeId)] = "$DECLINED:${hashOf(text)}" }

    suspend fun clear(animeId: String) = dataStore.edit { it.remove(key(animeId)) }

    companion object {
        private const val SHARED = "shared"
        private const val DECLINED = "declined"

        private fun key(animeId: String) = stringPreferencesKey("review_share_$animeId")

        /** Короткий отпечаток текста: нужен только чтобы заметить, что комментарий с тех пор поменяли. */
        fun hashOf(text: String): String = Integer.toHexString(text.trim().hashCode())

        internal fun decode(raw: String?): ReviewShareState = when {
            raw == null -> ReviewShareState.None
            raw == SHARED -> ReviewShareState.Shared
            raw.startsWith("$DECLINED:") -> ReviewShareState.Declined(raw.substringAfter(':'))
            else -> ReviewShareState.None
        }
    }
}

/**
 * Отзывы тайтла: чтение страницы, публикация, снятие. Публикует только вошедший в аккаунт (гость токена не имеет), а тайтл должен быть
 * привязан к каталогу Vetro (`vetro_link`): отзывы живут под Vetro id, одним для AniList, MAL, TMDB и IMDb.
 *
 * @param accountToken access-токен Supabase или null, если пользователь не вошёл (или гость).
 */
class ReviewsService(
    private val api: ReviewsApi,
    private val links: VetroLinks,
    private val store: ReviewShareStore,
    private val accountToken: suspend () -> String?,
) {
    /** Vetro id тайтла коллекции или null, если каталог его ещё не нашёл. */
    suspend fun vetroIdOf(animeId: String): String? = links.all().firstOrNull { it.animeId == animeId }?.vetroId

    suspend fun canPublish(): Boolean = accountToken() != null

    suspend fun stateOf(animeId: String): ReviewShareState = store.get(animeId)

    suspend fun page(vetroId: String, lang: String, cursor: String? = null): Result<ReviewPage> = api.list(vetroId, lang, cursor)

    /** Спрашивать ли согласие на публикацию [text]: ещё не спрашивали, или отказ был про другой текст. */
    fun shouldOffer(state: ReviewShareState, text: String): Boolean = shouldOfferReview(state, text)

    /** Публикует или обновляет отзыв. Успех запоминается: дальше правки комментария уходят без вопроса. */
    suspend fun publish(animeId: String, draft: ReviewDraft): PublishOutcome {
        val token = accountToken() ?: return PublishOutcome.AccountRequired
        val outcome = api.publish(token, draft)
        if (outcome is PublishOutcome.Published || outcome is PublishOutcome.Pending) store.markShared(animeId)
        return outcome
    }

    suspend fun decline(animeId: String, text: String) = store.markDeclined(animeId, text)

    /**
     * Снимает опубликованный отзыв после удаления комментария. Если сервер недоступен, пометка остаётся: следующая публикация заменит отзыв,
     * а пока он виден — это лучше, чем потерять связь с ним.
     */
    suspend fun retract(animeId: String, vetroId: String): Boolean {
        if (store.get(animeId) != ReviewShareState.Shared) {
            store.clear(animeId)
            return true
        }
        val token = accountToken() ?: return false
        val gone = api.delete(token, vetroId)
        if (gone) store.clear(animeId)
        return gone
    }
}

/** Правило вопроса «поделиться?»: спрашиваем один раз на текст; отказ про прежний текст не повторяется, опубликованный отзыв обновляется молча. */
internal fun shouldOfferReview(state: ReviewShareState, text: String): Boolean = when (state) {
    ReviewShareState.None -> true
    ReviewShareState.Shared -> false
    is ReviewShareState.Declined -> state.textHash != ReviewShareStore.hashOf(text)
}
