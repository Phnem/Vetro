package com.example.myapplication.ui.home

import com.example.myapplication.data.local.mediaTypes
import com.example.myapplication.data.local.allows
import com.example.myapplication.data.local.ContentSection
import com.example.myapplication.utils.runSuspendCatching
import com.example.myapplication.domain.search.isInCollection
import com.example.myapplication.network.listKey
import com.example.myapplication.domain.BackgroundSchedule
import kotlinx.coroutines.flow.collectLatest
import com.example.myapplication.data.local.AppLanguagePrefs
import android.app.NotificationManager
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.myapplication.data.local.AnimeLocalDataSource
import com.example.myapplication.data.local.DevPreferencesKeys
import com.example.myapplication.data.models.Anime
import com.example.myapplication.data.models.AnimeUpdate
import com.example.myapplication.data.repository.AnimeRepository
import com.example.myapplication.data.repository.ImageStorageRepository
import com.example.myapplication.domain.normalizeForSearch
import com.example.myapplication.domain.search.AddFromApiUseCase
import com.example.myapplication.domain.stats.ResolveStatsFooterPhraseUseCase
import com.example.myapplication.updates.EpisodeUpdateCheckCoordinator
import com.example.myapplication.network.ApiSearchResult
import com.example.myapplication.network.AppContentType
import com.example.myapplication.network.AppLanguage
import com.example.myapplication.microml.MicroKind
import com.example.myapplication.microml.MicroMlEngine
import com.example.myapplication.microml.MicroRecord
import com.example.myapplication.micromlintegration.MicroMlBridge
import com.example.myapplication.data.models.LibraryFilter
import com.example.myapplication.data.models.WatchStatus
import com.example.myapplication.data.models.effectiveWatchStatus
import com.example.myapplication.data.models.SortOption
import com.example.myapplication.notifications.AnimeNotifier
import com.example.myapplication.data.local.SecretFolderStore
import com.example.myapplication.notifications.animeUpdateNotificationId
import com.example.myapplication.SyncReport
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import com.example.myapplication.domain.seasons.isAiringNow
import com.example.myapplication.domain.seasons.ongoingSeason
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import java.util.Locale
import java.util.concurrent.TimeUnit
import androidx.work.*
import com.example.myapplication.worker.AnimeUpdateWorker

private val KEY_CONTENT_TYPE = stringPreferencesKey("contentType")

