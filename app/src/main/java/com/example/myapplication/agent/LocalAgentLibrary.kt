package com.example.myapplication.agent

import com.example.myapplication.audiobooks.catalog.BookCatalogApi
import com.example.myapplication.audiobooks.data.AudiobookRepository
import com.example.myapplication.audiobooks.data.BookSearchAdder
import com.example.myapplication.audiobooks.data.LibraryBook
import com.example.myapplication.data.local.AnimeLocalDataSource
import com.example.myapplication.data.local.SecretFolderStore
import com.example.myapplication.data.local.WebLinksStore
import com.example.myapplication.data.models.Anime
import com.example.myapplication.data.models.MediaType
import com.example.myapplication.data.models.WatchStatus
import com.example.myapplication.data.models.effectiveWatchStatus
import com.example.myapplication.data.repository.AnimeRepository
import com.example.myapplication.domain.search.AddFromApiUseCase
import com.example.myapplication.domain.search.isDuplicate
import com.example.myapplication.domain.status.AutoWatchStatusResolver
import com.example.myapplication.manga.data.MangaReadingStore
import com.example.myapplication.manga.data.MangaBindingStore
import com.example.myapplication.media.progress.EpisodePlaybackStore
import com.example.myapplication.media.progress.EpisodeRatingStore
import com.example.myapplication.media.progress.TitleTrackingStore
import com.example.myapplication.mediacatalog.CloudMediaSearch
import com.example.myapplication.network.AppLanguage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class LocalAgentLibrary(
    private val repository: AnimeRepository,
    private val db: AnimeLocalDataSource,
    private val secret: SecretFolderStore,
    private val mediaCatalog: CloudMediaSearch,
    private val bookCatalog: BookCatalogApi,
    private val books: AudiobookRepository,
    private val addBook: BookSearchAdder,
    private val addMedia: AddFromApiUseCase,
    private val statuses: AutoWatchStatusResolver,
    private val playback: EpisodePlaybackStore,
    private val reading: MangaReadingStore,
    private val mangaBindings: MangaBindingStore,
    private val episodeRatings: EpisodeRatingStore,
    private val tracking: TitleTrackingStore,
    private val web: WebLinksStore,
    private val player: AgentSubtitleCheck,
    private val images: com.example.myapplication.data.repository.ImageStorageRepository,
    private val notifier: com.example.myapplication.notifications.AnimeNotifier,
    private val seasons: com.example.myapplication.data.local.SeasonEpisodesStore,
    private val sections: com.example.myapplication.data.local.ContentSections,
) : AgentLibrary {
    override suspend fun snapshot(): List<AgentEntry> = withContext(Dispatchers.IO) {
        val hidden = hiddenIds()
        // Выключенные в настройках разделы чат не видит так же, как остальное приложение.
        val collection = repository.getAllAnimeSnapshot()
            .filter { it.id !in hidden && sections.isEnabled(it.mediaType) }
            .sortedByDescending { it.dateAdded }
        val ids = collection.map { it.id }
        val auto = statuses.statusSnapshot()
        val watched = playback.snapshotAll(ids)
        val read = reading.snapshotAll(collection.filter { it.mediaType == MediaType.MANGA }.map { it.id })
        val tracked = tracking.observeTitles(ids).first()
        collection.map { item ->
            val count = if (item.mediaType == MediaType.MANGA) read[item.id].orEmpty().count { it.value.read }
            else watched[item.id].orEmpty().count { it.value.watched }
            item.toEntry(auto[item.id], count, tracked[item.id]?.rating(item.rating) ?: item.rating)
        } + books.library().first()
            .filter { it.workId.value !in hidden && com.example.myapplication.data.local.ContentSection.BOOKS in sections.enabled.value }
            .map { it.toEntry() }
    }

    override suspend fun item(id: String): AgentEntry? = withContext(Dispatchers.IO) {
        if (id in hiddenIds()) return@withContext null
        val item = repository.getAnimeById(id)
            ?: return@withContext books.library().first().firstOrNull { it.workId.value == id }?.toEntry()
        val count = if (item.mediaType == MediaType.MANGA) reading.progressFlow(id).first().count { it.value.read }
        else playback.progressFlow(id).first().count { it.value.watched }
        val auto = if (item.watchStatus == null) statuses.statusSnapshot()[id] else null
        item.toEntry(auto, count, tracking.observe(id).first().rating(item.rating))
    }

    override suspend fun catalogItem(id: String, language: String): AgentCatalogItem? {
        if (id.all(Char::isDigit)) {
            val book = bookCatalog.byVetroId(id) ?: return null
            val english = language != "ru"
            return AgentCatalogItem(book.title(english), canSetStatus = false) {
                if (addBook.addCatalogEntry(book, english)) field("vetro_id", id) else toolError("add_failed")
            }
        }
        val media = mediaCatalog.byVetroId(id, language(language)) ?: return null
        return AgentCatalogItem(media.title, canSetStatus = true) { status ->
            addMedia(media, status).getOrThrow()
            buildJsonObject {
                put("vetro_id", id)
                // Duplicate detection sees the secret folder, so report the same outcome for add and skip.
                put("outcome", "saved_if_missing")
            }
        }
    }

    override suspend fun links(id: String, language: String): JsonObject {
        web.ensureLoaded()
        if (withContext(Dispatchers.IO) { id in hiddenIds() }) return toolError("not_found")
        return buildJsonObject {
            put("links", JsonArray(web.linksFor(id, language(language)).filter { it.url.length <= 500 }.take(20).map { link ->
                buildJsonObject { put("site", link.siteKey); put("url", link.url) }
            }))
        }
    }

    override suspend fun subtitleSync(): JsonObject = player.check()

    override suspend fun setStatus(id: String, status: WatchStatus): JsonObject = withContext(Dispatchers.IO) {
        if (!visibleAnime(id)) return@withContext toolError("not_found")
        db.setWatchStatus(id, status)
        buildJsonObject { put("id", id); put("watch_status", status.name.lowercase()) }
    }

    override suspend fun setRating(id: String, rating: Float): JsonObject = withContext(Dispatchers.IO) {
        if (!visibleAnime(id)) return@withContext toolError("not_found")
        db.setCollectionRating(id, rating)
        tracking.setManualRating(id, false)
        buildJsonObject { put("id", id); put("rating", rating) }
    }

    override suspend fun merge(keep: AgentEntry, drop: List<AgentEntry>): JsonObject = withContext(Dispatchers.IO) {
        val expected = keep.anime ?: return@withContext toolError("not_found")
        val duplicates = drop.map { it.anime ?: return@withContext toolError("not_found") }
        val ids = listOf(keep.id) + drop.map { it.id }
        val hidden = hiddenIds()
        val current = repository.getAnimeById(keep.id)
        if (current == null || current.title != expected.title || ids.any { it in hidden } || duplicates.any { old ->
                repository.getAnimeById(old.id)?.let { it.title == old.title && isDuplicate(current, it) } != true
            }
        ) return@withContext toolError("collection_changed")
        // Preserve progress before deleting any rows. A partial merge can copy progress without losing its source.
        val dropIds = ids.drop(1)
        if (expected.mediaType == MediaType.MANGA) {
            val withProgress = reading.snapshotAll(ids).keys
            if (!mangaBindings.keepBindingOnMerge(keep.id, dropIds, withProgress)) {
                return@withContext toolError("manga_source_conflict")
            }
            reading.mergeTitleProgress(keep.id, dropIds)
        } else {
            playback.mergeTitleProgress(keep.id, dropIds)
            val ratings = episodeRatings.snapshotAll(dropIds)
            for (id in dropIds) {
                val incoming = ratings[id].orEmpty()
                if (incoming.isNotEmpty()) episodeRatings.mergeRemote(mapOf(keep.id to incoming))
            }
        }
        if (ids.any { it in hiddenIds() } || !db.mergeCollectionDuplicates(expected, duplicates)) {
            return@withContext toolError("collection_changed")
        }
        buildJsonObject {
            put("keep_id", keep.id)
            put("removed", drop.size)
        }
    }

    override suspend fun delete(entries: List<AgentEntry>): JsonObject = withContext(Dispatchers.IO) {
        val hidden = hiddenIds()
        // Сверяем с тем, что видел пользователь на карточке подтверждения: запись могли переименовать или спрятать.
        val current = entries.map { entry ->
            val now = repository.getAnimeById(entry.id)
            if (now == null || entry.id in hidden || now.title != entry.anime?.title) return@withContext toolError("collection_changed")
            now
        }
        for (anime in current) {
            anime.imageFileName?.let { images.deleteImage(it) }
            db.deleteAnime(anime.id)
            // Иначе остаются плашка и системный пуш, ведущие на пустую страницу.
            db.removeUpdate(anime.id)
            notifier.cancelAllUpdateNotifications(listOf(anime.id))
            seasons.remove(anime.id)
        }
        buildJsonObject { put("removed", current.size) }
    }

    override suspend fun cover(id: String): Any? = withContext(Dispatchers.IO) {
        if (id in hiddenIds()) return@withContext null
        val name = repository.getAnimeById(id)?.imageFileName ?: return@withContext null
        images.getImageFilePath(name)?.let(::File) ?: name.takeIf { it.startsWith("http") }
    }

    private suspend fun hiddenIds() = secret.ids.first() + db.nonPublicCollectionIds()
    private suspend fun visibleAnime(id: String) = id !in hiddenIds() && repository.getAnimeById(id) != null

    private suspend fun LibraryBook.toEntry(): AgentEntry {
        val progress = narrationId?.let { books.progress(it) }
        return AgentEntry(workId.value, listOf(title), "book", when {
            progress?.finished == true -> "completed"
            (progress?.globalMs ?: 0) > 0 -> "watching"
            else -> "planned"
        }, null, if (progress?.finished == true) 1 else 0, 1)
    }

    private fun Anime.toEntry(auto: WatchStatus?, completed: Int, score: Float): AgentEntry = AgentEntry(
        id = id,
        titles = listOfNotNull(title, titleEn, titleRu).distinct(),
        type = when (mediaType) {
            MediaType.ANIME -> "anime"
            MediaType.MOVIE -> "movie"
            MediaType.SERIES -> "tv"
            MediaType.MANGA -> "manga"
            MediaType.GAME -> "game"
        },
        status = when (val status = effectiveWatchStatus(auto)) {
            WatchStatus.REWATCHING -> "watching"
            else -> status.name.lowercase()
        },
        rating = score.takeIf { it > 0 },
        completed = completed,
        total = episodes.takeIf { it > 0 },
        anime = this,
    )
}

private fun field(key: String, value: String) = buildJsonObject { put(key, value) }
private fun language(code: String) = if (code == "ru") AppLanguage.RU else AppLanguage.EN
