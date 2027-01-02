package com.example.myapplication.ui.home

import com.example.myapplication.ui.design.step
import com.example.myapplication.ui.design.nextColors
import com.example.myapplication.ui.design.TravelsWith
import com.example.myapplication.ui.design.BrandOrange
import com.example.myapplication.ui.design.Icon
import com.example.myapplication.ui.design.PaddingValues
import com.example.myapplication.ui.design.RoundedCornerShape
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.design.spacedBy
import com.example.myapplication.ui.redesign.sentenceCase
import com.example.myapplication.ui.redesign.SoftSectionTitle
import com.example.myapplication.data.models.typeMoviesPlural
import com.example.myapplication.data.models.typeSeriesPlural
import com.example.myapplication.data.local.allows
import com.example.myapplication.network.listKey
import com.example.myapplication.ui.shared.components.SpringyBasicTextField
import com.example.myapplication.ui.shared.mininotif.MiniNotif
import androidx.activity.compose.ReportDrawnWhen
import com.example.myapplication.ui.shared.theme.IosScroll
import com.example.myapplication.ui.shared.mascot.MascotScene
import com.example.myapplication.ui.home.updates.notificationStrings
import com.example.myapplication.ui.home.updates.NotificationCenter
import com.example.myapplication.ui.home.updates.NotificationBellButton
import com.example.myapplication.ui.home.updates.NotificationBellAnchor
import com.example.myapplication.ui.home.updates.EpisodeNotificationTray
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.core.tween
import com.example.myapplication.ui.shared.frostedGlass
import com.example.myapplication.ui.shared.FrostedMaterials
import com.example.myapplication.ui.redesign.CONTINUE_LIMIT
import com.example.myapplication.ui.redesign.ContinueEntry
import com.example.myapplication.ui.redesign.ContinueStrip
import com.example.myapplication.ui.redesign.RedesignDiscoveryCard
import com.example.myapplication.ui.redesign.RedesignHomeHeader
import com.example.myapplication.ui.redesign.revealOnce
import com.example.myapplication.ui.shared.LocalModernUi
import com.example.myapplication.ui.shared.LocalNewDesign
import com.example.myapplication.ui.home.cardmenu.ActionMenuGesture
import com.example.myapplication.ui.home.cardmenu.collectionGestures
import com.example.myapplication.ui.shared.LocalAdaptiveGlassEnabled
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import com.example.myapplication.ui.shared.components.pulltorefresh.PullRefreshIndicator
import com.example.myapplication.ui.shared.components.pulltorefresh.rememberPullRefreshController
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.boundsInRoot
import com.example.myapplication.ui.shared.PlacedCoordinates
import com.example.myapplication.ui.shared.trackPlacement
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.example.myapplication.ui.shared.GlassBackdropRecovery
import com.example.myapplication.ui.shared.ListSyncLoadingOverlay
import com.example.myapplication.ui.shared.LocalAdaptiveGlassScrollInProgress
import com.example.myapplication.ui.shared.rememberDockAutoHide

import com.example.myapplication.GlassActionDock
import com.example.myapplication.GlassBottomNavigation
import com.example.myapplication.GenreFilterOverlay
import com.example.myapplication.NotificationSyncOverlay
import com.example.myapplication.SimpGlassCard
import com.example.myapplication.data.models.*
import com.example.myapplication.data.repository.GenreRepository
import com.example.myapplication.domain.seasons.isAiringNow
import com.example.myapplication.domain.seasons.latestSeasonEpisode
import com.example.myapplication.domain.seasons.releasedEpisodesLabel
import com.example.myapplication.domain.seasons.ongoingSeason
import com.example.myapplication.domain.seasons.regularSeasons
import com.example.myapplication.network.ApiSearchResult
import com.example.myapplication.network.AppLanguage
import com.example.myapplication.agent.AgentQuickBubble
import com.example.myapplication.agent.rememberAgentQuick
import com.example.myapplication.agent.rememberAgentQuickAvailable
import com.example.myapplication.sync.ExternalListSyncCoordinator
import com.example.myapplication.sync.supabase.CollectionImageRestoreCoordinator
import com.example.myapplication.sync.supabase.SupabaseSyncCoordinator
import com.example.myapplication.utils.getStrings
import com.example.myapplication.utils.Haptic
import com.phnem.vetro.R
import com.example.myapplication.utils.performHaptic
import com.example.myapplication.ui.home.recommendations.DiscoveryCard
import com.example.myapplication.ui.home.recommendations.RecommendationsSheet
import com.example.myapplication.ui.home.recommendations.RecommendationsUiState
import com.example.myapplication.ui.home.recommendations.RecommendationsViewModel
import com.example.myapplication.ui.home.recommendations.getRecommendationsStrings
import com.example.myapplication.ui.home.cardmenu.CardActionMenuOverlay
import com.example.myapplication.ui.home.cardmenu.CardMenuTarget
import com.example.myapplication.ui.shared.components.rating.RatingOverlayHost
import com.example.myapplication.ui.shared.components.rating.RatingSliderState
import androidx.compose.ui.geometry.Rect
import com.example.myapplication.ui.home.updates.EpisodeUpdateStack
import com.example.myapplication.ui.shared.LocalWorkspaceSearch
import com.example.myapplication.ui.navigation.navigateToAddEdit
import com.example.myapplication.ui.navigation.navigateToDetails
import com.example.myapplication.ui.navigation.navigateToSearchDetails
import com.example.myapplication.ui.searchdetails.SearchDetailsHolder
import com.example.myapplication.ui.navigation.navigateToInspect
import com.example.myapplication.ui.navigation.navigateToWelcome
import com.example.myapplication.ui.navigation.navigateToSettings
import com.example.myapplication.ui.shared.theme.*
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlin.math.roundToInt
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject

/** С этой ширины экрана список коллекции раскладывается в две колонки. */
private const val WIDE_SCREEN_DP = 600