/** `categoryType` найденной аудиокниги: у книг свой раздел и своё хранилище, не коллекция тайтлов. */
internal const val BOOK_CATEGORY = "BOOK"

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val repository: AnimeRepository,
    private val localDataSource: AnimeLocalDataSource,
    private val notifier: AnimeNotifier,
    private val imageStorage: ImageStorageRepository,
    private val settingsDataStore: DataStore<Preferences>,
    private val addFromApiUseCase: AddFromApiUseCase,
    private val statsFooterPhraseUseCase: ResolveStatsFooterPhraseUseCase,
    private val episodeUpdateCheckCoordinator: EpisodeUpdateCheckCoordinator,
    private val webLinksStore: com.example.myapplication.data.local.WebLinksStore,
    private val seasonEpisodesStore: com.example.myapplication.data.local.SeasonEpisodesStore,
    private val seriesSeasonsStore: com.example.myapplication.data.local.SeriesSeasonsStore,
    private val episodePlaybackStore: com.example.myapplication.media.progress.EpisodePlaybackStore,
    private val mangaBindingStore: com.example.myapplication.manga.data.MangaBindingStore,
    private val mangaChapterCacheStore: com.example.myapplication.manga.data.MangaChapterCacheStore,
    private val mangaReadingStore: com.example.myapplication.manga.data.MangaReadingStore,
    private val autoWatchStatus: com.example.myapplication.domain.status.AutoWatchStatusResolver,
    private val titleTrackingStore: com.example.myapplication.media.progress.TitleTrackingStore,
    private val mangaTranslateSettings: com.example.myapplication.manga.translate.MangaTranslateSettings? = null,
    /** null — раздел аудиокниг выключен в сборке, вкладки «Книги» в поиске нет. */
    private val bookSearch: com.example.myapplication.audiobooks.data.BookSearchAdder? = null,
    private val microMl: MicroMlEngine? = null,
    /** Облачный каталог аниме, фильмов и сериалов: ищет только в базе выбранного направления; null — как раньше, только прежние источники. */
    private val cloudMedia: com.example.myapplication.mediacatalog.CloudMediaSearch? = null,
    private val gameCatalog: com.example.myapplication.mediacatalog.GameCatalog? = null,
    contentSections: com.example.myapplication.data.local.ContentSections? = null,
) : ViewModel() {

    /** Включённые разделы: всё, что вне их, на главной не показывается. */
    val sections: StateFlow<Set<ContentSection>> =
        contentSections?.enabled ?: MutableStateFlow(ContentSection.entries.toSet())

    /** Найденные прямые ссылки по одобренным сайтам (animeId → запись). Реактивно для карточек. */
    val webLinks: StateFlow<Map<String, com.example.myapplication.domain.enrichment.weblinks.WebLinksEntry>> =
        webLinksStore.flow
    init { viewModelScope.launch { webLinksStore.ensureLoaded() } }

    /**
     * Самая дальняя серия, до которой пользователь дошёл (animeId → сезон и серия в нём).
     * Карточка показывает прогресс внутри сезона («S3 · 6 / 12 ep.»), а не сквозной счёт по
     * франшизе, поэтому числитель берётся как есть, без пересчёта через расклад.
     */
    /**
     * Вся коллекция пуста (без учёта поиска, фильтров и папок): пустая лента тогда — первый запуск,
     * и маскот здоровается, а не показывает пустую коробку. null — ещё не загрузилось.
     */
    val collectionEmpty: StateFlow<Boolean?> =
        localDataSource.observeAllAnime()
            .map { list -> list.isEmpty() }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Сводка для шапки нового дизайна: вся видимая коллекция, без поиска и фильтров ленты. */
    val collectionSummary: StateFlow<CollectionSummary> by lazy {
        combine(localDataSource.observeAllAnime(), secretIds, sections, airingProgress) { all, hidden, enabled, airing ->
            val visible = all.filter { it.id !in hidden && enabled.allows(it.mediaType) }
            CollectionSummary(
                counts = visible.groupingBy { it.mediaType }.eachCount(),
                airing = visible.count { airing[it.id]?.isAiringNow() == true },
            )
        }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CollectionSummary())
    }

    /** Пути обложек для плашек обновлений: раньше это был запрос в базу прямо из композиции. */
    val coverPaths: StateFlow<Map<String, String>> = localDataSource.observeAllAnime()
        .map { list ->
            list.mapNotNull { anime -> anime.imageFileName?.let(imageStorage::getImageFilePath)?.let { anime.id to it } }.toMap()
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val watchedMarks: StateFlow<Map<String, com.example.myapplication.media.progress.PlaybackEpisodeKey>> =
        localDataSource.observeAllAnime()
            .map { list -> list.map { anime -> anime.id } }
            .distinctUntilChanged()
            // Только ДОСМОТРЕННЫЕ серии — как «Просмотрено» в меню серий. Раньше карточка считала и
            // серию, отыгранную дольше минуты, и «2 из 12» расходилось с отметками в списке серий.
            .flatMapLatest { ids -> episodePlaybackStore.furthestEpisodeFlow(ids, completedOnly = true) }
            .map { furthest -> furthest.filterValues { it.episode > 0 } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /**
     * Разложение тайтлов по сезонам (animeId → расклад): аниме — по графу франшизы AniList
     * ([com.example.myapplication.data.local.SeasonEpisodesStore]), сериалы — по TMDB
     * ([com.example.myapplication.data.local.SeriesSeasonsStore]). Ключи не пересекаются: у каждого
     * тайтла ровно один тип.
     */
    val seasonLayouts: StateFlow<Map<String, com.example.myapplication.domain.seasons.SeasonEpisodesEntry>> =
        combine(seasonEpisodesStore.flow, seriesSeasonsStore.flow) { anime, series -> series + anime }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    init {
        viewModelScope.launch { seasonEpisodesStore.ensureLoaded() }
        viewModelScope.launch { seriesSeasonsStore.ensureLoaded() }
    }

    /**
     * Прогресс чтения манги (animeId → сводка) — то же место на карточке, что прогресс серий у
     * аниме, только считается по главам.
     *
     * Считаем только по тайтлам с подтверждённой привязкой к источнику: без неё нет и оглавления,
     * а значит нет знаменателя. Оглавление берётся из файлового кэша — своей проверки новых глав
     * по сети у манги нет (см. `.scratch/vetro-todo/issues/11-manga-chapter-refresh.md`), поэтому
     * список обновляется в момент, когда пользователь открывает вкладку «Главы».
     */
    val mangaReading: StateFlow<Map<String, com.example.myapplication.manga.domain.MangaReadingSummary>> =
        mangaBindingStore.flow
            .flatMapLatest { bindings ->
                if (bindings.isEmpty()) {
                    flowOf(emptyMap())
                } else {
                    combine(
                        mangaReadingStore.progressFlow(bindings.keys.toList()),
                        mangaChapterCacheStore.flow,
                        mangaTranslateSettings?.active ?: flowOf(false),
                    ) { progressByTitle, chapterCache, autoTranslate ->
                        bindings.mapValues { (animeId, binding) ->
                            val cached = chapterCache[
                                mangaChapterCacheStore.entryKey(binding.sourceId, binding.mangaKey)
                            ]
                            com.example.myapplication.manga.domain.summarizeMangaReading(
                                // Тот же список, что во вкладке "Главы": с автопереводом к главам языка
                                // добавляются оригиналы, которых на нём ещё нет.
                                chapters = com.example.myapplication.manga.translate.ChapterTranslationPlan.chapters(
                                    chapters = cached?.chapters.orEmpty(),
                                    preferredLanguage = binding.preferredLanguage,
                                    autoTranslate = autoTranslate,
                                ),
                                progress = progressByTitle[animeId].orEmpty(),
                            )
                        }.filterValues { it.hasProgress }
                    }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    init {
        viewModelScope.launch {
            mangaBindingStore.ensureLoaded()
            mangaChapterCacheStore.ensureLoaded()
        }
    }

    /**
     * Выходящие сейчас сезоны (animeId → прогресс) — карточки «в процессе».
     *
     * Аниме — снимок проверки серий (таблица airing_progress). У сериалов своего снимка нет: их
     * выходящий сезон — последний сезон TMDB-расклада, у которого вышли ещё не все серии.
     */
    val airingProgress: StateFlow<Map<String, com.example.myapplication.data.models.AiringProgress>> =
        combine(localDataSource.observeAiringProgress(), seriesSeasonsStore.flow) { anime, series ->
            seriesAiring(series) + anime
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private fun seriesAiring(
        series: Map<String, com.example.myapplication.domain.seasons.SeasonEpisodesEntry>,
    ): Map<String, com.example.myapplication.data.models.AiringProgress> =
        series.mapNotNull { (animeId, entry) ->
            val season = entry.ongoingSeason() ?: return@mapNotNull null
            animeId to com.example.myapplication.data.models.AiringProgress(
                animeId = animeId,
                seasonNumber = season.seasonNumber,
                airedEpisodes = season.episodes,
                totalEpisodes = season.totalEpisodes,
                updatedAt = entry.resolvedAt,
            )
        }.toMap()

    /**
     * Кто «выходит сейчас» для ПОРЯДКА списка — снимок на сессию, а не живой поток.
     *
     * Живой поток переставлял карточки прямо под пальцем: сначала список приходил без этой группы
     * (снимок ещё не прочитан), потом проверка серий при входе переписывала снимок, и несколько
     * секунд карточки прыгали. Теперь порядок берётся из сохранённого снимка один раз, когда оба
     * источника загружены (до этого список не показывается), а обновляется только по явному
     * «потянуть, чтобы обновить» — и один раз, если снимка ещё не было вовсе (первый запуск).
     * Полоски выхода и подписи на карточках при этом живые: они читают [airingProgress].
     *
     * Между полными пересборками набор только РАСТЁТ: тайтл, у которого в этой сессии вышла
     * серия (непрочитанное уведомление) или начался сезон, поднимается наверх сразу — это
     * событие, а не дрожание. Выпадают из группы тайтлы только на pull-to-refresh, чтобы
     * смахнутое уведомление не роняло карточку вниз под пальцем.
     */
    private val airingOrder = MutableStateFlow<Set<String>?>(null)

    private suspend fun airingNowIds(): Set<String> {
        seriesSeasonsStore.ensureLoaded()
        val anime = localDataSource.observeAiringProgress().first()
        val airing = (seriesAiring(seriesSeasonsStore.flow.value) + anime).filterValues { it.isAiringNow() }.keys
        val unread = withContext(Dispatchers.IO) { localDataSource.getUpdates() }.map { it.animeId }
        return airing + unread
    }

    /** Дополнить порядок новыми «актуальными», не выкидывая прежних (см. [airingOrder]). */
    private fun growAiringOrder(ids: Set<String>) {
        airingOrder.update { current -> if (current == null || current.containsAll(ids)) current else current + ids }
    }

    init {
        viewModelScope.launch {
            airingOrder.value = runSuspendCatching { airingNowIds() }.getOrElse { emptySet() }
            // Новые серии, найденные уже в этой сессии (проверка при входе, фоновый воркер).
            localDataSource.observeUpdates().collect { list ->
                growAiringOrder(list.mapTo(HashSet()) { it.animeId })
            }
        }
    }

    private var apiSearchJob: Job? = null
    private var pullToRefreshJob: Job? = null
    private var updateCheckJob: Job? = null

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val settingsContentType: StateFlow<AppContentType> = settingsDataStore.data
        .map { prefs ->
            runCatching { AppContentType.valueOf(prefs[KEY_CONTENT_TYPE] ?: "ANIME") }
                .getOrElse { AppContentType.ANIME }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppContentType.ANIME)

    /** Language from DataStore — use this in UI instead of a separate SettingsViewModel (avoids duplicate VM scope). */
    val uiLanguage: StateFlow<AppLanguage> = settingsDataStore.data
        .map { prefs ->
            AppLanguagePrefs.from(prefs)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppLanguage.EN)

    val experimentalGrid: StateFlow<Boolean> = settingsDataStore.data
        .map { it[DevPreferencesKeys.EXPERIMENTAL_GRID] ?: true }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val syncReport = MutableStateFlow(com.example.myapplication.SyncReport())

    /**
     * Что нужно, чтобы отфильтровать список по статусу: фильтр и статусы «по умолчанию». Без выбранных
     * статусов прогресс не считается вовсе; пока он не посчитан, прежний список остаётся как есть.
     */
    private class StatusGate(val statuses: Set<WatchStatus>, val auto: Map<String, WatchStatus>)

    private val statusGate = _uiState
        .map { it.libraryFilter.statuses }
        .distinctUntilChanged()
        .flatMapLatest { statuses ->
            if (statuses.isEmpty()) {
                flowOf(StatusGate(statuses, emptyMap()))
            } else {
                autoWatchStatus.statuses.filterNotNull().map { StatusGate(statuses, it) }
            }
        }

    /** Тайтлы секретной папки: из ленты, статистики и стопки новых серий их не видно. */
    private val secretIds = SecretFolderStore(settingsDataStore).ids

    /** Тайтлы с выключенными уведомлениями: их новые серии не попадают в стопку и центр. */
    private val mutedTitles = com.example.myapplication.data.local.MutedTitlesStore(settingsDataStore)

    val animeListFlow: StateFlow<kotlinx.collections.immutable.ImmutableList<Anime>> = repository.observeAnimeList(
        searchQuery = _uiState.map { it.searchQuery },
        sortOption = _uiState.map { it.sortOption },
        sortAscending = _uiState.map { it.sortAscending },
        filterTags = _uiState.map { it.filterTags },
        mediaTypeFilter = _uiState.map { it.libraryMediaTypeFilter },
        libraryFilter = _uiState.map { it.libraryFilter },
    ).combine(statusGate) { list, gate ->
        if (gate.statuses.isEmpty()) {
            list
        } else {
            list.filter { anime -> anime.effectiveWatchStatus(gate.auto[anime.id]) in gate.statuses }
        }
    }.combine(secretIds) { list, hidden ->
        if (hidden.isEmpty()) list else list.filterNot { it.id in hidden }
    }.combine(sections) { list, enabled ->
        list.filter { enabled.allows(it.mediaType) }
    }.combine(airingOrder.filterNotNull()) { list, airing ->
        // Порядок групп: избранное → выходящие сейчас → остальное. Сортировка стабильна, так что
        // внутри групп сохраняется выбранная пользователем сортировка; избранное репозиторий уже
        // поднял наверх, здесь достаточно не сломать это и поднять выходящие под ним.
        if (airing.isEmpty()) list
        else list.sortedWith(
            // Внутри избранного порядок пользователя не трогаем: выходящие поднимаются только под ним.
            compareByDescending<Anime> { it.isFavorite }.thenByDescending { !it.isFavorite && it.id in airing }
        )
    }.flowOn(Dispatchers.Default)
     .map { it.toImmutableList() }
     .onEach { if (!_uiState.value.isListLoaded) _uiState.update { s -> s.copy(isListLoaded = true) } }
     .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = persistentListOf()
    )

    // Пути к обложкам резолвятся здесь, на IO, как только пришёл список: карточка берёт путь из
    // композиции, и без прогрева первый показ каждой обложки ходил бы по файловой системе на
    // главном потоке (stat'ы, а для вложений — listFiles()). Репозиторий пути запоминает.
    init {
        viewModelScope.launch(Dispatchers.IO) {
            animeListFlow.collectLatest { list ->
                list.forEach { anime -> anime.imageFileName?.let(imageStorage::getImageFilePath) }
            }
        }
    }

    val apiSearchWithStatus: StateFlow<kotlinx.collections.immutable.ImmutableList<ApiSearchUiModel>> = combine(
        _uiState.map { it.apiSearchResults }.distinctUntilChanged(),
        _uiState.map { it.optimisticallyAddedKeys }.distinctUntilChanged(),
        // Вся коллекция, а не лента: у ленты свои поиск и фильтры, и из-за них добавленный тайтл мог пропасть.
        localDataSource.observeAllAnime(null),
        bookSearch?.libraryTitles ?: flowOf(emptySet()),
    ) { apiResults, optimisticKeys, localList, bookTitles ->
        apiResults.map { result ->
            val inDb = if (result.categoryType == BOOK_CATEGORY) {
                bookSearch?.key(result.title) in bookTitles
            } else {
                result.isInCollection(localList)
            }
            ApiSearchUiModel(
                result = result,
                // Оптимистичный ключ ИЛИ факт в БД: кнопка обязана переключиться сразу по нажатию,
                // не дожидаясь скачивания постера, иначе она откатывается и пользователь дожимает.
                isAdded = searchResultKey(result) in optimisticKeys || inDb
            )
        }.toImmutableList()
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), persistentListOf())

    private var hasCheckedForUpdatesThisSession = false

    init {
        // Раздел выключили: фильтр и вкладка поиска не должны остаться на том, чего больше не выбрать.
        viewModelScope.launch {
            sections.collect { leaveDisabled(it) }
        }
        viewModelScope.launch {
            // Стопка, центр и счётчик колокольчика берут записи отсюда: у тайтлов с выключенными
            // уведомлениями (колокольчик на Details) они не показываются, даже если запись уже лежала в ленте.
            val switchedOff = combine(localDataSource.observeAllAnime(), sections) { list, enabled ->
                list.filterNot { enabled.allows(it.mediaType) }.mapTo(HashSet()) { it.id }
            }
            combine(localDataSource.observeUpdates(), secretIds, mutedTitles.ids, switchedOff) { list, hidden, muted, off ->
                list.filterNot { it.animeId in hidden || it.animeId in muted || it.animeId in off }
            }.collect { list ->
                _uiState.update { it.copy(updates = list.toImmutableList()) }
            }
        }
        viewModelScope.launch {
            checkForUpdates()
        }
        viewModelScope.launch(Dispatchers.IO) {
            runSuspendCatching { statsFooterPhraseUseCase.warmCatalog() }
        }
    }

    fun refreshList() {
        if (pullToRefreshJob?.isActive == true) return
        pullToRefreshJob = viewModelScope.launch {
            _isRefreshing.value = true
            try {
                checkForUpdates(force = true)?.join()
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    fun scheduleBackgroundWork(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val updateRequest = PeriodicWorkRequestBuilder<AnimeUpdateWorker>(
            BackgroundSchedule.EPISODE_CHECK_HOURS, TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "AnimeUpdateWork",
            ExistingPeriodicWorkPolicy.KEEP,
            updateRequest
        )
        // Выходящие сейчас и избранные — отдельной частой проверкой: общий проход раз в несколько
        // часов (а Doze растягивает его ещё) слишком медленный, чтобы пуш о серии приходил сразу.
        val watchlistRequest = PeriodicWorkRequestBuilder<AnimeUpdateWorker>(
            BackgroundSchedule.WATCHLIST_CHECK_HOURS, TimeUnit.HOURS
        )
            .setConstraints(constraints)
            .setInputData(workDataOf(AnimeUpdateWorker.KEY_WATCHLIST to true))
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            "AnimeWatchlistWork",
            ExistingPeriodicWorkPolicy.KEEP,
            watchlistRequest
        )
        // Серии по сезонам: разовый прогон прямо сейчас — периодик выше может
        // сработать только через часы, а данные нужны в Details сразу.
        com.example.myapplication.worker.SeasonEpisodesWorker.enqueueOnce(context)
    }

    fun updateSearchQuery(query: String) {
        _uiState.update {
            it.copy(
                searchQuery = query,
                apiSearchError = null,
                apiSearchResults = if (query.isBlank()) persistentListOf() else it.apiSearchResults
            )
        }
        apiSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(apiSearchLoading = false, apiSearchResults = persistentListOf()) }
            return
        }
        apiSearchJob = viewModelScope.launch {
            kotlinx.coroutines.delay(300)
            if (_uiState.value.searchQuery.trim() != trimmed) return@launch
            _uiState.update { it.copy(apiSearchLoading = true, apiSearchError = null) }
            if (_uiState.value.searchBooks && bookSearch != null) {
                val books = runSuspendCatching { bookSearch.search(trimmed) }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else emptyList() }
                if (_uiState.value.searchQuery.trim() != trimmed) return@launch
                val ru = uiLanguage.value == com.example.myapplication.network.AppLanguage.RU
                foundBooks = books.associateBy { "${it.ref.source.value}:${it.ref.key}" }
                val results = books.map { it.toSearchResult(ru) }.toImmutableList()
                _uiState.update {
                    it.copy(apiSearchResults = results, apiSearchLoading = false)
                }
                rerankFinishedSearch(trimmed, MicroKind.AUDIOBOOK, results)
                return@launch
            }
            val mediaType = _uiState.value.searchMediaTypeFilter
            if (mediaType == com.example.myapplication.data.models.MediaType.GAME) {
                // У игр один источник — каталог Vetro.
                val games = gameCatalog?.search(trimmed, uiLanguage.value).orEmpty()
                if (_uiState.value.searchQuery.trim() != trimmed) return@launch
                _uiState.update { it.copy(apiSearchResults = games.toImmutableList(), apiSearchLoading = false, apiSearchError = null) }
                return@launch
            }
            val contentType = when (mediaType) {
                com.example.myapplication.data.models.MediaType.ANIME -> AppContentType.ANIME
                com.example.myapplication.data.models.MediaType.MANGA -> AppContentType.MANGA
                com.example.myapplication.data.models.MediaType.MOVIE -> AppContentType.MOVIE
                com.example.myapplication.data.models.MediaType.SERIES -> AppContentType.SERIES
                com.example.myapplication.data.models.MediaType.GAME -> return@launch
            }
            val language = uiLanguage.value
            // Выдача приходит по мере ответа источников: первые результаты видны сразу, остальные
            // дописываются, индикатор гаснет с первой непустой выдачей.
            var gotResults = false
            try {
                // Облако первым: оно отвечает быстро и сразу по нужной базе (направление поиска = kind). Сбой — пусто, поиск идёт как раньше.
                val cloud = cloudMedia?.search(trimmed, contentType, language).orEmpty()
                if (_uiState.value.searchQuery.trim() != trimmed) return@launch
                if (cloud.isNotEmpty()) {
                    gotResults = true
                    _uiState.update { it.copy(apiSearchResults = cloud.toImmutableList(), apiSearchLoading = false, apiSearchError = null) }
                }
                repository.searchApiProgressive(trimmed, contentType, language).collect { results ->
                    if (_uiState.value.searchQuery.trim() != trimmed || results.isEmpty()) return@collect
                    gotResults = true
                    val merged = com.example.myapplication.mediacatalog.CloudMediaSearch.mergeCloudFirst(cloud, results)
                    _uiState.update {
                        it.copy(
                            apiSearchResults = merged.toImmutableList(),
                            apiSearchLoading = false,
                            apiSearchError = null,
                        )
                    }
                }
                if (_uiState.value.searchQuery.trim() == trimmed) {
                    _uiState.update {
                        it.copy(
                            apiSearchLoading = false,
                            apiSearchResults = if (gotResults) it.apiSearchResults else persistentListOf(),
                        )
                    }
                    val kind = when (contentType) {
                        AppContentType.ANIME -> MicroKind.ANIME
                        AppContentType.MANGA -> MicroKind.MANGA
                        AppContentType.MOVIE -> MicroKind.MOVIE
                        AppContentType.SERIES -> MicroKind.SERIES
                    }
                    if (gotResults) rerankFinishedSearch(trimmed, kind, _uiState.value.apiSearchResults)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (_uiState.value.searchQuery.trim() == trimmed) {
                    _uiState.update {
                        // Выдача прежнего запроса под сообщением об ошибке выглядела бы ответом на новый.
                        it.copy(apiSearchLoading = false, apiSearchError = e.message ?: "Search failed", apiSearchResults = persistentListOf())
                    }
                }
            }
        }
    }

    private suspend fun rerankFinishedSearch(query: String, kind: MicroKind, results: List<ApiSearchResult>) {
        val ranked = MicroMlBridge.rerank(microMl, MicroRecord(listOf(query), kind), results, { hit ->
            MicroRecord(listOfNotNull(hit.title, hit.titleEn, hit.titleRu, hit.altTitle, hit.originalTitle), kind, hit.seasonYear)
        })
        if (ranked === results) return
        _uiState.update { current ->
            if (current.searchQuery.trim() == query && current.apiSearchResults === results) {
                current.copy(apiSearchResults = ranked.toImmutableList())
            } else current
        }
    }

    /** Ключ результата поиска — тот же и для оптимистичного состояния, и для индикатора загрузки. */
    private fun searchResultKey(result: ApiSearchResult): String = result.listKey

    /** Найденные книги по ключу результата — чтобы «Добавить» открыло страницу книги у её источника. */
    private var foundBooks: Map<String, com.example.myapplication.audiobooks.domain.source.SourceBook> = emptyMap()

    private fun com.example.myapplication.audiobooks.domain.source.SourceBook.toSearchResult(ru: Boolean): ApiSearchResult {
        val hours = durationSec?.let { s -> if (s >= 3600) "${s / 3600} ${if (ru) "ч" else "h"}" else "${(s / 60).coerceAtLeast(1)} ${if (ru) "мин" else "min"}" }
        val byline = listOfNotNull(
            authors.joinToString(", ").takeIf { it.isNotBlank() },
            narrators.joinToString(", ").takeIf { it.isNotBlank() }?.let { (if (ru) "читает " else "read by ") + it },
            hours,
        ).joinToString(" · ")
        return ApiSearchResult(
            title = title, altTitle = byline.ifBlank { null }, posterUrl = coverUrl, episodes = 0, description = "",
            type = BOOK_CATEGORY, genres = genres, rating = null, source = BOOK_CATEGORY, categoryType = BOOK_CATEGORY,
            externalId = "${ref.source.value}:${ref.key}",
        )
    }

    private fun addBook(result: ApiSearchResult, key: String) {
        val book = foundBooks[result.externalId] ?: return
        val adder = bookSearch ?: return
        _uiState.update { it.copy(optimisticallyAddedKeys = it.optimisticallyAddedKeys.add(key), addingFromApiId = key) }
        viewModelScope.launch {
            val ok = runSuspendCatching { adder.add(book) }.getOrElse { if (it is kotlinx.coroutines.CancellationException) throw it else false }
            // Ключ нужен, только пока книга не видна в библиотеке: дальше правда — в самой библиотеке,
            // иначе после удаления кнопка осталась бы «Added».
            val confirmed = ok && kotlinx.coroutines.withTimeoutOrNull(3_000) {
                adder.libraryTitles.first { adder.key(book.title) in it }
            } != null
            _uiState.update {
                if (ok) it.copy(
                    addingFromApiId = null,
                    optimisticallyAddedKeys = if (confirmed) it.optimisticallyAddedKeys.remove(key) else it.optimisticallyAddedKeys,
                ) else it.copy(
                    addingFromApiId = null,
                    optimisticallyAddedKeys = it.optimisticallyAddedKeys.remove(key),
                    apiSearchError = if (uiLanguage.value == com.example.myapplication.network.AppLanguage.RU) "Источник не отдал книгу" else "The source didn't return this book",
                )
            }
        }
    }

    fun addFromApi(result: ApiSearchResult) {
        val key = searchResultKey(result)
        if (result.categoryType == BOOK_CATEGORY) {
            if (key !in _uiState.value.optimisticallyAddedKeys) addBook(result, key)
            return
        }

        // Второе нажатие по той же карточке игнорируется: без этого «добавляю» и «уже добавлено»
        // не спасают — два вызова успевают пройти проверку дубликата до того, как первый допишет
        // запись в БД.
        if (key in _uiState.value.optimisticallyAddedKeys) return

        // Кнопка переключается здесь, до какой-либо работы. Всё остальное — фоном.
        _uiState.update { it.copy(optimisticallyAddedKeys = it.optimisticallyAddedKeys.add(key)) }

        viewModelScope.launch {
            _uiState.update { it.copy(addingFromApiId = key) }
            addFromApiUseCase(result)
                .fold(
                    onSuccess = { outcome ->
                        com.example.myapplication.domain.search.reportUserAdded(result, outcome)
                        // И ADDED, и ALREADY_IN_COLLECTION — успех с точки зрения кнопки: тайтл в
                        // коллекции, галочка правдива. Откатывать её во втором случае значило бы
                        // предлагать пользователю добавить то, что уже добавлено.
                        _uiState.update { it.copy(addingFromApiId = null) }
                        // Ключ нужен, только пока запись не видна в БД; дальше кнопку ведёт сама
                        // коллекция — иначе после удаления тайтла остался бы «Added».
                        val confirmed = kotlinx.coroutines.withTimeoutOrNull(3_000) {
                            localDataSource.observeAllAnime(null).first { result.isInCollection(it) }
                        } != null
                        if (confirmed) _uiState.update { it.copy(optimisticallyAddedKeys = it.optimisticallyAddedKeys.remove(key)) }
                    },
                    onFailure = { e ->
                        e.printStackTrace()
                        // Молча оставить галочку нельзя — она соврала бы про сохранённый тайтл.
                        _uiState.update {
                            it.copy(
                                addingFromApiId = null,
                                optimisticallyAddedKeys = it.optimisticallyAddedKeys.remove(key),
                                apiSearchError = e.message ?: "Не удалось добавить тайтл",
                            )
                        }
                    }
                )
        }
    }

    /**
     * Применяет всё, что выбрано в шторке, одним обновлением состояния: сортировку, фильтры
     * и жанры. Раздельные вызовы дали бы промежуточный кадр списка с половиной условий.
     */
    fun applySortAndFilters(
        option: SortOption,
        isAscending: Boolean,
        filter: LibraryFilter,
        tags: List<String>,
        tagsCategory: String,
    ) {
        _uiState.update { current ->
            current.copy(
                sortOption = option,
                sortAscending = isAscending,
                libraryFilter = filter.normalized(),
                filterTags = tags.toImmutableList(),
                filterCategory = if (tags.isEmpty()) "" else tagsCategory,
            )
        }
    }

    fun toggleGenreFilter() {
        _uiState.update { it.copy(isGenreFilterVisible = !it.isGenreFilterVisible) }
    }

    fun setGenreFilterVisible(visible: Boolean) {
        _uiState.update { it.copy(isGenreFilterVisible = visible) }
    }

    fun updateFilterTags(tags: List<String>, category: String) {
        _uiState.update {
            it.copy(filterTags = tags.toImmutableList(), filterCategory = category)
        }
    }

    fun setLibraryMediaTypeFilter(filter: com.example.myapplication.data.models.MediaType?) {
        _uiState.update { it.copy(libraryMediaTypeFilter = filter) }
    }

    fun setSearchMediaTypeFilter(filter: com.example.myapplication.data.models.MediaType) {
        _uiState.update {
            if (!it.searchBooks && it.searchMediaTypeFilter == filter) return
            // Другой раздел поиска: прежняя выдача к нему не относится.
            it.copy(searchMediaTypeFilter = filter, searchBooks = false, apiSearchResults = persistentListOf(), apiSearchError = null)
        }
        updateSearchQuery(_uiState.value.searchQuery)
    }

    private fun leaveDisabled(enabled: Set<ContentSection>) {
        val state = _uiState.value
        val categoryOff = when (state.filterCategory) {
            "Anime" -> ContentSection.ANIME !in enabled && ContentSection.MANGA !in enabled
            "Movies" -> ContentSection.MOVIES !in enabled
            "Series" -> ContentSection.SERIES !in enabled
            "Games" -> ContentSection.GAMES !in enabled
            else -> false
        }
        val filterOff = state.libraryMediaTypeFilter?.let { !enabled.allows(it) } == true
        if (filterOff || categoryOff) {
            _uiState.update {
                it.copy(
                    libraryMediaTypeFilter = it.libraryMediaTypeFilter?.takeIf(enabled::allows),
                    filterTags = if (categoryOff) persistentListOf() else it.filterTags,
                    filterCategory = if (categoryOff) "" else it.filterCategory,
                )
            }
        }
        val booksOff = state.searchBooks && ContentSection.BOOKS !in enabled
        if (booksOff || (!state.searchBooks && !enabled.allows(state.searchMediaTypeFilter))) {
            val next = enabled.mediaTypes().firstOrNull() ?: return
            setSearchMediaTypeFilter(next)
        }
    }

    /** Вкладка «Книги» есть, только если раздел аудиокниг включён в сборке. */
    val canSearchBooks: Boolean get() = bookSearch != null && ContentSection.BOOKS in sections.value

    fun setSearchBooks() {
        if (bookSearch == null) return
        _uiState.update { it.copy(searchBooks = true, apiSearchResults = persistentListOf()) }
        updateSearchQuery(_uiState.value.searchQuery)
    }

    fun deleteAnime(id: String, onFailure: (() -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            runSuspendCatching {
                val anime = localDataSource.getAnimeById(id) ?: return@launch
                anime.imageFileName?.let { imageStorage.deleteImage(it) }
                localDataSource.deleteAnime(id)
                // Иначе остаются плашка и системный пуш, ведущие на пустую страницу.
                localDataSource.removeUpdate(id)
                notifier.cancelAllUpdateNotifications(listOf(id))
                seasonEpisodesStore.remove(id)
            }.onFailure { failure ->
                failure.printStackTrace()
                if (onFailure != null) withContext(Dispatchers.Main) { onFailure() }
            }
        }
    }

    fun toggleFavorite(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            runSuspendCatching {
                val anime = localDataSource.getAnimeById(id) ?: return@launch
                localDataSource.updateAnime(anime.copy(isFavorite = !anime.isFavorite))
            }.onFailure { it.printStackTrace() }
        }
    }

    /**
     * Оценка с карточки (окно со смайликом по тапу на рейтинг). [rating] — десятибалльная,
     * 0 снимает оценку. Остальные поля записи не трогаем: пишем ту же запись, что прочитали.
     */
    suspend fun usesEpisodeRating(id: String): Boolean =
        titleTrackingStore.observe(id).first().preferences.manualRating

    fun setRating(id: String, rating: Float) {
        viewModelScope.launch(Dispatchers.IO) {
            runSuspendCatching {
                if (usesEpisodeRating(id)) return@launch
                val anime = localDataSource.getAnimeById(id) ?: return@launch
                localDataSource.updateAnime(
                    anime.copy(rating = rating.coerceIn(0f, com.example.myapplication.data.models.RatingScale.MAX_DISPLAY))
                )
            }.onFailure { it.printStackTrace() }
        }
    }

    /**
     * Возвращает идущий проход, чтобы «потянуть и обновить» дождалось его. Явное обновление
     * заменяет фоновое: раньше оно молча отбрасывалось, пока шла стартовая проверка.
     */
    fun checkForUpdates(force: Boolean = false): Job? {
        if (!force && hasCheckedForUpdatesThisSession) return null
        if (updateCheckJob?.isActive == true) {
            if (!force) return updateCheckJob
            updateCheckJob?.cancel()
        }
        hasCheckedForUpdatesThisSession = true
        _uiState.update { it.copy(isCheckingUpdates = true) }
        updateCheckJob = viewModelScope.launch {
            try {
                val language = readLanguageFromSettings()
                episodeUpdateCheckCoordinator.detectAndStore(language, force = force)
                _uiState.update { it.copy(isCheckingUpdates = false) }
                // Полная пересборка порядка — только по явному обновлению или если его ещё не было;
                // иначе лишь дополняем тем, что проверка нашла выходящим сейчас.
                val fresh = runSuspendCatching { airingNowIds() }.getOrNull()
                if (force || airingOrder.value.isNullOrEmpty()) {
                    airingOrder.value = fresh ?: airingOrder.value.orEmpty()
                } else if (fresh != null) {
                    growAiringOrder(fresh)
                }
                // Приложение открыто → системные пуши не показываем: обновления живут
                // in-app стопкой сверху. Убираем из шторки всё, что мог оставить
                // фоновый воркер, чтобы уведомления не дублировали интерфейс.
                clearSystemUpdateNotifications()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                e.printStackTrace()
                _uiState.update { it.copy(isCheckingUpdates = false) }
            }
        }
        return updateCheckJob
    }

    /**
     * Снять из системной шторки все пуши обновлений серий. Вызывается при выходе
     * приложения на передний план (ON_START) и после проверки обновлений: пока
     * приложение открыто, обновления показываются in-app стопкой, а не в шторке.
     */
    fun clearSystemUpdateNotifications() {
        // Вызывается на каждом выходе на передний план — чтение из БД не на главном потоке.
        viewModelScope.launch(Dispatchers.IO) {
            notifier.cancelAllUpdateNotifications(localDataSource.getUpdates().map { it.animeId })
        }
    }

    private suspend fun readLanguageFromSettings(): AppLanguage = AppLanguagePrefs.current(settingsDataStore)

    /**
     * Смахнули (или открыли) карточку «вышла новая серия»: убираем плашку и её пуш из шторки,
     * а число серий запоминаем — иначе следующая проверка вернула бы то же уведомление.
     * Счётчик просмотренных серий записи не меняется.
     */
    fun dismissUpdate(update: AnimeUpdate, ctx: Context) {
        viewModelScope.launch {
            localDataSource.markUpdatesRead(listOf(update))
            cancelAnimeUpdateNotification(ctx, update.animeId)
        }
    }

    /** «Очистить всё» центра уведомлений: убрать все обновления и пометить их прочитанными. */
    fun markAllUpdatesRead(updates: List<AnimeUpdate>, ctx: Context) {
        if (updates.isEmpty()) return
        viewModelScope.launch {
            localDataSource.markUpdatesRead(updates)
            updates.forEach { cancelAnimeUpdateNotification(ctx, it.animeId) }
        }
    }

    private fun cancelAnimeUpdateNotification(ctx: Context, animeId: String) {
        // Только снимаем пуш этого тайтла из шторки. Сводку НЕ переотправляем —
        // при открытом приложении системные уведомления не показываем вовсе.
        val nm = ctx.applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(animeUpdateNotificationId(animeId))
    }

    fun getAnimeById(id: String): Anime? {
        return localDataSource.getAnimeById(id)
    }

    fun getImgPath(name: String?): String? {
        if (name == null) return null
        return imageStorage.getImageFilePath(name)
    }

    fun loadStatsAnimeList() {
        viewModelScope.launch {
            val hidden = secretIds.first()
            val list = withContext(Dispatchers.IO) { localDataSource.getAllAnimeList() }
                .filterNot { it.id in hidden }
                .filter { sections.value.allows(it.mediaType) }
                .toImmutableList()
            val avgRating = if (list.isEmpty()) {
                0.0
            } else {
                list.map { it.rating.toDouble() }.average()
            }
            val totalEpisodes = list.sumOf { it.episodes }
            val language = uiLanguage.value
            val ratingFormatted = String.format(Locale.getDefault(), "%.1f", avgRating)
            val footer = statsFooterPhraseUseCase(
                language = language,
                avgRating = avgRating,
                totalEpisodes = totalEpisodes,
                ratingFormattedForUi = ratingFormatted
            )
            _uiState.update {
                it.copy(
                    statsAnimeList = list,
                    statsFooterPhrase = footer
                )
            }
        }
    }
}