@OptIn(ExperimentalSharedTransitionApi::class, ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    navController: NavController,
    viewModel: HomeViewModel,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    /**
     * true — главная показана страницей рабочей области. Отсюда следует всё сразу:
     * свой нижний док она не рисует (навигацией занят док рабочей области), действия над
     * карточкой открываются долгим удержанием вместо свайпов, а средняя кнопка верхнего дока
     * открывает статистику (панель подключения переехала в настройки).
     *
     * Значение постоянно на всё время жизни вызова (маршрут — всегда false, страница — всегда
     * true): переключать его на лету нельзя, размонтирование потребителя роняет запись
     * [layerBackdrop] в плоскую заливку.
     */
    hostedInWorkspace: Boolean = false,
    /** Сообщает наружу, что карточка выделена: хозяин запирает свайп страниц. */
    onCardSelectionChange: (Boolean) -> Unit = {},
    /** Сообщает наружу, что открыт любой оверлей/шторка/диалог: хозяин прячет док. */
    onOverlayVisibleChange: (Boolean) -> Unit = {},
    /**
     * Список скроллится (жест или инерция). Хозяин переводит стекло своего дока в экономный
     * режим: `LocalAdaptiveGlassScrollInProgress` предоставляется внутри этой страницы и до
     * соседнего дока не достаёт.
     */
    onContentScrollChange: (Boolean) -> Unit = {},
    /** Автоскрытие (D9): скролл вниз прячет док хозяина, скролл вверх возвращает. */
    onDockVisibleChange: (Boolean) -> Unit = {},
) {
    val genreRepository: GenreRepository = koinInject()
    val listSyncCoordinator: ExternalListSyncCoordinator = koinInject()
    val supabaseSyncCoordinator: SupabaseSyncCoordinator = koinInject()
    val collectionImageRestoreCoordinator: CollectionImageRestoreCoordinator = koinInject()
    val listSyncUi by listSyncCoordinator.syncUiState.collectAsStateWithLifecycle()
    val isSupabaseSyncing by supabaseSyncCoordinator.isSyncing.collectAsStateWithLifecycle()
    val isCloudImageRestoring by collectionImageRestoreCoordinator.isRestoring.collectAsStateWithLifecycle()
    val currentLanguage by viewModel.uiLanguage.collectAsStateWithLifecycle()
    val strings = getStrings(currentLanguage)
    val syncReport by viewModel.syncReport.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val sections by viewModel.sections.collectAsStateWithLifecycle()
    val list by viewModel.animeListFlow.collectAsStateWithLifecycle()
    val collectionEmpty by viewModel.collectionEmpty.collectAsStateWithLifecycle()
    val experimentalGrid by viewModel.experimentalGrid.collectAsStateWithLifecycle()
    val newEpisodeIds = remember(uiState.updates) {
        uiState.updates.mapTo(HashSet()) { it.animeId }
    }
    val favorites = remember(list, experimentalGrid) {
        if (experimentalGrid) list.filter { it.isFavorite } else emptyList()
    }
    val collection = remember(list, experimentalGrid) {
        if (experimentalGrid) list.filterNot { it.isFavorite } else list
    }
    val newDesign = LocalNewDesign.current
    // Старт «полностью отрисован», когда коллекция на экране: система пишет это время в лог
    // (Fully drawn), и по нему считается холодный старт, а не по первому кадру сплэша.
    ReportDrawnWhen { uiState.isListLoaded }
    val webLinksMap by viewModel.webLinks.collectAsStateWithLifecycle()
    val airingMap by viewModel.airingProgress.collectAsStateWithLifecycle()
    val watchedMap by viewModel.watchedMarks.collectAsStateWithLifecycle()
    val mangaReadingMap by viewModel.mangaReading.collectAsStateWithLifecycle()
    val seasonLayoutMap by viewModel.seasonLayouts.collectAsStateWithLifecycle()
    // «Продолжить»: начатое и не законченное. Без известного конца тайтл считается начатым.
    val continueList = remember(newDesign, list, watchedMap, mangaReadingMap, seasonLayoutMap) {
        if (!newDesign) emptyList() else list.asSequence().mapNotNull { anime ->
            val watched = watchedMap[anime.id]
            val reading = mangaReadingMap[anime.id]
            if (watched == null && reading == null) return@mapNotNull null
            val progress = computeCardProgress(seasonLayoutMap[anime.id], anime.episodes, watched, null, reading)
                ?: return@mapNotNull null
            val total = progress.totalEpisodes
            val unfinished = progress.airedEpisodes > 0 && (total == null || progress.airedEpisodes < total)
            if (unfinished) ContinueEntry(anime, progress) else null
        }.take(CONTINUE_LIMIT).toList()
    }
    @Composable
    fun rememberCollectionCardState(anime: Anime): AnimeCardState {
        val webLinksEntry = webLinksMap[anime.id]
        val airingEntry = airingMap[anime.id]
        val seasonLayout = seasonLayoutMap[anime.id]
        val cardProgress = rememberCardProgress(
            layout = seasonLayout,
            storedEpisodes = anime.episodes,
            watched = watchedMap[anime.id],
            airing = airingEntry,
            reading = mangaReadingMap[anime.id],
        )
        val hasNewEpisode = anime.mediaType == MediaType.ANIME && anime.id in newEpisodeIds
        return remember(anime, currentLanguage, webLinksEntry, cardProgress, seasonLayout, airingEntry, hasNewEpisode) {
            // Название по выбранному языку: EN → английское, RU → русское.
            // Замена, а не вторая строка; при отсутствии перевода — исходный title.
            val displayTitle = when (currentLanguage) {
                AppLanguage.EN -> anime.titleEn?.takeIf { it.isNotBlank() } ?: anime.title
                AppLanguage.RU -> anime.titleRu?.takeIf { it.isNotBlank() } ?: anime.title
            }
            val links = when (currentLanguage) {
                AppLanguage.EN -> webLinksEntry?.enLinks
                AppLanguage.RU -> webLinksEntry?.ruLinks
            }.orEmpty()
            AnimeCardState(
                id = anime.id,
                title = displayTitle,
                titleEn = null,
                rating = anime.rating,
                genres = persistentListOf(
                    *anime.tags.take(3)
                        .mapNotNull { genreRepository.getLabel(it, currentLanguage).takeIf { n -> n.isNotBlank() } }
                        .toTypedArray()
                ),
                // Сезон и серия вместо сквозного счёта: «S3 E12».
                // У манги счёт по главам, у тайтла без расклада
                // (фильм, односезонник без данных) — прежний.
                episodesLabel = when (anime.mediaType) {
                    com.example.myapplication.data.models.MediaType.MANGA -> "${anime.episodes} ch."
                    // У игры нет счётчика: на его месте год выхода.
                    com.example.myapplication.data.models.MediaType.GAME -> anime.releaseYear?.takeIf { it > 0 }?.toString().orEmpty()
                    else -> latestSeasonEpisode(seasonLayout, airingEntry)?.label()
                        ?: "${anime.episodes} eps."
                },
                mediaType = anime.mediaType,
                webLinks = links,
                language = currentLanguage,
                imagePath = viewModel.getImgPath(anime.imageFileName),
                hasNewEpisode = hasNewEpisode,
                mediaTypeLabel = when (anime.mediaType) {
                    com.example.myapplication.data.models.MediaType.ANIME -> strings.typeAnime
                    com.example.myapplication.data.models.MediaType.MANGA -> strings.typeManga
                    com.example.myapplication.data.models.MediaType.MOVIE -> strings.typeMovie
                    com.example.myapplication.data.models.MediaType.SERIES -> strings.typeSeries
                    com.example.myapplication.data.models.MediaType.GAME -> if (currentLanguage == AppLanguage.RU) "Игра" else "Game"
                },
                airing = cardProgress,
                isFavorite = anime.isFavorite,
            )
        }
    }
    // Подпись плашки «вышла серия»: «S3 E5» по тем же данным, что подпись на карточке. Лямбда
    // читает состояние при вызове из композиции карточки — плашка перерисуется сама.
    val updateEpisodeLabel: (com.example.myapplication.data.models.AnimeUpdate) -> String? = remember {
        { update ->
            latestSeasonEpisode(seasonLayoutMap[update.animeId], airingMap[update.animeId])
                ?.let { releasedEpisodesLabel(update.currentEpisodes, update.newEpisodes, it) }
        }
    }
    // Ход синхронизации идёт мини-уведомлением.
    val syncNotifStrings = remember(currentLanguage) {
        com.example.myapplication.ui.shared.mininotif.SyncMiniNotifStrings(currentLanguage == AppLanguage.RU)
    }
    val syncCardStrings = remember(currentLanguage) {
        com.example.myapplication.ui.shared.mininotif.MiniNotifCardStrings(currentLanguage == AppLanguage.RU)
    }
    val syncActive = isSupabaseSyncing || isCloudImageRestoring
    var wasSyncActive by remember { mutableStateOf(false) }
    // Плашку показываем не чаще раза в полчаса (SyncNotifThrottle); «Готово» идёт только вслед за показанным «Синхронизация…».
    val syncNotifContext = LocalContext.current
    var syncNotifShown by remember { mutableStateOf(false) }
    LaunchedEffect(syncActive) {
        if (uiState.isListLoaded) {
            if (syncActive) {
                if (com.example.myapplication.ui.shared.mininotif.SyncNotifThrottle.allowed(syncNotifContext)) {
                    com.example.myapplication.ui.shared.mininotif.SyncNotifThrottle.markShown(syncNotifContext)
                    syncNotifShown = true
                    com.example.myapplication.ui.shared.mininotif.MiniNotif.status(
                        syncNotifStrings.syncing,
                        com.example.myapplication.ui.shared.mininotif.MiniNotifKind.Progress,
                        holdMillis = 8000L,
                    )
                }
            } else if (wasSyncActive && syncNotifShown) {
                syncNotifShown = false
                com.example.myapplication.ui.shared.mininotif.MiniNotif.status(
                    syncNotifStrings.done,
                    com.example.myapplication.ui.shared.mininotif.MiniNotifKind.Success,
                    card = syncCardStrings.syncDone(list.size),
                )
            }
        }
        wasSyncActive = syncActive
    }
    val kbd = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val view = LocalView.current
    val menuGesture = remember(view) {
        ActionMenuGesture { performHaptic(view, Haptic.Tick) }
    }
    val ctx = LocalContext.current
    var showCSheet by remember { mutableStateOf(false) }
    var showRecsSheet by remember { mutableStateOf(false) }
    /** Инкремент перезаписывает layerBackdrop списка после закрытия оверлеев (см. GlassBackdropRecovery). */
    val backdropRedraw = remember { mutableIntStateOf(0) }
    /**
     * Внеплановая перезапись (возврат из фона, смена выдачи поиска) ждёт, пока над списком нет
     * размытия и «вдавливания»: запись под RenderEffect предка выходит пустой, и стекло поиска и дока
     * заливается сплошным цветом (v3.3.7: переключение вкладки при пустом поиске гасило стекло).
     */
    val backdropRedrawPending = remember { mutableStateOf(false) }
    val recommendationsViewModel: RecommendationsViewModel = koinViewModel()
    val recsState by recommendationsViewModel.uiState.collectAsStateWithLifecycle()
    val recsStrings = getRecommendationsStrings(currentLanguage)
    // Saveable: запрос переживает пересоздание экрана, и открытая строка поиска должна тоже.
    var isSearchVisible by rememberSaveable { mutableStateOf(false) }
    // Быстрый режим ИИ: заменяет строку поиска полем вопроса. Не saveable: после восстановления поле поиска снова на месте.
    var quickOpen by remember { mutableStateOf(false) }
    var showNotificationsOverlay by remember { mutableStateOf(false) }
    var notificationsBlockingChildDialog by remember { mutableStateOf(false) }
    val notifVisibleState = remember { MutableTransitionState(false) }
    notifVisibleState.targetState = showNotificationsOverlay

    var showSortOverlay by remember { mutableStateOf(false) }
    val sortVisibleState = remember { MutableTransitionState(false) }
    sortVisibleState.targetState = showSortOverlay
    // Сколько тайтлов без года — шторка предупреждает, что фильтр года их пропустит.
    val yearUnknownCount = remember(uiState.statsAnimeList) {
        uiState.statsAnimeList.count { (it.releaseYear ?: 0) <= 0 }
    }

    var showMediaTypeFilterOverlay by remember { mutableStateOf(false) }
    val mediaTypeFilterVisibleState = remember { MutableTransitionState(false) }
    mediaTypeFilterVisibleState.targetState = showMediaTypeFilterOverlay

    val genreFilterVisibleState = remember { MutableTransitionState(false) }
    genreFilterVisibleState.targetState = uiState.isGenreFilterVisible

    val searchFocusRequester = remember { FocusRequester() }
    var animeToDelete by remember { mutableStateOf<Anime?>(null) }
    var animeToFavorite by remember { mutableStateOf<Anime?>(null) }
    /** Карточка, поднятая долгим удержанием (контекстное меню). */
    var cardMenuTarget by remember { mutableStateOf<CardMenuTarget?>(null) }
    // Отдельно от цели: меню обязано дожить до конца своего закрытия, см. CardActionMenuOverlay.
    var cardMenuVisible by remember { mutableStateOf(false) }
    var confirmedMenuDeleteId by remember { mutableStateOf<String?>(null) }
    var collapsingCardId by remember { mutableStateOf<String?>(null) }
    var awaitingDeletedCards by remember { mutableStateOf(emptySet<String>()) }
    fun commitMenuDeletion() {
        val id = confirmedMenuDeleteId ?: return
        confirmedMenuDeleteId = null
        awaitingDeletedCards = awaitingDeletedCards + id
        viewModel.deleteAnime(id) { awaitingDeletedCards = awaitingDeletedCards - id }
    }
    DisposableEffect(viewModel) {
        onDispose { commitMenuDeletion() }
    }
    /**
     * Окно оценки по тапу на рейтинг карточки — то же, что открывается в AddEdit при движении
     * рейтинг-слайдера, только выезжает из чипа на карточке. Состояние (смайлик, значение)
     * общее с AddEdit, поэтому лицо и цвета совпадают один в один.
     */
    val ratingPickerSlider = remember { RatingSliderState(0f) }
    var ratingPickerId by remember { mutableStateOf<String?>(null) }
    // Отдельно от id по той же причине, что cardMenuVisible: бабл обязан доиграть втягивание.
    var ratingPickerShown by remember { mutableStateOf(false) }
    // Пока окно оценки открыто, док ведёт себя так же, как при поднятой карточке (гаснет и не жмётся).
    LaunchedEffect(cardMenuTarget != null, ratingPickerShown) {
        onCardSelectionChange(cardMenuTarget != null || ratingPickerShown)
    }
    DisposableEffect(Unit) {
        onDispose {
            onCardSelectionChange(false)
            onOverlayVisibleChange(false)
        }
    }
    // Запись пропала из списка (удалена, отфильтрована, сменился поиск) — выделение снимаем:
    // держать поднятой карточку, которой больше нет, нельзя.
    LaunchedEffect(list) {
        if (awaitingDeletedCards.isNotEmpty()) {
            awaitingDeletedCards = awaitingDeletedCards.filterTo(HashSet()) { id -> list.any { it.id == id } }
        }
        val id = cardMenuTarget?.state?.id ?: return@LaunchedEffect
        if (id != collapsingCardId && list.none { it.id == id }) cardMenuTarget = null
    }
    val scope = rememberCoroutineScope()
    val openRatingPicker: (Anime, Rect) -> Unit = { anime, chipBounds ->
        performHaptic(view, Haptic.Light)
        scope.launch {
            if (viewModel.usesEpisodeRating(anime.id)) {
                MiniNotif.show(ctx, if (currentLanguage == AppLanguage.RU) "Рейтинг считается по эпизодам. Измените их оценки или выберите Auto в деталях"
                    else "Rating follows your episode scores. Edit them or choose Auto in Details", long = true)
            } else {
                ratingPickerSlider.anchorBoundsInRoot = chipBounds
                ratingPickerId = anime.id
                ratingPickerSlider.syncFromExternal(anime.rating)
                ratingPickerShown = true
            }
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val activity = ctx as? Activity ?: return@LaunchedEffect
            if (ContextCompat.checkSelfPermission(activity, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                permissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.checkForUpdates()
    }

    // Пока приложение на переднем плане — системные пуши обновлений не нужны
    // (показываем in-app стопкой). Снимаем их из шторки при каждом ON_START.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_START) {
                viewModel.clearSystemUpdateNotifications()
            }
            // После ухода в фон система может сбросить записанный слой backdrop: док и поиск тогда
            // заливаются сплошным цветом, пока что-то не перерисует список. Перезаписываем сами.
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                backdropRedrawPending.value = true
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Смена выдачи или вкладки поиска подменяет содержимое списка под стеклом поиска и дока: запись
    // backdrop после этого иногда остаётся пустой (чёрное «стекло»), поэтому просим перезаписать её.
    LaunchedEffect(uiState.apiSearchResults, uiState.searchBooks, uiState.searchMediaTypeFilter, uiState.apiSearchLoading) {
        backdropRedrawPending.value = true
    }


    // Правило автоскрытия общее с доком рабочей области — оно живёт в `rememberDockAutoHide`.
    val dockAutoHide = rememberDockAutoHide()
    // Поиск в рабочей области открывается кнопкой дока, а док живёт снаружи пейджера —
    // общаются они заявками (см. WorkspaceSearchState). В классическом режиме связи нет:
    // там кнопка поиска стоит в том же доке, что и всё остальное.
    val workspaceSearch = LocalWorkspaceSearch.current
    // Рабочая область всегда с капсульным доком: статистика и синхронизация живут в его меню.
    val mergedDockMode = hostedInWorkspace
    if (hostedInWorkspace) {
        LaunchedEffect(isSearchVisible) { workspaceSearch.report(isSearchVisible) }
        // Уехали на дальний раздел — пейджер выбрасывает страницу из композиции вместе с её
        // состоянием поиска. Не сообщить об этом значит оставить кнопку дока подсвеченной над
        // поиском, которого больше нет: первое нажатие тогда уходило бы впустую, на «закрыть».
        DisposableEffect(Unit) { onDispose { workspaceSearch.report(false) } }
        LaunchedEffect(workspaceSearch.pending) {
            when (workspaceSearch.consume()) {
                true -> isSearchVisible = true
                false -> {
                    isSearchVisible = false
                    viewModel.updateSearchQuery("")
                    focusManager.clearFocus()
                    kbd?.hide()
                }
                null -> Unit
            }
        }
    }

    // Флаги скролла — derivedStateOf и читаются только в узких областях (эффекты, лямбды
    // раскладки, [RecomposeIsolation]): их переключение в начале жеста иначе пересобирало всю
    // главную в одном кадре, и прокрутка спотыкалась.
    val finalDockVisible by remember { derivedStateOf { dockAutoHide.visible || isSearchVisible } }

    BackHandler(enabled = isSearchVisible || uiState.searchQuery.isNotEmpty()) {
        performHaptic(view, Haptic.Light)
        isSearchVisible = false
        viewModel.updateSearchQuery("")
        focusManager.clearFocus()
        kbd?.hide()
    }

    val agentAvailable = if (hostedInWorkspace) rememberAgentQuickAvailable() else false
    val agentQuick = rememberAgentQuick(currentLanguage == AppLanguage.RU)
    LaunchedEffect(isSearchVisible, agentAvailable) { if (!isSearchVisible || !agentAvailable) quickOpen = false }
    // Зарегистрирован после обработчика поиска, поэтому «назад» сначала закрывает быстрый вопрос, потом сам поиск.
    BackHandler(enabled = quickOpen) { quickOpen = false }
    val quickHide by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (quickOpen) 1f else 0f,
        animationSpec = MotionTokens.standard(),
        label = "agentQuickHidesTopDock",
    )

    val listState = rememberLazyListState()
    val listReady = com.example.myapplication.ui.shared.rememberBuildStep(1, staged = com.example.myapplication.ui.shared.LocalHiddenEntry.current) == 1
    // Флаг скролла читается подпиской, а не в композиции: иначе начало и конец каждого жеста
    // пересобирали бы всю главную.
    val currentOnContentScrollChange by rememberUpdatedState(onContentScrollChange)
    // Новый интерфейс: обновления серий показываются стопкой только до первого действия
    // пользователя, дальше живут в колокольчике у верхнего дока (см. EpisodeNotificationTray).
    val notificationTray: EpisodeNotificationTray = koinInject()
    val bellAnchor = remember { NotificationBellAnchor() }
    var notificationCenterOpen by remember { mutableStateOf(false) }
    var updateStackGone by remember { mutableStateOf(notificationTray.collapsed) }
    val collapseUpdatesToBell: () -> Unit = { if (hostedInWorkspace) notificationTray.collapse() }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { inProgress ->
            if (inProgress) {
                collapseUpdatesToBell()
            }
            currentOnContentScrollChange(inProgress)
        }
    }

    val isHeaderFloating by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 20 } }
    val showScrollToTop by remember { derivedStateOf { listState.firstVisibleItemIndex > 4 } }
    TravelsWith(listState)
    val bgColor = MaterialTheme.colorScheme.background
    val backdrop = rememberLayerBackdrop {
        drawRect(bgColor)
        drawContent()
    }

    // showRecsSheet НЕ в shouldBlur: RenderEffect на родителе layerBackdrop портит запись
    // стекла → после закрытия доки заливаются сплошным bgColor. У шторки свой scrim.
    val shouldBlur = (isSearchVisible && uiState.searchQuery.isBlank()) ||
            showCSheet || animeToDelete != null || animeToFavorite != null ||
            uiState.isGenreFilterVisible || showNotificationsOverlay || showSortOverlay ||
            showMediaTypeFilterOverlay || listSyncUi.isRunning || cardMenuTarget != null ||
            // Заголовок центра уведомлений лежит поверх шапки главной: без размытия текст
            // «Коллекция» читался сквозь «Уведомления».
            notificationCenterOpen
    // Анимированные значения держим как State и читаем в лямбдах слоя/раскладки: чтение в
    // композиции пересобирало всю главную на каждом кадре открытия и закрытия оверлея.
    val blurTarget = when {
        notificationsBlockingChildDialog -> 20.dp
        shouldBlur -> 10.dp
        else -> 0.dp
    }
    // Размытие — свет (закон 2): та же мягкая кривая, что у скрима, а не пружина по умолчанию,
    // которая включала и выключала блюр за ~0,1 с — рывком на фоне плавно едущей панели.
    val blurAmount = animateDpAsState(
        targetValue = blurTarget,
        animationSpec = if (blurTarget > 0.dp) MotionTokens.backdropEnter() else MotionTokens.backdropExit(),
        label = "blur"
    )

    // Кнопка «вверх» опускается к низу, когда док скрыт (как кнопка поиска), и поднимается вместе с доком.
    // При видимом доке держим её выше плавающей кнопки поиска (её верх ≈162dp над нав-панелью),
    // чтобы кнопки не слипались.
    val scrollToTopLift = remember { Animatable(if (hostedInWorkspace) 112f else 180f) }
    LaunchedEffect(Unit) {
        snapshotFlow {
            when {
                !finalDockVisible -> 88f
                // В рабочей области своего нижнего дока у главной нет, а чужой ниже и тоньше:
                // 180dp держали пустоту под несуществующей кнопкой поиска.
                hostedInWorkspace -> 112f
                else -> 180f
            }
        }.collectLatest { scrollToTopLift.animateTo(it, MotionTokens.standard()) }
    }

    val openWorkspaceSort: () -> Unit = {
        performHaptic(view, Haptic.Light)
        showSortOverlay = !showSortOverlay
        if (showSortOverlay) {
            showNotificationsOverlay = false
            showMediaTypeFilterOverlay = false
            viewModel.setGenreFilterVisible(false)
        }
    }
    val openWorkspaceNotifications: () -> Unit = {
        performHaptic(view, Haptic.Light)
        showNotificationsOverlay = !showNotificationsOverlay
        if (showNotificationsOverlay) {
            showSortOverlay = false
            showMediaTypeFilterOverlay = false
            viewModel.setGenreFilterVisible(false)
        }
    }
    val notificationStrings = remember(currentLanguage) { notificationStrings(currentLanguage) }
    val openNotificationCenter: () -> Unit = {
        performHaptic(view, Haptic.Light)
        notificationTray.collapse()
        notificationCenterOpen = !notificationCenterOpen
    }
    val openMediaTypeFilter: () -> Unit = {
        performHaptic(view, Haptic.Light)
        showMediaTypeFilterOverlay = !showMediaTypeFilterOverlay
        if (showMediaTypeFilterOverlay) {
            showSortOverlay = false
            showNotificationsOverlay = false
            viewModel.setGenreFilterVisible(false)
        }
    }

    // «Вдавливание» контента Home под открытой bottom-sheet шторкой (iOS §2.4).
    // showRecsSheet исключён: scale+clip на родителе layerBackdrop ломает стекло так же,
    // как RenderEffect (см. shouldBlur). Шторка рекомендаций перекрывает экран своим scrim.
    val anyHomeSheetOpen = showMediaTypeFilterOverlay || showSortOverlay ||
        uiState.isGenreFilterVisible || showNotificationsOverlay || showCSheet
    val homePushProgress = animateFloatAsState(
        targetValue = if (anyHomeSheetOpen) 1f else 0f,
        animationSpec = MotionTokens.sheetPresent(),
        label = "homePush",
    )
    // Свайп страниц рабочей области: страница едет с масштабом, скруглением и клипом (workspacePageMotion) —
    // это тоже предок layerBackdrop, и запись, сделанная на ходу, выходит пустой (стекло поиска,
    // верхнего дока и кнопки «вверх» чернеет до первого скролла; нижний док не страдает: его
    // backdrop лежит выше страниц). Пока страницы едут, перезапись откладывается.
    val pageSwipeInProgress = com.example.myapplication.ui.shared.LocalBackdropPinned.current
    // Для восстановления стекла важен только момент «анимации над layerBackdrop доиграли».
    val effectsSettled by remember {
        derivedStateOf {
            blurAmount.value <= 0.dp && homePushProgress.value <= 0.001f && !pageSwipeInProgress()
        }
    }
    // Страховка: перечень оверлеев в overlayActive неизбежно отстаёт от новых окон и анимаций, а
    // пустую запись видно только глазами. Поэтому не по флагам, а по самому факту: предки
    // layerBackdrop доиграли — записываем слой заново.
    LaunchedEffect(Unit) {
        snapshotFlow { effectsSettled }
            .distinctUntilChanged()
            .drop(1)
            .collect { settled -> if (settled) backdropRedrawPending.value = true }
    }
    LaunchedEffect(backdropRedrawPending.value, effectsSettled) {
        if (!backdropRedrawPending.value || !effectsSettled) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        backdropRedraw.intValue++
        // Флаг — ключ этого же эффекта: сброс раньше отменил бы корутину до перезаписи.
        backdropRedrawPending.value = false
    }

    // Любая шторка/диалог/оверлей поверх главной → док рабочей области уезжает вниз: он
    // соседний узел, сам про эти состояния не знает.
    // Бабл оценки по тапу на рейтинг закрывает экран целиком: док под ним просвечивал сквозь стекло.
    val anyOverlayVisible = shouldBlur || anyHomeSheetOpen || showRecsSheet || isSearchVisible ||
        notificationCenterOpen || ratingPickerShown
    LaunchedEffect(anyOverlayVisible) {
        onOverlayVisibleChange(anyOverlayVisible)
        if (anyOverlayVisible) collapseUpdatesToBell()
    }
    val currentOnDockVisibleChange by rememberUpdatedState(onDockVisibleChange)
    LaunchedEffect(Unit) { snapshotFlow { finalDockVisible }.collect { currentOnDockVisibleChange(it) } }
    // Уход со страницы посреди скролла не должен оставить чужой док спрятанным или его стекло
    // в экономном режиме навсегда.
    DisposableEffect(Unit) {
        onDispose {
            onContentScrollChange(false)
            onDockVisibleChange(true)
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        bottomBar = {},
        floatingActionButton = {},
        // Иначе system bar insets добавляются в paddingValues — фон не заливает полосы сверху/снизу
        contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp)
    ) { paddingValues ->
        // Экономный режим стекла на время скролла нужен только адаптивному жидкому стеклу; без
        // него флаг не читаем вовсе, чтобы жест не пересобирал корень главной.
        val glassScrollInProgress = if (LocalAdaptiveGlassEnabled.current && !LocalModernUi.current) {
            val inProgress by remember { derivedStateOf { listState.isScrollInProgress } }
            inProgress
        } else {
            false
        }
        CompositionLocalProvider(LocalAdaptiveGlassScrollInProgress provides glassScrollInProgress) {
        // Отдельной заливки под контентом нет: под главной уже фон того же цвета (корень
        // MainActivity, бэкдроп рабочей области), а колонка ниже непрозрачна — это была
        // лишняя полноэкранная заливка на каждый кадр.
        Box(
            modifier = Modifier.fillMaxSize().padding(paddingValues).collectionGestures(menuGesture),
        ) {
            if (notifVisibleState.currentState || notifVisibleState.targetState) {
                Box(modifier = Modifier.zIndex(5f).fillMaxSize()) {
                    NotificationSyncOverlay(
                        syncCoordinator = koinInject(),
                        authRepository = koinInject(),
                        visibleState = notifVisibleState,
                        strings = getStrings(currentLanguage),
                        syncReport = syncReport,
                        updates = uiState.updates,
                        isCheckingUpdates = uiState.isCheckingUpdates,
                        currentLanguage = currentLanguage,
                        onDismiss = { showNotificationsOverlay = false },
                        onLogout = {
                            navController.navigateToWelcome()
                        },
                        onCheckUpdates = {
                            performHaptic(view, Haptic.Light)
                            viewModel.checkForUpdates(force = true)
                        },
                        onBlockingChildDialogChange = { notificationsBlockingChildDialog = it }
                    )
                }
            }

            if (sortVisibleState.currentState || sortVisibleState.targetState) {
                // Шторки лежат ВЫШЕ верхней шапки (zIndex 30): шапка не должна торчать поверх листа.
                Box(modifier = Modifier.zIndex(31f).fillMaxSize()) {
                    SortFilterOverlay(
                        visibleState = sortVisibleState,
                        strings = getStrings(currentLanguage),
                        currentLanguage = currentLanguage,
                        sortOption = uiState.sortOption,
                        sortAscending = uiState.sortAscending,
                        filter = uiState.libraryFilter,
                        filterSelectedTags = uiState.filterTags,
                        filterCategoryType = uiState.filterCategory,
                        yearUnknownCount = yearUnknownCount,
                        onDismiss = { showSortOverlay = false },
                        onApply = { option, isAscending, filter, tags, category ->
                            performHaptic(view, Haptic.Light)
                            viewModel.applySortAndFilters(option, isAscending, filter, tags, category)
                        },
                    )
                }
            }

            if (genreFilterVisibleState.currentState || genreFilterVisibleState.targetState) {
                Box(modifier = Modifier.zIndex(31f).fillMaxSize()) {
                    GenreFilterOverlay(
                        visibleState = genreFilterVisibleState,
                        strings = getStrings(currentLanguage),
                        filterSelectedTags = uiState.filterTags,
                        filterCategoryType = uiState.filterCategory,
                        currentLanguage = currentLanguage,
                        onTagToggle = { tag, categoryType ->
                            val currentTags = uiState.filterTags.toMutableList()
                            if (currentTags.contains(tag)) {
                                currentTags.remove(tag)
                                val newCategory = if (currentTags.isEmpty()) "" else uiState.filterCategory
                                viewModel.updateFilterTags(currentTags, newCategory)
                            } else {
                                if (currentTags.size < 3 && (uiState.filterCategory.isEmpty() || uiState.filterCategory == categoryType)) {
                                    currentTags.add(tag)
                                    viewModel.updateFilterTags(currentTags, categoryType)
                                }
                            }
                        },
                        onDismiss = { viewModel.toggleGenreFilter() }
                    )
                }
            }

            if (mediaTypeFilterVisibleState.currentState || mediaTypeFilterVisibleState.targetState) {
                Box(modifier = Modifier.zIndex(31f).fillMaxSize()) {
                    MediaTypeFilterOverlay(
                        visibleState = mediaTypeFilterVisibleState,
                        strings = getStrings(currentLanguage),
                        selected = uiState.libraryMediaTypeFilter,
                        sections = sections,
                        onSelect = { viewModel.setLibraryMediaTypeFilter(it) },
                        onDismiss = { showMediaTypeFilterOverlay = false },
                    )
                }
            }

            if (listSyncUi.isRunning) {
                Box(
                    modifier = Modifier
                        .zIndex(9f)
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = OverlayThemeTokens.ScrimAlpha)),
                    contentAlignment = Alignment.Center
                ) {
                    ListSyncLoadingOverlay(
                        message = listSyncUi.message,
                        processed = listSyncUi.processed,
                        total = listSyncUi.total,
                        strings = strings,
                        onDismiss = {
                            performHaptic(view, Haptic.Light)
                            listSyncCoordinator.cancelListSync()
                        }
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        // Якорь сверху: при «вдавливании» не открывается чёрный letterbox
                        // под status bar — контент остаётся edge-to-edge до выреза камеры.
                        val push = homePushProgress.value
                        val s = androidx.compose.ui.util.lerp(1f, 0.94f, push)
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        clip = push > 0.001f
                        // RoundedCornerShape, а не squircle: путь squircle не кэшируется Skia, и маска клипа
                        // главной (почти весь экран) растеризовалась на CPU заново каждый кадр, пока шторка открыта.
                        // Пружина на возврате уходит чуть ниже нуля, а RoundedCornerShape на отрицательном радиусе
                        // бросает исключение (squircle его терпел) — радиус зажат снизу.
                        val bottomR = (16.dp * push).coerceAtLeast(0.dp)
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(
                            topStart = 0.dp,
                            topEnd = 0.dp,
                            bottomEnd = bottomR,
                            bottomStart = bottomR,
                        )
                    }
                    .homeScrollBlur { blurAmount.value }
            ) {
                Box(modifier = Modifier.fillMaxSize().weight(1f).background(if (nextColors && hostedInWorkspace) Color.Transparent else bgColor)) {
                    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
                    val apiSearchModels by viewModel.apiSearchWithStatus.collectAsStateWithLifecycle()
                    // Тап по результату поиска открывает страницу тайтла до записи в коллекцию.
                    val openSearchPreview: (ApiSearchResult) -> Unit =
                        { r -> navController.navigateToSearchDetails(SearchDetailsHolder.put(r)) }

                    val refreshPullState = rememberPullToRefreshState()
                    val refreshController = rememberPullRefreshController(refreshPullState, isRefreshing, view)
                    val refreshRevealMax = 96.dp

                    // Индикатор pull-to-refresh лежит ЗА контентом (рисуется раньше него) и
                    // открывается в зазоре сверху, когда контент уезжает вниз. Он — СИБЛИНГ контента,
                    // а НЕ его предок, поэтому не оборачивает layerBackdrop-список и не ломает стекло дока.
                    PullRefreshIndicator(controller = refreshController, revealMax = refreshRevealMax)

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(dockAutoHide.connection)
                            // Край списка — общая iOS-«резинка» (LocalOverscrollFactory в корне);
                            // верхнюю протяжку первым забирает pull-to-refresh как родитель в
                            // nested scroll, поэтому резинка сверху при обновлении не спорит с ним.
                            // Сдвиг контента = overscroll + раскрытие pull-to-refresh. Тот же
                            // СУЩЕСТВУЮЩИЙ offset-узел (не новая нода над layerBackdrop) — стекло
                            // дока остаётся целым.
                            .offset {
                                val reveal = (refreshController.revealFraction() * refreshRevealMax.toPx()).roundToInt()
                                IntOffset(0, reveal)
                            }
                    ) {
                        PullToRefreshBox(
                            isRefreshing = isRefreshing,
                            onRefresh = {
                                // Жест сработал → индикатор фиксируется в оттянутом положении
                                // минимум на 2с (см. PullRefreshController).
                                refreshController.notifyRefreshInvoked()
                                viewModel.refreshList()
                            },
                            state = refreshPullState,
                            // Свой визуал рисуем сами, стоковый индикатор выключаем.
                            indicator = {},
                            modifier = Modifier.fillMaxSize()
                        ) {
                            // Широкий экран (раскрытый складной, планшет): карточки в две колонки. В одну
                            // они растягивались на всю ширину, и от обложки оставалась узкая полоса.
                            val columns = if (LocalConfiguration.current.screenWidthDp >= WIDE_SCREEN_DP) 2 else 1
                            val emptyMinHeight = (LocalConfiguration.current.screenHeightDp / 2).dp
                            if (listReady) LazyColumn(
                                flingBehavior = IosScroll.flingBehavior(),
                                state = listState,
                                contentPadding = PaddingValues(top = 0.dp, bottom = 0.dp, start = 0.dp, end = 0.dp),
                                verticalArrangement = spacedBy(if (newDesign) 12.dp else 16.dp),
                                modifier = Modifier
                                    .fillMaxSize()
                                    // Чтение в фазе отрисовки: инкремент перерисовывает этот узел,
                                    // и layerBackdrop перезаписывает свою запись — без
                                    // перемонтирования списка (см. GlassBackdropRecovery).
                                    .drawBehind { backdropRedraw.intValue }
                                    .layerBackdrop(backdrop)
                                    .testTag("home_collection_list")
                            ) {
                                item {
                                    if (newDesign) {
                                        val summary by viewModel.collectionSummary.collectAsStateWithLifecycle()
                                        RedesignHomeHeader(
                                            strings = strings,
                                            ru = currentLanguage == AppLanguage.RU,
                                            counts = summary.counts,
                                            airingCount = summary.airing,
                                            sections = sections,
                                            selected = uiState.libraryMediaTypeFilter,
                                            onSelect = { type ->
                                                performHaptic(view, Haptic.Light)
                                                viewModel.setLibraryMediaTypeFilter(type)
                                            },
                                        )
                                    } else {
                                        VetroWorkspaceTopBar(
                                            strings = getStrings(currentLanguage),
                                        )
                                    }
                                }

                                if (newDesign && continueList.isNotEmpty() && uiState.searchQuery.isEmpty()) {
                                    item(key = "redesign_continue", contentType = "redesign_continue") {
                                        ContinueStrip(
                                            items = continueList,
                                            ru = currentLanguage == AppLanguage.RU,
                                            cardState = { rememberCollectionCardState(it) },
                                            onOpen = { anime ->
                                                performHaptic(view, Haptic.Light)
                                                collapseUpdatesToBell()
                                                navController.navigateToDetails(anime.id)
                                            },
                                            modifier = Modifier.revealOnce(2),
                                        )
                                    }
                                }

                                val recsReady = recsState as? RecommendationsUiState.Ready
                                if (recsReady != null && recsReady.items.isNotEmpty() && uiState.searchQuery.isEmpty()) {
                                    item(key = "discovery_card", contentType = "discovery_card") {
                                        val openRecommendations = {
                                            performHaptic(view, Haptic.Light)
                                            recommendationsViewModel.onSheetOpened()
                                            showRecsSheet = true
                                        }
                                        if (newDesign) {
                                            RedesignDiscoveryCard(
                                                state = recsReady,
                                                strings = recsStrings,
                                                onClick = openRecommendations,
                                                modifier = Modifier.padding(horizontal = 16.dp).revealOnce(3),
                                            )
                                        } else {
                                            DiscoveryCard(
                                                state = recsReady,
                                                strings = recsStrings,
                                                onClick = openRecommendations,
                                                modifier = Modifier.padding(horizontal = 16.dp),
                                            )
                                        }
                                    }
                                }

                                val showApiFirst = list.isEmpty() && uiState.searchQuery.isNotEmpty()

                                if (showApiFirst) {
                                    apiSearchResultsSection(
                                        strings = strings,
                                        apiSearchModels = apiSearchModels,
                                        uiState = uiState,
                                        currentLanguage = currentLanguage,
                                        genreRepository = genreRepository,
                                        view = view,
                                        viewModel = viewModel,
                                        topPadding = 8.dp,
                                        onOpenPreview = openSearchPreview,
                                    )
                                    when {
                                        uiState.apiSearchLoading -> Unit
                                        uiState.apiSearchError != null -> Unit
                                        apiSearchModels.isNotEmpty() -> item {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 24.dp, horizontal = 16.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = strings.noResultsInLibrary,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    textAlign = TextAlign.Center
                                                )
                                            }
                                        }
                                        else -> item {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 32.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                EmptyStateView(
                                                    title = strings.noResults,
                                                    subtitle = if (currentLanguage == AppLanguage.RU) {
                                                        "Попробуй другое название — или поищи на английском."
                                                    } else {
                                                        "Try another title — or search in a different language."
                                                    },
                                                    scene = MascotScene.Search,
                                                )
                                            }
                                        }
                                    }
                                } else if (list.isNotEmpty()) {
                                    if (favorites.isNotEmpty()) {
                                        item(key = "favorite_collection", contentType = "favorite_collection") {
                                            FavoriteCollectionStrip(
                                                favorites,
                                                currentLanguage,
                                                modifier = Modifier.animateItem(
                                                    fadeInSpec = null,
                                                    fadeOutSpec = null,
                                                ),
                                            ) { anime, position, cardModifier ->
                                                val state = rememberCollectionCardState(anime)
                                                with(sharedTransitionScope) {
                                                    FavoriteCollectionCard(
                                                        state = state,
                                                        releaseYear = anime.releaseYear,
                                                        position = position,
                                                        onClick = {
                                                            performHaptic(view, Haptic.Light)
                                                            collapseUpdatesToBell()
                                                            navController.navigateToDetails(anime.id)
                                                        },
                                                        onLongClick = { bounds ->
                                                            performHaptic(view, Haptic.Light)
                                                            cardMenuTarget = CardMenuTarget(
                                                                state = state, isFavorite = true, boundsInRoot = bounds,
                                                                favoritePosition = position, releaseYear = anime.releaseYear,
                                                            )
                                                            menuGesture.arm()
                                                            cardMenuVisible = true
                                                        },
                                                        modifier = cardModifier
                                                            .then(
                                                                if (collapsingCardId == anime.id || anime.id in awaitingDeletedCards) {
                                                                    Modifier.graphicsLayer { alpha = 0f }
                                                                } else Modifier
                                                            )
                                                            .sharedBounds(
                                                            sharedContentState = rememberSharedContentState("anime_${anime.id}_bounds"),
                                                            animatedVisibilityScope = animatedVisibilityScope,
                                                            resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                                                            clipInOverlayDuringTransition = OverlayClip(RoundedCornerShape(24.dp)),
                                                        ),
                                                        posterModifier = Modifier.sharedElement(
                                                            sharedContentState = rememberSharedContentState("anime_${anime.id}"),
                                                            animatedVisibilityScope = animatedVisibilityScope,
                                                        ).skipToLookaheadSize(),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    val cardCell: @Composable (Anime, Modifier) -> Unit = { anime, rowModifier ->
                                        val cardState = rememberCollectionCardState(anime)

                                        // Тап по карточке — полноэкранные детали; кнопка справа-внизу — редактирование.
                                        val openDetails: () -> Unit = {
                                            performHaptic(view, Haptic.Light)
                                            collapseUpdatesToBell()
                                            navController.navigateToDetails(anime.id)
                                        }
                                        val openEdit: () -> Unit = {
                                            performHaptic(view, Haptic.Light)
                                            navController.navigateToAddEdit(anime.id)
                                        }
                                        // Горизонтальная ось отдана навигации: действия — по удержанию.
                                        val placement = remember { PlacedCoordinates() }
                                        Box(
                                            modifier = rowModifier.trackPlacement(placement).then(
                                                if (collapsingCardId == anime.id || anime.id in awaitingDeletedCards) {
                                                    Modifier.graphicsLayer { alpha = 0f }
                                                } else Modifier
                                            ),
                                        ) {
                                            with(sharedTransitionScope) {
                                                OneUiAnimeCard(
                                                    state = cardState,
                                                    animatedVisibilityScope = animatedVisibilityScope,
                                                    onClick = openDetails,
                                                    onEditClick = openEdit,
                                                    onLongClick = {
                                                        val bounds = placement.boundsInRoot() ?: return@OneUiAnimeCard
                                                        performHaptic(view, Haptic.Light)
                                                        cardMenuTarget = CardMenuTarget(
                                                            state = cardState,
                                                            isFavorite = anime.isFavorite,
                                                            boundsInRoot = bounds,
                                                        )
                                                        menuGesture.arm()
                                                        cardMenuVisible = true
                                                    },
                                                    onRatingClick = { bounds -> openRatingPicker(anime, bounds) },
                                                )
                                            }
                                        }
                                    }
                                    if (columns == 1) {
                                        items(
                                            items = collection,
                                            key = { it.id },
                                            contentType = { "anime_card" }
                                        ) { anime ->
                                            val placement = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                                            cardCell(anime, placement.padding(horizontal = 16.dp))
                                        }
                                    } else {
                                        items(
                                            items = collection.chunked(columns),
                                            key = { row -> row.first().id },
                                            contentType = { "anime_card_row" }
                                        ) { row ->
                                            Row(
                                                modifier = Modifier
                                                    .animateItem(fadeInSpec = null, fadeOutSpec = null)
                                                    .fillMaxWidth().padding(horizontal = 16.dp),
                                                horizontalArrangement = spacedBy(16.dp),
                                            ) {
                                                row.forEach { anime ->
                                                    key(anime.id) { Box(Modifier.weight(1f)) { cardCell(anime, Modifier) } }
                                                }
                                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                                            }
                                        }
                                    }
                                    if (uiState.searchQuery.isNotEmpty()) {
                                        apiSearchResultsSection(
                                            strings = strings,
                                            apiSearchModels = apiSearchModels,
                                            uiState = uiState,
                                            currentLanguage = currentLanguage,
                                            genreRepository = genreRepository,
                                            view = view,
                                            viewModel = viewModel,
                                            topPadding = 24.dp,
                                            onOpenPreview = openSearchPreview,
                                        )
                                    }
                                } else {
                                    item {
                                        // Не во весь экран: блок стоит под шапкой и рекомендациями, и центр
                                        // полной высоты уезжал под док.
                                        Box(
                                            modifier = Modifier
                                                .fillParentMaxWidth()
                                                .heightIn(min = emptyMinHeight),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            // Первый запуск — маскот здоровается; пустая папка или фильтр — пустая коробка.
                                            val firstRun = collectionEmpty == true
                                            val ru = currentLanguage == AppLanguage.RU
                                            EmptyStateView(
                                                title = when {
                                                    !firstRun -> strings.emptyTitle
                                                    ru -> "Коллекция пока пуста"
                                                    else -> "Your collection is empty"
                                                },
                                                subtitle = when {
                                                    !firstRun -> strings.emptySubtitle
                                                    ru -> "Добавь первый тайтл через поиск — и он появится здесь."
                                                    else -> "Add your first title from search — it will show up here."
                                                },
                                                scene = if (firstRun) MascotScene.Hello else MascotScene.Empty,
                                            )
                                        }
                                    }
                                }
                                item(key = "home_bottom_dock_spacer") {
                                    Spacer(Modifier.height(220.dp.step()))
                                }
                            }
                        }
                    }
                }
            }

            if (!hostedInWorkspace && !isSearchVisible && animeToDelete == null && animeToFavorite == null && !showCSheet) {
                Box(modifier = Modifier.align(Alignment.BottomCenter).zIndex(3f).navigationBarsPadding()) {
                    RecomposeIsolation {
                    AnimatedVisibility(
                        // !showRecsSheet — внутри visible, НЕ в структурном if выше: иначе
                        // размонтирование ветки инвалидирует layerBackdrop без перезаписи,
                        // и всё стекло заливается сплошным цветом (см. homeScrollBlur).
                        visible = finalDockVisible && !showRecsSheet,
                        enter = slideInVertically(
                            initialOffsetY = { it },
                            animationSpec = MotionTokens.sheetPresent()
                        ) + fadeIn(animationSpec = tween(250)),
                        exit = slideOutVertically(
                            targetOffsetY = { it },
                            animationSpec = MotionTokens.sheetDismissForced()
                        ) + fadeOut(animationSpec = tween(200))
                    ) {
                        GlassBottomNavigation(
                            backdrop = backdrop,
                            nav = navController,
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope,
                            currentLanguage = currentLanguage,
                            onShowStats = {
                                showCSheet = true
                            },
                            onShowNotifs = {},
                            onInspectClick = {
                                performHaptic(view, Haptic.Light)
                                navController.navigateToInspect()
                            },
                            onSearchClick = {
                                performHaptic(view, Haptic.Light)
                                isSearchVisible = !isSearchVisible
                                if (!isSearchVisible) {
                                    viewModel.updateSearchQuery("")
                                    focusManager.clearFocus()
                                    kbd?.hide()
                                }
                            },
                            onSettingsClick = {
                                navController.navigateToSettings()
                            },
                            isSearchActive = isSearchVisible,
                            modifier = Modifier,
                        )
                    }
                    }
                }
            }

            // Открытый поиск владеет горизонтальным жестом: ряд плашек листается вбок, и остаток флинга
            // на краю ряда не должен перелистывать страницу рабочей области под ним.
            com.example.myapplication.ui.shared.SheetGateEffect(isSearchVisible)

            AnimatedVisibility(
                visible = isSearchVisible,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 16.dp).windowInsetsPadding(WindowInsets.ime).padding(bottom = 16.dp).zIndex(10f)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    val ru = currentLanguage == AppLanguage.RU
                    val searchChips = buildList {
                        fun media(type: com.example.myapplication.data.models.MediaType, icon: Int, label: String) {
                            if (!sections.allows(type)) return
                            add(
                                SearchTypeChip(
                                    key = type.name, icon = icon, label = label,
                                    selected = !uiState.searchBooks && uiState.searchMediaTypeFilter == type,
                                    onClick = { performHaptic(view, Haptic.Light); viewModel.setSearchMediaTypeFilter(type) },
                                ),
                            )
                        }
                        media(com.example.myapplication.data.models.MediaType.ANIME, R.drawable.ph_television_simple, strings.typeAnime)
                        media(com.example.myapplication.data.models.MediaType.MOVIE, R.drawable.ph_film_slate, strings.typeMoviesPlural)
                        media(com.example.myapplication.data.models.MediaType.SERIES, R.drawable.ph_monitor_play, strings.typeSeriesPlural)
                        media(com.example.myapplication.data.models.MediaType.MANGA, R.drawable.ph_book_open, strings.typeManga)
                        // Аудиокниги: свой поиск по источникам и своя библиотека.
                        if (viewModel.canSearchBooks) add(
                            SearchTypeChip(
                                key = "books", icon = R.drawable.ph_headphones, label = if (ru) "Книги" else "Books",
                                selected = uiState.searchBooks,
                                onClick = { performHaptic(view, Haptic.Light); viewModel.setSearchBooks() },
                            ),
                        )
                        media(com.example.myapplication.data.models.MediaType.GAME, R.drawable.ph_game_controller, if (ru) "Игры" else "Games")
                    }
                    SearchTypeChips(
                        chips = searchChips,
                        backdrop = backdrop,
                        edge = 16.dp,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                    SimpGlassCard(backdrop = backdrop, shape = RoundedCornerShape(28.dp), modifier = Modifier.weight(1f).height(56.dp)) {
                        SpringyBasicTextField(
                            value = uiState.searchQuery,
                            onValueChange = {
                                viewModel.updateSearchQuery(it)
                                if (it.isNotEmpty()) performHaptic(view, Haptic.Light)
                            },
                            modifier = Modifier.fillMaxSize().focusRequester(searchFocusRequester).padding(horizontal = 20.dp),
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurface, fontFamily = SnProFamily),
                            cursorBrush = SolidColor(BrandOrange),
                            decorationBox = { innerTextField ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(imageVector = Icons.Default.Search, contentDescription = null, tint = BrandOrange)
                                    Spacer(Modifier.width(12.dp.step()))
                                    Box {
                                        if (uiState.searchQuery.isEmpty()) {
                                            Text("Search in collection...", color = MaterialTheme.colorScheme.secondary, fontSize = 16.sp, fontFamily = SnProFamily)
                                        }
                                        innerTextField()
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                kbd?.hide()
                                focusManager.clearFocus()
                            })
                        )
                    }
                    if (hostedInWorkspace && agentAvailable) {
                        Spacer(Modifier.width(10.dp.step()))
                        AgentQuickBubble(
                            backdrop = backdrop,
                            contentDescription = agentQuick.strings.quickOpen,
                            onClick = {
                                performHaptic(view, Haptic.Light)
                                viewModel.updateSearchQuery("")
                                // Каждое открытие — чистый лист: прежний разговор уже лежит в истории полного чата.
                                agentQuick.reset()
                                quickOpen = true
                            },
                        )
                    }
                    }
                }
                LaunchedEffect(Unit) {
                    searchFocusRequester.requestFocus()
                    kbd?.show()
                }
            }

            // Быстрый вопрос к ИИ: отдельное окно на весь экран (без стекла), въезжает снизу над поиском.
            // Закрыли поиск — закрылось и оно.
            LaunchedEffect(isSearchVisible) { if (!isSearchVisible) quickOpen = false }
            if (hostedInWorkspace && agentAvailable) {
                val openAgent = com.example.myapplication.agent.LocalAgentOpener.current
                AnimatedVisibility(
                    visible = quickOpen && isSearchVisible,
                    enter = slideInVertically(MotionTokens.sheetPresent()) { it } + fadeIn(),
                    exit = slideOutVertically(MotionTokens.sheetDismissForced()) { it } + fadeOut(),
                    modifier = Modifier.fillMaxSize().zIndex(12f),
                ) {
                    agentQuick.Screen(
                        onClose = { quickOpen = false },
                        onOpenFull = openAgent?.let { open ->
                            { id: String? ->
                                quickOpen = false
                                isSearchVisible = false
                                viewModel.updateSearchQuery("")
                                open(id)
                            }
                        },
                        onOpenEntry = { id ->
                            quickOpen = false
                            isSearchVisible = false
                            viewModel.updateSearchQuery("")
                            navController.navigateToDetails(id)
                        },
                    )
                }
            }

            // Скрим только для пустого поиска: у остальных оверлеев из shouldBlur есть свой.
            if (isSearchVisible && uiState.searchQuery.isBlank() && animeToDelete == null && animeToFavorite == null &&
                !showNotificationsOverlay && !showSortOverlay && !uiState.isGenreFilterVisible && !showCSheet &&
                !showMediaTypeFilterOverlay && !listSyncUi.isRunning && cardMenuTarget == null && !notificationCenterOpen
            ) {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    focusManager.clearFocus()
                    if (isSearchVisible) {
                        viewModel.updateSearchQuery("")
                    }
                    isSearchVisible = false
                    kbd?.hide()
                }.zIndex(2f))
            }

            if (animeToDelete != null) {
                AnimeListMenuSheet(
                    anime = animeToDelete!!,
                    confirmMode = AnimeMenuConfirmMode.DELETE,
                    modifier = Modifier.zIndex(50f),
                    strings = strings,
                    language = currentLanguage,
                    getImgPath = { viewModel.getImgPath(it) },
                    onEvent = { event ->
                        when (event) {
                            is AnimeMenuEvent.OnConfirm -> confirmedMenuDeleteId = animeToDelete?.id
                            is AnimeMenuEvent.OnCancel -> { }
                        }
                    },
                    onDismiss = {
                        animeToDelete = null
                        val confirmed = confirmedMenuDeleteId
                        if (confirmed != null && cardMenuTarget?.state?.id == confirmed) {
                            collapsingCardId = confirmed
                        } else {
                            commitMenuDeletion()
                            cardMenuVisible = false
                        }
                    }
                )
            }
            if (animeToFavorite != null) {
                AnimeListMenuSheet(
                    anime = animeToFavorite!!,
                    confirmMode = if (animeToFavorite!!.isFavorite) {
                        AnimeMenuConfirmMode.REMOVE_FROM_FAVORITE
                    } else {
                        AnimeMenuConfirmMode.ADD_TO_FAVORITE
                    },
                    strings = strings,
                    language = currentLanguage,
                    getImgPath = { viewModel.getImgPath(it) },
                    onEvent = { event ->
                        when (event) {
                            is AnimeMenuEvent.OnConfirm -> viewModel.toggleFavorite(animeToFavorite!!.id)
                            is AnimeMenuEvent.OnCancel -> { }
                        }
                    },
                    onDismiss = { animeToFavorite = null }
                )
            }

            // Появление и уход по спеке движения: оболочка — пружиной из 0.92 (точка исхода — сама
            // кнопка), свет — короткими кривыми; уход быстрее входа и без отскока.
            RecomposeIsolation {
            AnimatedVisibility(
                visible = showScrollToTop && !isSearchVisible && animeToDelete == null && animeToFavorite == null,
                enter = fadeIn(tween(MotionTokens.EaseEnterMillis, easing = MotionTokens.EaseEnter)) +
                    scaleIn(MotionTokens.springSurface(), initialScale = 0.92f),
                exit = fadeOut(tween(MotionTokens.EaseExitMillis, easing = MotionTokens.EaseExit)) +
                    scaleOut(MotionTokens.springExit(), targetScale = 0.92f),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 24.dp)
                    // Подъём вслед за доком — сдвигом в раскладке, а не отступом: отступ читался
                    // в композиции и пересобирал главную на каждом кадре анимации дока.
                    .offset { IntOffset(0, -scrollToTopLift.value.dp.roundToPx()) }
                    .zIndex(1f)
            ) {
                val onScrollToTop = {
                    performHaptic(view, Haptic.Light)
                    scope.launch { listState.animateScrollToItem(0) }
                    Unit
                }
                if (LocalModernUi.current) {
                    // Тот же матовый материал, что у дока и круглой кнопки поиска рядом с ним:
                    // жидкое стекло с бликом здесь выглядело чужим среди матовых поверхностей.
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .frostedGlass(backdrop = backdrop, shape = CircleShape, material = FrostedMaterials.dock())
                            .clickable(onClick = onScrollToTop),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = "Up",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                } else {
                    SimpGlassCard(
                        backdrop = backdrop,
                        shape = CircleShape,
                        modifier = Modifier.size(44.dp).clickable(onClick = onScrollToTop)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowUp,
                            contentDescription = "Up",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            }

            // Поверх scrim/blur оверлеев: TopBar-кнопки и Glass dock остаются чёткими
            // Быстрый вопрос уводит верхний док за край: смещением, а не снятием узла, иначе стекло под ним потеряет запись фона.
            Box(modifier = Modifier.fillMaxSize().zIndex(30f).offset { IntOffset(0, -(quickHide * 260.dp.toPx()).roundToInt()) }) {
                RecomposeIsolation {
                if (!isHeaderFloating) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(top = 20.dp, bottom = 8.dp)
                            .padding(horizontal = 24.dp)
                    ) {
                        if (hostedInWorkspace) {
                            // Колокольчик в развёрнутой шапке — обычная кнопка, как его соседи.
                            NotificationBellButton(
                                count = uiState.updates.size,
                                glass = false,
                                backdrop = backdrop,
                                anchor = bellAnchor,
                                contentDescription = notificationStrings.bell,
                                onClick = openNotificationCenter,
                                size = 48.dp,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(end = if (newDesign) 48.dp else 96.dp),
                            )
                        }
                        WorkspaceSortNotificationActions(
                            hasActiveFilter = uiState.libraryFilter.isActive,
                            showMediaTypeFilter = !newDesign,
                            strings = strings,
                            filterSelectedTags = uiState.filterTags,
                            updatesCount = uiState.updates.size,
                            onOpenSort = openWorkspaceSort,
                            onOpenNotifications = openWorkspaceNotifications,
                            onOpenMediaTypeFilter = openMediaTypeFilter,
                            dockButtonBackground = Color.Transparent,
                            useDockSizing = false,
                            modifier = Modifier.align(Alignment.CenterEnd),
                            // Та же средняя кнопка, что и у плавающего дока ниже: это два вида
                            // ОДНОЙ шапки (список вверху / список прокручен), и разъезжаться
                            // они не должны — иначе статистика видна только в одном из них.
                            middleAction = if (hostedInWorkspace) {
                                TopDockMiddleAction.STATS
                            } else {
                                TopDockMiddleAction.SYNC_PANEL
                            },
                            onOpenStats = {
                                performHaptic(view, Haptic.Light)
                                showCSheet = true
                            },
                            // В объединённом режиме статистика и синхронизация уехали в меню
                            // нижнего дока — верхнему остаются сортировка и тип контента.
                            showMiddleAction = !mergedDockMode,
                        )
                    }
                }
                Box(modifier = Modifier.align(Alignment.TopEnd).padding(end = 16.dp)) {
                    GlassActionDock(
                        backdrop = backdrop,
                        onSurfaceReady = { backdropRedraw.intValue++ },
                        isFloating = isHeaderFloating,
                        strings = strings,
                        filterSelectedTags = uiState.filterTags,
                        updates = uiState.updates,
                        onOpenSort = openWorkspaceSort,
                        onOpenNotifications = openWorkspaceNotifications,
                        onOpenMediaTypeFilter = openMediaTypeFilter,
                        modifier = Modifier.padding(top = 12.dp).testTag("home_top_dock"),
                        // В рабочей области середина верхнего дока — статистика: панель
                        // подключения оттуда уехала отдельным пунктом в настройки.
                        middleAction = if (hostedInWorkspace) {
                            TopDockMiddleAction.STATS
                        } else {
                            TopDockMiddleAction.SYNC_PANEL
                        },
                        onOpenStats = {
                            performHaptic(view, Haptic.Light)
                            showCSheet = true
                        },
                        showMiddleAction = !mergedDockMode,
                        // Колокольчик — отдельной каплей слева от капсулы, не внутри неё.
                        leading = if (hostedInWorkspace) {
                            {
                                NotificationBellButton(
                                    count = uiState.updates.size,
                                    glass = true,
                                    backdrop = backdrop,
                                    anchor = bellAnchor,
                                    contentDescription = notificationStrings.bell,
                                    onClick = openNotificationCenter,
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
                }
            }

            // iOS-стиль: пуш-стопка обновлений серий у верхней кромки главного экрана,
            // поверх всего. Пропадает, когда пользователь разобрал все карточки. В новом
            // интерфейсе — ещё и когда схлопнулась в колокольчик.
            val coverPaths by viewModel.coverPaths.collectAsStateWithLifecycle()
            if (uiState.updates.isNotEmpty() && !(hostedInWorkspace && updateStackGone)) {
                EpisodeUpdateStack(
                    updates = uiState.updates,
                    coverPathFor = { animeId ->
                        coverPaths[animeId]
                    },
                    episodeLabelFor = updateEpisodeLabel,
                    onOpen = { update ->
                        performHaptic(view, Haptic.Light)
                        collapseUpdatesToBell()
                        // Открытое уведомление прочитано — как в системной шторке.
                        viewModel.dismissUpdate(update, ctx)
                        navController.navigateToDetails(update.animeId)
                    },
                    // Отклик — в момент решения внутри стопки, здесь только запись.
                    onDismiss = { update ->
                        viewModel.dismissUpdate(update, ctx)
                    },
                    backdrop = backdrop,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .zIndex(40f)
                        .statusBarsPadding()
                        .padding(top = 8.dp, start = 12.dp, end = 12.dp),
                    collapsing = hostedInWorkspace && notificationTray.collapsed,
                    collapseTarget = { bellAnchor.center },
                    onCollapsed = { updateStackGone = true },
                )
            }

            if (hostedInWorkspace) {
                NotificationCenter(
                    open = notificationCenterOpen,
                    updates = uiState.updates,
                    coverPathFor = { animeId ->
                        coverPaths[animeId]
                    },
                    episodeLabelFor = updateEpisodeLabel,
                    bellCenter = { bellAnchor.center },
                    backdrop = backdrop,
                    strings = notificationStrings,
                    onOpenUpdate = { update ->
                        performHaptic(view, Haptic.Light)
                        notificationCenterOpen = false
                        // Открытое уведомление прочитано — как в системной шторке.
                        viewModel.dismissUpdate(update, ctx)
                        navController.navigateToDetails(update.animeId)
                    },
                    onDismissUpdate = { update ->
                        viewModel.dismissUpdate(update, ctx)
                    },
                    onClearAll = {
                        performHaptic(view, Haptic.Success)
                        viewModel.markAllUpdatesRead(uiState.updates, ctx)
                        notificationCenterOpen = false
                    },
                    onClose = { notificationCenterOpen = false },
                    // ПОД слоем верхнего дока (zIndex 30): затемнение и размытие фона не должны
                    // касаться дока и колокольчика — они остаются чёткими, колокольчик закрывает панель.
                    modifier = Modifier.zIndex(29f),
                )
            }

            // Контекстное меню карточки — поверх всего содержимого главной. Блюр фона делает
            // homeScrollBlur (cardMenuTarget входит в shouldBlur), здесь только затемнение,
            // поднятая копия карточки и ряд действий.
            cardMenuTarget?.let { target ->
                // «Назад» закрывает меню, а не приложение. Стоит здесь, а не наверху экрана: зарегистрированный
                // при открытии меню обработчик получает «назад» раньше остальных (поиска, например).
                BackHandler(enabled = cardMenuVisible && animeToDelete == null) {
                    if (collapsingCardId == null) cardMenuVisible = false
                }
                val systemBars = WindowInsets.systemBars.asPaddingValues()
                CardActionMenuOverlay(
                    target = target,
                    visible = cardMenuVisible,
                    backdrop = backdrop,
                    // Ряд кнопок не должен уезжать под док рабочей области и нав-бар.
                    bottomInset = systemBars.calculateBottomPadding() + 100.dp,
                    topInset = systemBars.calculateTopPadding() + 8.dp,
                    onDismiss = {
                        if (collapsingCardId == null && animeToDelete == null) cardMenuVisible = false
                    },
                    onClosed = {
                        if (collapsingCardId != null) commitMenuDeletion()
                        cardMenuTarget = null
                        collapsingCardId = null
                    },
                    onToggleFavorite = {
                        performHaptic(view, Haptic.Light)
                        animeToFavorite = list.firstOrNull { it.id == target.state.id }
                        cardMenuVisible = false
                    },
                    onDelete = {
                        performHaptic(view, Haptic.Warning)
                        animeToDelete = list.firstOrNull { it.id == target.state.id }
                        if (animeToDelete == null) cardMenuVisible = false
                    },
                    onEdit = {
                        performHaptic(view, Haptic.Light)
                        cardMenuVisible = false
                        navController.navigateToAddEdit(target.state.id)
                    },
                    onDetails = {
                        performHaptic(view, Haptic.Light)
                        cardMenuVisible = false
                        navController.navigateToDetails(target.state.id)
                    },
                    gesture = menuGesture,
                    deleting = collapsingCardId == target.state.id,
                    onDeleteAnimationFinished = { cardMenuVisible = false },
                    modifier = Modifier.zIndex(50f),
                )
            }

            // Окно оценки по тапу на рейтинг карточки. Живой бабл: палец ставит значение на треке
            // внизу, отпускание сохраняет и втягивает бабл обратно в чип; тап мимо и «назад» —
            // закрытие без сохранения.
            RatingOverlayHost(
                state = ratingPickerSlider,
                ru = currentLanguage == AppLanguage.RU,
                shown = ratingPickerShown,
                onCommitted = { value ->
                    ratingPickerId?.let { viewModel.setRating(it, value) }
                    ratingPickerShown = false
                },
                onOutsideTap = { ratingPickerShown = false },
                modifier = Modifier.zIndex(60f),
            )
        }

        if (showRecsSheet) {
            RecommendationsSheet(
                state = recsState,
                strings = recsStrings,
                language = currentLanguage,
                genreRepository = genreRepository,
                onAdd = { item -> recommendationsViewModel.addToCollection(item) },
                onRate = { item, verdict -> recommendationsViewModel.rate(item, verdict) },
                onUndoRate = { item -> recommendationsViewModel.undoRate(item) },
                onLoadMore = { recommendationsViewModel.loadMore() },
                onDismiss = {
                    showRecsSheet = false
                    recommendationsViewModel.onSheetClosed()
                },
            )
        }

        // Единое восстановление стекла после закрытия ЛЮБОГО оверлея над доком (не только
        // рекомендаций): новое меню покрывается автоматически, если добавлено в этот признак.
        // См. GlassBackdropRecovery.
        GlassBackdropRecovery(
            overlayActive = shouldBlur || anyHomeSheetOpen || showRecsSheet ||
                animeToDelete != null || animeToFavorite != null || isSearchVisible,
            // Обе анимации живут на ПРЕДКАХ layerBackdrop (homeScrollBlur и graphicsLayer со
            // «вдавливанием»), поэтому перезаписывать стекло раньше их конца бессмысленно.
            effectsSettled = effectsSettled,
            onRedraw = { backdropRedraw.intValue++ },
        )

        if (showCSheet) {
            LaunchedEffect(showCSheet) {
                viewModel.loadStatsAnimeList()
            }
            StatsOverlay(
                animeList = uiState.statsAnimeList,
                strings = getStrings(currentLanguage),
                appLanguage = currentLanguage,
                footerPhrase = uiState.statsFooterPhrase,
                onDismiss = { showCSheet = false }
            )
        }
        }
    }
}

/**
 * Блюр фона при открытых оверлеях. Важно: graphicsLayer-узел НЕ добавляется/не удаляется по
 * blur==0 — иначе при закрытии меню структурная смена цепочки инвалидирует дочерний
 * `layerBackdrop` (тот, что сэмплит док), и док заливается сплошным фоном вместо стекла до
 * первого скролла. Держим узел стабильным и просто гасим renderEffect в null.
 */
private fun Modifier.homeScrollBlur(blur: () -> Dp): Modifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        this.graphicsLayer {
            val px = blur().toPx()
            renderEffect = if (px > 0f) {
                RenderEffect.createBlurEffect(px, px, Shader.TileMode.CLAMP).asComposeRenderEffect()
            } else {
                null
            }
            clip = px > 0f
        }
    } else {
        this
    }

private fun LazyListScope.apiSearchResultsSection(
    strings: UiStrings,
    apiSearchModels: List<ApiSearchUiModel>,
    uiState: HomeUiState,
    currentLanguage: AppLanguage,
    genreRepository: GenreRepository,
    view: android.view.View,
    viewModel: HomeViewModel,
    topPadding: Dp,
    /** Тап по результату открывает «Детали из поиска» (dev-флаг); null — тап ничего не делает. */
    onOpenPreview: ((ApiSearchResult) -> Unit)? = null,
) {
    item {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = topPadding, bottom = 12.dp, start = 16.dp, end = 16.dp)
        ) {
            if (LocalNewDesign.current) {
                SoftSectionTitle(
                    strings.externalResults.sentenceCase(),
                    Modifier.padding(horizontal = 4.dp),
                    count = apiSearchModels.size.takeIf { it > 0 },
                )
                return@Column
            }
            Text(
                text = strings.externalResults,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontFamily = SnProFamily
                ),
                color = MaterialTheme.colorScheme.primary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = strings.apiSearch,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = SnProFamily
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${apiSearchModels.size} ${strings.viaApi}",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = SnProFamily
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
    if (uiState.apiSearchLoading) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(32.dp),
                    strokeWidth = 2.dp
                )
            }
        }
    }
    uiState.apiSearchError?.let { err ->
        item {
            Text(
                text = err,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(16.dp)
            )
        }
    }
    items(
        // Повторный ключ роняет LazyColumn: фильм и сериал TMDB могут делить числовой id.
        items = apiSearchModels.distinctBy { it.result.listKey },
        key = { it.result.listKey },
        contentType = { "api_card" }
    ) { uiModel ->
        val result = uiModel.result
        val key = result.listKey
        val isLoading = uiState.addingFromApiId == key
        val apiGenres = remember(result.genres, currentLanguage) {
            persistentListOf(
                *result.genres.take(3)
                    .map { genreRepository.getLabel(it, currentLanguage) }
                    .toTypedArray()
            )
        }
        ApiSearchResultCard(
            result = result,
            isAdded = uiModel.isAdded,
            isLoading = isLoading,
            onAddClick = {
                performHaptic(view, Haptic.Light)
                viewModel.addFromApi(result)
            },
            modifier = Modifier.padding(horizontal = 16.dp),
            displayGenres = apiGenres,
            onClick = if (onOpenPreview != null && result.categoryType != BOOK_CATEGORY) {
                {
                    performHaptic(view, Haptic.Light)
                    onOpenPreview(result)
                }
            } else null,
            addLabel = strings.addButton,
            addedLabel = strings.addedButton,
            announcedLabel = if (currentLanguage == AppLanguage.RU) "Анонс" else "Announced",
            mediaTypeLabel = if (result.categoryType == BOOK_CATEGORY) {
                if (currentLanguage == AppLanguage.RU) "Аудиокнига" else "Audiobook"
            } else when (
                // Вкладка «TV Series» отдаёт и фильмы: значок берётся из типа самой записи, а не из выбранной вкладки.
                com.example.myapplication.data.models.MediaType.fromCategoryType(result.categoryType) ?: uiState.searchMediaTypeFilter
            ) {
                com.example.myapplication.data.models.MediaType.ANIME -> strings.typeAnime
                com.example.myapplication.data.models.MediaType.MANGA -> strings.typeManga
                com.example.myapplication.data.models.MediaType.MOVIE -> strings.typeMovie
                com.example.myapplication.data.models.MediaType.SERIES -> strings.typeSeries
                com.example.myapplication.data.models.MediaType.GAME -> if (currentLanguage == AppLanguage.RU) "Игра" else "Game"
            }
        )
    }
}


/**
 * Какой бар показать на карточке:
 *  1. пользователь читает мангу — бар чтения по главам, брендовый оранжевый, «12 / 60 ch.»;
 *  2. сезон выходит прямо сейчас и вышло не меньше серий, чем посмотрено (в том же сезоне) —
 *     бар выхода серий, фиолетовый, «S5 4 / 14 ep.»; так же, если смотреть ещё нечего;
 *  3. пользователь смотрит (есть сохранённая позиция хотя бы в одной серии) — бар просмотра,
 *     брендовый оранжевый, «62 / 80 ep.»: сезон закончился или зритель отстал на сезон назад;
 *  4. иначе закрытый снимок выхода («сезон вышел полностью») — как раньше;
 *  5. иначе бара нет.
 *
 * Чтение — в приоритете над всем: это факт активности в приложении, а не догадка по числам.
 * Между выходом и просмотром решает сравнение: пока вышло ≥ просмотренного, важнее, сколько
 * серий уже есть; просмотр показывается, когда выход ничего не говорит (сезон закрыт) или
 * сравнивать не с чем (смотрят другой сезон). Один тайтл не бывает одновременно читаемым и
 * смотримым: прогресс чтения есть только у манги с подтверждённой привязкой.
 */
@Composable
private fun rememberCardProgress(
    layout: com.example.myapplication.domain.seasons.SeasonEpisodesEntry?,
    storedEpisodes: Int,
    watched: com.example.myapplication.media.progress.PlaybackEpisodeKey?,
    airing: com.example.myapplication.data.models.AiringProgress?,
    reading: com.example.myapplication.manga.domain.MangaReadingSummary?,
): AiringCardInfo? = remember(layout, storedEpisodes, watched, airing, reading) {
    computeCardProgress(layout, storedEpisodes, watched, airing, reading)
}

/**
 * Отдельная область перекомпоновки. `Box`/`Column` инлайновые и своей области не создают:
 * состояние, прочитанное в их содержимом, пересобирает весь [HomeScreen]. Составная лямбда,
 * переданная в не-инлайновую функцию, перезапускается сама по себе.
 */
@Composable
private fun RecomposeIsolation(content: @Composable () -> Unit) = content()
