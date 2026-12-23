package com.example.myapplication.ui.details

import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.Velocity
import com.phnem.vetro.R
import com.example.myapplication.ui.redesign.CollapsedTitleBar
import com.example.myapplication.ui.redesign.RedesignDetailsPage
import com.example.myapplication.ui.shared.LocalNewDesign
import com.example.myapplication.ui.shared.mininotif.MiniNotif
import com.example.myapplication.ui.shared.theme.IosScroll
import com.example.myapplication.ui.shared.theme.iosOverscrollFactory
import androidx.compose.foundation.LocalOverscrollFactory
import com.example.myapplication.ui.shared.glassControl
import com.example.myapplication.ui.shared.StatusBarIconsOverArt
import androidx.compose.ui.platform.LocalDensity
import com.example.myapplication.ui.shared.LocalModernUi
import com.example.myapplication.ui.home.cardmenu.ActionMenuGesture
import com.example.myapplication.ui.home.cardmenu.collectionGestures
import androidx.compose.material.icons.rounded.CheckCircleOutline
import android.graphics.BitmapFactory

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Comment
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircleFilled
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import com.example.myapplication.media.progress.TitleTracking
import com.example.myapplication.data.models.RatingScale
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import com.example.myapplication.audiobooks.ui.MiniPlayerClearance
import androidx.activity.compose.BackHandler
import com.example.myapplication.ui.shared.components.BellButton
import com.example.myapplication.ui.shared.components.IosSheetScaffold
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.palette.graphics.Palette
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.myapplication.domain.seasons.shortLabel
import com.example.myapplication.data.models.Anime
import com.example.myapplication.data.models.MediaType
import com.example.myapplication.data.models.WatchStatus
import com.example.myapplication.manga.ui.MangaChaptersPage
import com.example.myapplication.manga.ui.rememberMangaContinueReading
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.example.myapplication.network.AppLanguage
import com.example.myapplication.ui.shared.GlassPreset
import com.example.myapplication.ui.shared.adaptiveGlassBackdrop
import com.example.myapplication.ui.shared.rememberAdaptiveGlassEffects
import com.example.myapplication.ui.home.cardmenu.ActionMenuItem
import com.example.myapplication.ui.home.cardmenu.ActionMenuOverlay
import com.example.myapplication.ui.shared.components.rating.RatingOverlayHost
import com.example.myapplication.ui.shared.theme.OverlayThemeTokens
import com.example.myapplication.ui.shared.components.rating.RatingSliderState
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.components.GrabberHandle
import com.example.myapplication.ui.shared.components.accent
import com.example.myapplication.ui.shared.components.icon
import com.example.myapplication.ui.shared.theme.BrandOrangeBright
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.utils.Haptic
import com.example.myapplication.utils.performHaptic
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Полноэкранные детали тайтла — NavHost destination (DetailsRoute). Две страницы в
 * [HorizontalPager] со свайпом влево/вправо: «Детали» (постер-hero, мета, описание) и
 * «Серии» (сезоны и серии со стримом и загрузкой, см. [ModernDetailsEpisodesPage]).
 * Внизу — стеклянный мини-док в духе главного дока, но компактный: активная вкладка
 * раскрывается с подписью, неактивная сворачивается до иконки.
 */
@Composable
fun DetailsScreen(
    navController: NavController,
    animeId: String,
    openEpisodes: Boolean = false,
    modifier: Modifier = Modifier,
    viewModel: DetailsViewModel = koinViewModel(key = animeId) { parametersOf(animeId) },
) {
    val exteraBack = com.example.myapplication.ui.shared.back.rememberExteraBackAction { navController.popBackStack() }
    val anime by viewModel.currentAnime.collectAsStateWithLifecycle()
    val language by viewModel.currentLanguage.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val webLinks by viewModel.webLinks.collectAsStateWithLifecycle()
    val seasons by viewModel.seasons.collectAsStateWithLifecycle()
    val enrichment by viewModel.enrichment.collectAsStateWithLifecycle()
    val watchStatus by viewModel.effectiveWatchStatus.collectAsStateWithLifecycle()
    val tracking by viewModel.tracking.collectAsStateWithLifecycle()
    val notificationsOn by viewModel.notificationsOn.collectAsStateWithLifecycle()
    val cardComment by viewModel.cardComment.collectAsStateWithLifecycle()
    val reviewsState by viewModel.reviewsState.collectAsStateWithLifecycle()
    val shareOffer by viewModel.shareOffer.collectAsStateWithLifecycle()
    val isDark = isAppInDarkTheme()

    val current = anime
    if (current == null) {
        LaunchedEffect(Unit) { navController.popBackStack() }
        return
    }

    // Ответы на действия меню «⋯» (просмотрено / обложка / источник неверен).
    val appContext = LocalContext.current.applicationContext
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { text ->
            MiniNotif.show(appContext, text)
        }
    }

    val screenBg = MaterialTheme.colorScheme.background
    val backdrop = rememberLayerBackdrop {
        drawRect(screenBg)
        drawContent()
    }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    // У игры нет ни серий, ни глав: одна страница, без дока, меню серий и плеера.
    val isGame = current.mediaType == MediaType.GAME
    val menuGesture = if (current.mediaType != MediaType.MANGA && !isGame) remember(view) {
        ActionMenuGesture { performHaptic(view, Haptic.Tick) }
    } else null
    var selectedEpisodes by remember(current.id) { mutableStateOf(emptySet<EpisodeKey>()) }
    val selectingEpisodes = selectedEpisodes.isNotEmpty()
    fun toggleEpisodeSelection(key: EpisodeKey) {
        performHaptic(view, Haptic.Tick)
        selectedEpisodes = if (key in selectedEpisodes) selectedEpisodes - key else selectedEpisodes + key
    }
    // Удержание на серии или сезоне: поднятая строка с круглыми кнопками (оценка / не смотрел /
    // смотрел). Отдельный признак видимости — оверлей обязан доиграть уход, см. ActionMenuOverlay.
    var episodeMenu by remember { mutableStateOf<EpisodeMenuRequest?>(null) }
    var episodeMenuVisible by remember { mutableStateOf(false) }
    var qualityAnchor by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    // Карточка «Что я смотрю» и комментарий к ней. Комментарий лежит в хранилище (viewModel.cardComment):
    // его показывают и пузырь на карточке, и отдельная секция на странице «Детали».
    var showCardSheet by remember { mutableStateOf(false) }
    var showCommentSheet by remember { mutableStateOf(false) }
    // Комментарий открыт из пузыря в шапке — после ввода показываем карточку; из секции — просто правим.
    var commentReturnsToCard by remember { mutableStateOf(false) }
    var showDeleteComment by remember { mutableStateOf(false) }
    // Удаление подтверждено: секция наливается красным и улетает, потом комментарий стирается.
    var commentLeaving by remember { mutableStateOf(false) }
    // Удаление уже подтверждено: уход с экрана во время вылета секции не должен его отменить.
    DisposableEffect(Unit) {
        onDispose { if (commentLeaving) viewModel.deleteCardComment() }
    }
    // Бабл оценки по звёздочке меню. Живой: палец ставит значение, отпускание сохраняет; тап мимо
    // и «назад» закрывают без сохранения. Рисуется ниже, последним ребёнком корня — поверх дока.
    val episodeRatingSlider = remember { RatingSliderState(0f) }
    var episodeRatingShown by remember { mutableStateOf(false) }
    var episodeRatingCommit by remember { mutableStateOf<((Float) -> Unit)?>(null) }
    BackHandler(enabled = selectingEpisodes && !episodeRatingShown) { selectedEpisodes = emptySet() }
    BackHandler(enabled = episodeMenuVisible) { episodeMenuVisible = false }
    val pagerState = rememberPagerState(
        initialPage = if (openEpisodes && !isGame) 1 else 0,
        pageCount = { if (isGame) 1 else 2 },
    )
    // Значки статус-бара белые, пока под ним арт страницы «Детали»; на странице серий и когда
    // лист наехал на арт — по теме.
    var heroUnderStatusBar by remember { mutableStateOf(true) }
    // Новый дизайн: крупное название уехало под кнопки, его место занимает компактная шапка.
    val newDesign = LocalNewDesign.current
    var titleCollapsed by remember(newDesign) { mutableStateOf(false) }
    // Шторка, открытая внутри страницы пейджера (расширения Mihon), лежит слоем ниже кнопок и дока
    // этого экрана: на время её показа они прячутся.
    var pageSheetOpen by remember { mutableStateOf(false) }
    val statusBarOverArt by remember {
        derivedStateOf { pagerState.currentPage == 0 && heroUnderStatusBar }
    }
    StatusBarIconsOverArt(statusBarOverArt)

    val displayTitle = when (language) {
        AppLanguage.EN -> current.titleEn?.takeIf { it.isNotBlank() } ?: current.title
        AppLanguage.RU -> current.titleRu?.takeIf { it.isNotBlank() } ?: current.title
    }
    // Аниме без единого id, по названию которого ничего не нашлось: предлагаем выбрать тайтл прямо тут.
    val unfindable = current.mediaType == MediaType.ANIME &&
        current.anilistId == null && current.malId == null && current.shikimoriId == null &&
        (uiState is DetailsUiState.Error || uiState is DetailsUiState.MissingEnglishTitle)
    val onFindTitle: (() -> Unit)? = if (unfindable) viewModel::openSourcePicker else null
    val episodeAnime = remember(current, displayTitle) {
        current.copy(title = displayTitle)
    }
    // У манги вторая страница — главы из движка манги, а не серии: разный источник и разный ридер.
    val isManga = current.mediaType == MediaType.MANGA
    // У манги вторая страница — главы, серийный VM ей не нужен: раньше он создавался и для неё,
    // сканировал «скачанные серии» и грузил обложки серий впустую.
    val episodeMenuViewModel: EpisodeMenuViewModel? = if (isManga || isGame) {
        null
    } else {
        // Ключ включает привязку к каталогам: после «Источник неверен» или дозагрузки ID (KP/IMDb/TMDB)
        // меню серий должно искать источники просмотра уже по актуальным данным тайтла.
        koinViewModel(
            key = "episode_menu_${current.id}_${current.anilistId}_${current.malId}_${current.kinopoiskId}_${current.imdbId}_${current.tmdbId}_${current.titleEn}_${current.titleRu}",
        ) { parametersOf(episodeAnime) }
    }


    fun openEpisodes() {
        scope.launch {
            pagerState.animateScrollToPage(1, animationSpec = MotionTokens.sheetPresent())
        }
    }

    val picker by viewModel.picker.collectAsStateWithLifecycle()
    var retainedPicker by remember { mutableStateOf<DetailsPickerState>(DetailsPickerState.None) }
    SideEffect { if (picker != DetailsPickerState.None) retainedPicker = picker }
    val displayedPicker = if (picker != DetailsPickerState.None) picker else retainedPicker
    BackHandler(enabled = picker != DetailsPickerState.None, onBack = viewModel::dismissPicker)

    IosSheetScaffold(
        sheetVisible = picker != DetailsPickerState.None,
        onDismiss = viewModel::dismissPicker,
        modifier = modifier,
        sheetHeightFraction = null,
        // Цвета полей берём с реальной страницы: здесь фон зависит от обложки и прокрутки.
        edgeContentLayer = backdrop.graphicsLayer,
        content = {
            Box(modifier = Modifier.fillMaxSize().background(screenBg).collectionGestures(menuGesture)) {
                // Обе страницы лежат под layerBackdrop — стеклянные кнопка «назад» и мини-док
                // преломляют живой контент. Узел с layerBackdrop никогда не размонтируется.
                Box(modifier = Modifier.fillMaxSize().layerBackdrop(backdrop)) {
                    HorizontalPager(
                        flingBehavior = IosScroll.pagerFlingBehavior(pagerState),
                        // Резинка на краях у страниц читается как дёрганье (см. IosScroll.pagerFlingBehavior).
                        overscrollEffect = null,
                        state = pagerState,
                        userScrollEnabled = !selectingEpisodes,
                        // Свайп вправо со страницы «Детали» — назад на главную (как в iOS, от любой точки).
                        modifier = Modifier.fillMaxSize().detailsSwipeBack(
                            pagerState,
                            enabled = !com.example.myapplication.ui.shared.SheetGate.anyOpen &&
                                !selectingEpisodes && !episodeMenuVisible,
                        ),
                        beyondViewportPageCount = 1,
                    ) { page ->
                        when (page) {
                            0 -> DetailsInfoPage(
                                anime = current.copy(rating = tracking.rating(current.rating)),
                                displayTitle = displayTitle,
                                uiState = uiState,
                                language = language,
                                isDark = isDark,
                                imgPath = viewModel.getImgPath(current.imageFileName),
                                webLinks = webLinks,
                                seasons = seasons,
                                enrichment = enrichment,
                                onReleaseElapsed = viewModel::onReleaseElapsed,
                                onWatch = {
                                    performHaptic(view, Haptic.Light)
                                    openEpisodes()
                                },
                                onDownload = {
                                    performHaptic(view, Haptic.Light)
                                    openEpisodes()
                                },
                                onToggleFavorite = {
                                    performHaptic(view, if (current.isFavorite) Haptic.Light else Haptic.Success)
                                    viewModel.toggleFavorite()
                                },
                                onOpenSeason = {
                                    performHaptic(view, Haptic.Light)
                                    openEpisodes()
                                },
                                onOpenStatus = {
                                    performHaptic(view, Haptic.Light)
                                    viewModel.openStatusPicker()
                                },
                                watchStatus = watchStatus,
                                tracking = tracking,
                                onOpenRatingMode = viewModel::openRatingModePicker,
                                onOpenDateMode = viewModel::openDateModePicker,
                                notificationsOn = notificationsOn,
                                onNotificationsChange = viewModel::setNotificationsOn,
                                cardComment = cardComment,
                                cardCommentLeaving = commentLeaving,
                                onEditCardComment = {
                                    performHaptic(view, Haptic.Light)
                                    commentReturnsToCard = false
                                    showCommentSheet = true
                                },
                                onAskDeleteCardComment = {
                                    performHaptic(view, Haptic.Light)
                                    showDeleteComment = true
                                },
                                onCardCommentLeft = {
                                    viewModel.deleteCardComment()
                                    commentLeaving = false
                                },
                                reviewsState = reviewsState,
                                onLoadMoreReviews = viewModel::loadMoreReviews,
                                onHeroUnderStatusBar = { heroUnderStatusBar = it },
                                onTitleCollapsed = { titleCollapsed = it },
                                onFindTitle = onFindTitle,
                            )

                            else -> if (isManga) MangaChaptersPage(
                                onSheetOpenChange = { pageSheetOpen = it },
                                animeId = current.id,
                                animeTitle = displayTitle,
                                animeTitleEn = current.titleEn,
                                language = language,
                                // Отступ под шапку страница накладывает сама — на СОДЕРЖИМОЕ, не на фон.
                                // Снаружи он ужимал и фон тоже, и над градиентом оставалась чёрная полоса
                                // корневого экрана.
                                modifier = Modifier.fillMaxSize(),
                            ) else ModernDetailsEpisodesPage(
                                animeId = current.id,
                                animeTitle = displayTitle,
                                animeTitleRu = current.titleRu,
                                animeTitleEn = current.titleEn,
                                malId = current.malId,
                                anilistId = current.anilistId,
                                language = language,
                                isDark = isDark,
                                seasons = seasons,
                                fallbackEpisodes = current.episodes,
                                notYetReleased = com.example.myapplication.ui.home.isNotYetReleased(
                                    (uiState as? DetailsUiState.Success)?.details?.status,
                                ),
                                releaseYear = current.releaseYear,
                                onFindTitle = onFindTitle,
                                posterPath = viewModel.getImgPath(current.imageFileName),
                                viewModel = checkNotNull(episodeMenuViewModel),
                                selectedEpisodes = selectedEpisodes,
                                onToggleEpisode = ::toggleEpisodeSelection,
                                onQualityAnchorChanged = { qualityAnchor = it },
                                onOpenRowMenu = { request ->
                                    menuGesture?.arm()
                                    episodeMenu = request
                                    episodeMenuVisible = true
                                },
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = !pageSheetOpen,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize().zIndex(4f),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        DetailsGlassBackButton(
                            backdrop = backdrop,
                            isDark = isDark,
                            onClick = {
                                if (selectingEpisodes) selectedEpisodes = emptySet()
                                else exteraBack()
                            },
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .statusBarsPadding()
                                .padding(top = 12.dp, start = 16.dp)
                                .zIndex(4f),
                        )

                        // Каталоги аниме (обложки, id, «просмотрено» по сериям) манге не нужны: у неё в меню
                        // остаётся только секретная папка.
                        val isSecret by viewModel.isSecret.collectAsStateWithLifecycle()
                        if (!selectingEpisodes) DetailsOverflowMenu(
                            backdrop = backdrop,
                            isDark = isDark,
                            ru = language == AppLanguage.RU,
                            onMarkWatched = viewModel::markWatched,
                            onChangeCover = viewModel::openCoverPicker,
                            onWrongSource = viewModel::openSourcePicker,
                            isSecret = isSecret,
                            onToggleSecret = viewModel::toggleSecret,
                            showCatalogActions = !isManga && !isGame,
                            showAnimeCatalogActions = current.mediaType == MediaType.ANIME,
                        )

                        if (newDesign) CollapsedTitleBar(
                            visible = titleCollapsed && pagerState.targetPage == 0,
                            title = displayTitle,
                            subtitle = watchStatus?.label(language == AppLanguage.RU, isManga, isGame),
                            imgPath = viewModel.getImgPath(current.imageFileName),
                            backdrop = backdrop,
                            isDark = isDark,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                                // Между «назад» и «⋯»: 16 отступ + 48 кнопка + 8 зазор с каждой стороны.
                                .padding(top = 12.dp, start = 72.dp, end = 72.dp)
                                .zIndex(4f),
                        )

                        // «Поделиться» и комментарий — действия самого тайтла: на странице глав и серий им
                        // нечего отправлять и комментировать, там остаются «назад» и «⋯».
                        AnimatedVisibility(
                            visible = pagerState.targetPage == 0 && !titleCollapsed,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.fillMaxSize().zIndex(4f),
                        ) {
                            Box(Modifier.fillMaxSize()) {
                                // Отдельный пузырь левее «⋯»: карточка «Что я сейчас смотрю» картинкой для друзей и соцсетей.
                                DetailsGlassBackButton(
                                    backdrop = backdrop,
                                    isDark = isDark,
                                    onClick = {
                                        performHaptic(view, Haptic.Light)
                                        showCardSheet = true
                                    },
                                    icon = Icons.Rounded.IosShare,
                                    contentDescription = if (language == AppLanguage.RU) "Поделиться" else "Share",
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .statusBarsPadding()
                                        // Правее «⋯»: 16 отступ + 48 кнопка + 8 зазор.
                                        .padding(top = 12.dp, end = 16.dp + 48.dp + 8.dp)
                                        .zIndex(4f),
                                )
                                // Ещё левее: «комментарий с плюсиком» — добавить комментарий пузырём на карточку.
                                DetailsGlassBackButton(
                                    backdrop = backdrop,
                                    isDark = isDark,
                                    onClick = {
                                        performHaptic(view, Haptic.Light)
                                        commentReturnsToCard = true
                                        showCommentSheet = true
                                    },
                                    icon = if (cardComment.isEmpty()) Icons.Rounded.AddComment else Icons.Rounded.Comment,
                                    contentDescription = if (language == AppLanguage.RU) "Добавить комментарий" else "Add comment",
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .statusBarsPadding()
                                        // Правее «⋯» и «Поделиться»: 16 отступ + 2 × (48 кнопка + 8 зазор).
                                        .padding(top = 12.dp, end = 16.dp + (48.dp + 8.dp) * 2)
                                        .zIndex(4f),
                                )
                            }
                        }
                    }
                }
                Box(Modifier.fillMaxSize().zIndex(10f)) {
                    com.example.myapplication.ui.details.share.WatchingCardSheet(
                        visible = showCardSheet,
                        // Та же оценка, что на странице: в режиме Manual rating она берётся не из записи.
                        anime = current.copy(rating = tracking.rating(current.rating)),
                        title = displayTitle,
                        ru = language == AppLanguage.RU,
                        isDark = isDark,
                        posterPath = viewModel.getImgPath(current.imageFileName),
                        status = watchStatus,
                        description = (uiState as? DetailsUiState.Success)?.details?.description,
                        comment = cardComment,
                        onDismiss = { showCardSheet = false },
                    )
                    com.example.myapplication.ui.details.share.WatchingCardCommentSheet(
                        visible = showCommentSheet,
                        initial = cardComment,
                        ru = language == AppLanguage.RU,
                        isDark = isDark,
                        onSubmit = { text ->
                            viewModel.setCardComment(text.take(com.example.myapplication.ui.details.share.WatchingCardOptions.MAX_COMMENT_LENGTH))
                            showCommentSheet = false
                            // Из пузыря в шапке сразу показываем карточку: ради неё комментарий и пишется.
                            if (commentReturnsToCard) showCardSheet = true
                        },
                        onDismiss = { showCommentSheet = false },
                    )
                    // Вопрос «поделиться?» ждёт, пока закроются шторка комментария и карточка, которую открывает пузырь: две шторки подряд не ставим.
                    ShareReviewSheet(
                        visible = shareOffer != null && !showCommentSheet && !showCardSheet,
                        comment = shareOffer.orEmpty(),
                        ru = language == AppLanguage.RU,
                        isDark = isDark,
                        onShare = viewModel::confirmShare,
                        onDecline = viewModel::declineShare,
                    )
                    DeleteCardCommentSheet(
                        visible = showDeleteComment,
                        comment = cardComment,
                        ru = language == AppLanguage.RU,
                        isDark = isDark,
                        onConfirm = {
                            showDeleteComment = false
                            commentLeaving = true
                        },
                        onDismiss = { showDeleteComment = false },
                    )
                }

                // Меню качества — сосед слоя с layerBackdrop, поэтому оно стеклянное, как «⋯».
                episodeMenuViewModel?.let { menuViewModel ->
                    EpisodeQualityOverlay(
                        viewModel = menuViewModel,
                        anchor = { qualityAnchor },
                        backdrop = backdrop,
                        isDark = isDark,
                    )
                }

                // Мини-плеер аудиокниг стоит над этим доком, пока Details на экране.
                val miniClearanceOwner = remember { Any() }
                SideEffect { MiniPlayerClearance.set(miniClearanceOwner, 72.dp) }
                DisposableEffect(miniClearanceOwner) { onDispose { MiniPlayerClearance.clear(miniClearanceOwner) } }

                AnimatedVisibility(
                    visible = !pageSheetOpen && !selectingEpisodes && !isGame,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize().zIndex(4f),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        DetailsMiniDock(
                            backdrop = backdrop,
                            isDark = isDark,
                            language = language,
                            isManga = isManga,
                            activePage = pagerState.targetPage,
                            onSelect = { page ->
                                performHaptic(view, Haptic.Light)
                                scope.launch {
                                    pagerState.animateScrollToPage(page, animationSpec = MotionTokens.sheetPresent())
                                }
                            },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 16.dp)
                                .zIndex(4f),
                        )

                        // Кнопка «продолжить» относится к списку серий/глав, поэтому живёт только на второй
                        // странице. У манги она делает то же самое, что у аниме, — открывает то, на чём читатель
                        // остановился; у манги вдобавок может быть нечего открывать (источник ещё не привязан),
                        // и тогда кнопки просто нет.
                        if (pagerState.targetPage == 1) {
                            val startButtonModifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(bottom = 16.dp)
                                .offset(x = 124.dp)
                                .zIndex(4f)
                            if (isManga) {
                                val continueReading = rememberMangaContinueReading(
                                    animeId = current.id,
                                    animeTitle = displayTitle,
                                    animeTitleEn = current.titleEn,
                                )
                                if (continueReading != null) {
                                    DetailsGlassStartButton(
                                        backdrop = backdrop,
                                        onClick = {
                                            performHaptic(view, Haptic.Light)
                                            continueReading()
                                        },
                                        modifier = startButtonModifier,
                                    )
                                }
                            } else {
                                DetailsGlassStartButton(
                                    backdrop = backdrop,
                                    onClick = {
                                        performHaptic(view, Haptic.Light)
                                        episodeMenuViewModel?.startWatching()
                                    },
                                    modifier = startButtonModifier,
                                )
                            }
                        }
                    }
                }

                if (!isManga) {
                    // Меню удержания на серии/сезоне — над мини-доком и кнопками, под баблом оценки.
                    episodeMenu?.let { request ->
                        val ru = language == AppLanguage.RU
                        val systemBars = WindowInsets.systemBars.asPaddingValues()
                        val neutralTint = if (isDark) Color.White else Color(0xFF1C1C1E)
                        val actions = listOf(
                            ActionMenuItem(
                                icon = Icons.Rounded.Star,
                                tint = OverlayThemeTokens.FavoriteGold,
                                contentDescription = if (ru) "Оценить" else "Rate",
                                onClick = {
                                    performHaptic(view, Haptic.Light)
                                    episodeMenuVisible = false
                                    scope.launch {
                                        episodeRatingSlider.anchorBoundsInRoot = request.bounds
                                        episodeRatingSlider.syncFromExternal(request.currentRating)
                                        episodeRatingCommit = request.onRate
                                        episodeRatingShown = true
                                    }
                                },
                            ),
                            ActionMenuItem(
                                icon = Icons.Rounded.VisibilityOff,
                                tint = neutralTint,
                                contentDescription = if (ru) "Не смотрел" else "Not watched",
                                onClick = {
                                    performHaptic(view, Haptic.Light)
                                    episodeMenuVisible = false
                                    request.onSetWatched(false)
                                },
                            ),
                            ActionMenuItem(
                                icon = Icons.Rounded.Visibility,
                                tint = neutralTint,
                                contentDescription = if (ru) "Смотрел" else "Watched",
                                onClick = {
                                    performHaptic(view, Haptic.Success)
                                    episodeMenuVisible = false
                                    request.onSetWatched(true)
                                },
                            ),
                        ) + if (request.episodeKey != null) {
                            listOf(
                                ActionMenuItem(
                                    icon = Icons.Rounded.CheckCircleOutline,
                                    tint = neutralTint,
                                    contentDescription = if (ru) "Выбрать серию" else "Select episode",
                                    onClick = {
                                        episodeMenuVisible = false
                                        toggleEpisodeSelection(request.episodeKey)
                                    },
                                )
                            )
                        } else emptyList()
                        ActionMenuOverlay(
                            boundsInRoot = request.bounds,
                            visible = episodeMenuVisible,
                            backdrop = backdrop,
                            // Ряд кнопок не должен уезжать под мини-док и нав-бар.
                            bottomInset = systemBars.calculateBottomPadding() + 100.dp,
                            topInset = systemBars.calculateTopPadding() + 8.dp,
                            actions = actions,
                            onDismiss = { episodeMenuVisible = false },
                            onClosed = { episodeMenu = null },
                            gesture = menuGesture,
                            modifier = Modifier.zIndex(9f),
                        ) {
                            request.content()
                        }
                    }

                    if (episodeMenuViewModel != null) {
                        EpisodeSelectionDock(
                            count = selectedEpisodes.size,
                            ru = language == AppLanguage.RU,
                            backdrop = backdrop,
                            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding()
                                .padding(top = 12.dp, end = 16.dp).zIndex(5f),
                            onClear = {
                                performHaptic(view, Haptic.Light)
                                selectedEpisodes = emptySet()
                            },
                            onWatched = { watched ->
                                performHaptic(view, if (watched) Haptic.Success else Haptic.Light)
                                episodeMenuViewModel.setEpisodesWatched(selectedEpisodes, watched)
                                selectedEpisodes = emptySet()
                            },
                            onRate = { bounds ->
                                performHaptic(view, Haptic.Light)
                                val episodes = selectedEpisodes
                                scope.launch {
                                    episodeRatingSlider.anchorBoundsInRoot = bounds
                                    episodeRatingSlider.syncFromExternal(episodeMenuViewModel.ratingForSelection(episodes))
                                    episodeRatingCommit = { rating ->
                                        episodeMenuViewModel.rateEpisodes(episodes, rating)
                                        selectedEpisodes = emptySet()
                                    }
                                    episodeRatingShown = true
                                }
                            },
                        )
                    }

                    // Бабл оценки — последним и с самым высоким zIndex: закрывает мини-док и кнопки.
                    RatingOverlayHost(
                        state = episodeRatingSlider,
                        ru = language == AppLanguage.RU,
                        shown = episodeRatingShown,
                        onCommitted = { value ->
                            episodeRatingCommit?.invoke(value)
                            episodeRatingShown = false
                        },
                        onOutsideTap = { episodeRatingShown = false },
                        modifier = Modifier.zIndex(10f),
                    )
                }
            }
        },
        sheetContent = {
            DetailsPickerContent(
                state = displayedPicker,
                ru = language == AppLanguage.RU,
                isDark = isDark,
                manga = isManga,
                game = isGame,
                onPickCover = viewModel::pickCover,
                onPickSource = viewModel::pickSource,
                onNoneOfThese = viewModel::rejectSource,
                onSearch = viewModel::searchSources,
                onPickStatus = viewModel::pickStatus,
                onPickRatingMode = viewModel::pickRatingMode,
                onPickDateMode = viewModel::pickDateMode,
                onSaveWatchDates = viewModel::saveWatchDates,
            )
        },
    )
}

// ==========================================
// Страница 1: инфо о тайтле
// ==========================================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailsInfoPage(
    anime: Anime,
    displayTitle: String,
    uiState: DetailsUiState,
    language: AppLanguage,
    isDark: Boolean,
    imgPath: String?,
    webLinks: List<com.example.myapplication.domain.enrichment.weblinks.ResolvedWebLink>,
    seasons: List<com.example.myapplication.domain.seasons.SeasonInfo>,
    enrichment: com.example.myapplication.domain.enrichment.title.TitleEnrichment?,
    onReleaseElapsed: () -> Unit,
    onWatch: () -> Unit,
    onDownload: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenSeason: () -> Unit,
    onOpenStatus: () -> Unit,
    watchStatus: WatchStatus?,
    tracking: TitleTracking,
    onOpenRatingMode: () -> Unit,
    onOpenDateMode: () -> Unit,
    notificationsOn: Boolean,
    onNotificationsChange: (Boolean) -> Unit,
    cardComment: String,
    cardCommentLeaving: Boolean,
    onEditCardComment: () -> Unit,
    onAskDeleteCardComment: () -> Unit,
    onCardCommentLeft: () -> Unit,
    reviewsState: ReviewsUiState,
    onLoadMoreReviews: () -> Unit,
    onHeroUnderStatusBar: (Boolean) -> Unit,
    /** Только новый дизайн: крупное название ушло под верхние кнопки. */
    onTitleCollapsed: (Boolean) -> Unit = {},
    onFindTitle: (() -> Unit)? = null,
) {
    if (LocalNewDesign.current) {
        RedesignDetailsPage(
            anime = anime,
            displayTitle = displayTitle,
            uiState = uiState,
            language = language,
            isDark = isDark,
            imgPath = imgPath,
            webLinks = webLinks,
            seasons = seasons,
            enrichment = enrichment,
            onReleaseElapsed = onReleaseElapsed,
            onWatch = onWatch,
            onDownload = onDownload,
            onToggleFavorite = onToggleFavorite,
            onOpenSeason = onOpenSeason,
            onOpenStatus = onOpenStatus,
            watchStatus = watchStatus,
            tracking = tracking,
            onOpenRatingMode = onOpenRatingMode,
            onOpenDateMode = onOpenDateMode,
            notificationsOn = notificationsOn,
            onNotificationsChange = onNotificationsChange,
            cardComment = cardComment,
            cardCommentLeaving = cardCommentLeaving,
            onEditCardComment = onEditCardComment,
            onAskDeleteCardComment = onAskDeleteCardComment,
            onCardCommentLeft = onCardCommentLeft,
            reviewsState = reviewsState,
            onLoadMoreReviews = onLoadMoreReviews,
            onHeroUnderStatusBar = onHeroUnderStatusBar,
            onTitleCollapsed = onTitleCollapsed,
            onFindTitle = onFindTitle,
        )
        return
    }
    val context = LocalContext.current
    val details = (uiState as? DetailsUiState.Success)?.details
    var descriptionExpanded by remember { mutableStateOf(false) }

    val screenBg = MaterialTheme.colorScheme.background
    val onBg = MaterialTheme.colorScheme.onBackground
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val chipBg = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.05f)
    val ru = language == AppLanguage.RU
    val posterAccent = rememberPosterAccent(imgPath)
    // Лист непрозрачный на всей высоте. Раньше верхние стопы шли с alpha < 1, из-за чего сквозь
    // начало листа просвечивал hero и была видна граница обложки. Переход к фону экрана делаем
    // смешиванием цветов, а не прозрачностью.
    val detailsBackground = remember(posterAccent, screenBg, isDark) {
        val leading = if (isDark) {
            lerp(posterAccent, Color.Black, 0.48f)
        } else {
            lerp(posterAccent, Color.White, 0.68f)
        }
        Brush.verticalGradient(
            colorStops = arrayOf(
                0f to leading,
                0.30f to lerp(leading, screenBg, if (isDark) 0.18f else 0.28f),
                0.68f to screenBg,
                1f to screenBg,
            ),
        )
    }

    // Две зоны: hero-арт («К») закреплён за контентом, а лист контента («Ж») со скруглённым
    // верхом лежит поверх и при скролле наезжает на арт (и съезжает обратно). Сам арт при
    // этом чуть уезжает вверх с параллаксом — наезд читается объёмнее.
    val heroHeight = 400.dp
    val sheetOverlap = 28.dp
    val sheetCorner = 30.dp
    val scrollState = rememberScrollState()

    // Арт под статус-баром, пока верх листа ниже статус-бара. Меняется один раз за прокрутку.
    val density = LocalDensity.current
    val statusBarPx = WindowInsets.statusBars.getTop(density)
    val sheetTopPx = with(density) { (heroHeight - sheetOverlap).toPx() }
    val heroUnderStatusBar by remember(statusBarPx, sheetTopPx) {
        derivedStateOf { sheetTopPx - scrollState.value > statusBarPx }
    }
    val reportHero by rememberUpdatedState(onHeroUnderStatusBar)
    LaunchedEffect(heroUnderStatusBar) { reportHero(heroUnderStatusBar) }

    // Лист можно оттянуть вниз только до нижнего края арта: дальше за ним пустой фон экрана.
    val overscrollContext = LocalContext.current
    val sheetStretchPx = with(density) { sheetOverlap.toPx() }
    val sheetOverscroll = remember(overscrollContext, sheetStretchPx) {
        iosOverscrollFactory(overscrollContext, maxTopStretchPx = sheetStretchPx)
    }
    CompositionLocalProvider(LocalOverscrollFactory provides sheetOverscroll) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val viewportHeight = maxHeight

        // ——— «К»: закреплённый hero-арт под листом ———
        Box(
            modifier = Modifier
                .fillMaxWidth()
                // Арт чуть длиннее листа: под скруглёнными углами листа при оттяжке виден арт, а не фон.
                .height(heroHeight + sheetCorner)
                .graphicsLayer { translationY = -scrollState.value * 0.35f },
        ) {
            if (imgPath != null) {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(File(imgPath))
                        .crossfade(true)
                        .build(),
                    contentDescription = displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(if (isDark) Color(0xFF161616) else Color(0xFFE4E4E8)),
                )
            }
            // Скрим сверху — под статус-баром и кнопкой «назад» арт всегда читается.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.38f),
                            1f to Color.Transparent,
                        ),
                    ),
            )
        }

        // ——— «Ж»: лист контента со скруглённым верхом, скользит поверх арта ———
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState, flingBehavior = IosScroll.flingBehavior()),
        ) {
            // Прозрачное окно, сквозь которое виден hero; дальше начинается сам лист. Кнопка трейлера
            // лежит здесь, а не на арте: прокрутка перекрывает арт и забрала бы нажатие себе.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroHeight - sheetOverlap),
                contentAlignment = Alignment.Center,
            ) {
                enrichment?.trailer?.let { trailer -> TrailerPlayButton(trailer = trailer, ru = ru) }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // Лист не короче вьюпорта: даже при пустом описании он может
                    // полностью наехать на hero при прокрутке.
                    .heightIn(min = viewportHeight)
                    .clip(RoundedCornerShape(topStart = sheetCorner, topEnd = sheetCorner))
                    .background(detailsBackground)
                    .padding(horizontal = 20.dp),
            ) {
            // Grab-индикатор как у обычной шторки: сразу читается, что лист «наезжает» на арт.
            GrabberHandle(isDark)
            Spacer(Modifier.height(6.dp))
            // Прозрачный логотип тайтла (TMDb / Fanart.tv) вместо текста, если он есть и загрузился.
            DetailsTitle(
                displayTitle = displayTitle,
                logo = enrichment?.logo,
                copiedLabel = if (language == AppLanguage.RU) "Название скопировано" else "Title copied",
                textStyle = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = SnProFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 28.sp,
                    lineHeight = 34.sp,
                    lineBreak = LineBreak.Heading,
                    hyphens = Hyphens.Auto,
                ),
                color = onBg,
            )

            // Статус просмотра, режимы и колокольчик — одной строкой. Колокольчик закреплён справа.
            // Когда тесно, сначала обрезается название статуса («Просм…»), и только если не хватает
            // и этого (узкий экран, длинные даты, крупный шрифт), чипы прокручиваются.
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val chipScroll = rememberScrollState()
                // Остаток жеста не уходит дальше: иначе конец прокрутки листал бы страницу или закрывал экран.
                val keepSwipeInRow = remember(chipScroll) {
                    object : NestedScrollConnection {
                        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                            if (chipScroll.maxValue > 0) Offset(available.x, 0f) else Offset.Zero

                        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
                            if (chipScroll.maxValue > 0) Velocity(available.x, 0f) else Velocity.Zero
                    }
                }
                BoxWithConstraints(Modifier.weight(1f, fill = false)) {
                    val viewportPx = constraints.maxWidth
                    Box(Modifier.nestedScroll(keepSwipeInRow).horizontalScroll(chipScroll)) {
                        ShrinkFirstRow(
                            viewportPx = viewportPx,
                            shrinkFirst = watchStatus != null,
                            gap = 6.dp,
                            minFirst = 92.dp,
                        ) {
                            if (watchStatus != null) {
                                WatchStatusChip(watchStatus, ru, anime.mediaType == MediaType.MANGA, anime.mediaType == MediaType.GAME, isDark, onOpenStatus)
                            }
                            if (anime.mediaType != MediaType.MANGA && anime.mediaType != MediaType.GAME) {
                                TrackingChip(
                                    label = if (tracking.preferences.manualRating) "Manual · ${RatingScale.format(anime.rating)}" else "Auto",
                                    description = if (ru) "Режим рейтинга" else "Rating mode",
                                    icon = Icons.Rounded.Star,
                                    isDark = isDark,
                                    onClick = onOpenRatingMode,
                                )
                                TrackingChip(
                                    label = watchDatesLabel(tracking.preferences),
                                    description = if (ru) "Даты просмотра" else "Watch dates",
                                    icon = Icons.Rounded.Schedule,
                                    isDark = isDark,
                                    onClick = onOpenDateMode,
                                )
                            }
                        }
                    }
                }
                // Выключатель живёт на устройстве; выключенный тайтл не даёт пушей, плашек и записей в центре.
                // Игре нечего присылать: колокольчика нет.
                if (anime.mediaType != MediaType.GAME) BellButton(
                    subscribed = notificationsOn,
                    onSubscribedChange = onNotificationsChange,
                    // Без надписи: состояние читается по цвету и значку; текст нужен только для TalkBack.
                    label = if (ru) "Уведомления выключены" else "Notifications off",
                    subscribedLabel = if (ru) "Уведомления включены" else "Notifications on",
                    modifier = Modifier.size(DetailsChipHeight),
                    variant = com.example.myapplication.ui.shared.components.BellButtonVariant.Icon,
                )
            }

            // Строки мета-чипов «дата · рейтинг · серии» здесь больше нет: дата дублировала
            // карточку «Релиз», число серий — карточку «Эпизоды», а рейтинг переехал в сетку
            // фактов отдельной карточкой (см. buildDetailFacts, ключ "rating").

            Spacer(Modifier.height(18.dp))

            // ——— Действия: широкая «Смотреть», рядом круги «Скачать» и «В избранное» ———
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val manga = anime.mediaType == MediaType.MANGA
                // Игру не запустить и не скачать: главная кнопка меняет статус прохождения.
                val game = anime.mediaType == MediaType.GAME
                ActionButton(
                    label = when {
                        game -> if (ru) "Статус" else "Status"
                        manga -> if (ru) "Читать" else "Read"
                        else -> if (ru) "Смотреть" else "Watch"
                    },
                    icon = ImageVector.vectorResource(
                        when {
                            game -> R.drawable.ph_game_controller
                            manga -> R.drawable.ph_book_open
                            else -> R.drawable.ph_play
                        },
                    ),
                    bg = if (isDark) Color.White else Color.Black,
                    fg = if (isDark) Color.Black else Color.White,
                    onClick = if (game) onOpenStatus else onWatch,
                    modifier = Modifier.weight(1f),
                )
                if (!game) DownloadButton(isDark = isDark, ru = ru, onClick = onDownload)
                FavoriteButton(
                    isFavorite = anime.isFavorite,
                    isDark = isDark,
                    ru = ru,
                    onClick = onToggleFavorite,
                )
            }

            // ——— Один блок: «Следующий эпизод через:» (если есть расписание) + иконки сайтов, где смотреть.
            // Время вышло — таймер уходит и перечитывается расписание, источники остаются. ———
            WatchPanel(
                release = enrichment?.nextRelease,
                links = webLinks,
                language = language,
                ru = ru,
                onElapsed = onReleaseElapsed,
            )

            // ——— Мой комментарий: тот же, что пузырём на карточке «Что я смотрю»; без комментария секции нет ———
            CardCommentSection(
                comment = cardComment,
                ru = ru,
                leaving = cardCommentLeaving,
                onEdit = onEditCardComment,
                onAskDelete = onAskDeleteCardComment,
                onLeft = onCardCommentLeft,
            )

            Spacer(Modifier.height(24.dp))

            // ——— Информация: сетка 2×N. Пока карточка API не пришла, факты берутся из
            // локальной записи (счётчик серий), поэтому секция не мигает пустотой. ———
            val ratings = enrichment?.ratings
            val facts = remember(anime, details, ru, ratings, tracking.preferences.manualRating) {
                buildDetailFacts(anime, details, ru, ratings,
                    userRatingOverride = anime.rating.takeIf { tracking.preferences.manualRating })
            }
            if (facts.isNotEmpty()) {
                SectionHeader(text = if (ru) "Информация" else "Information", color = onBg)
                Spacer(Modifier.height(12.dp))
                DetailFactGrid(facts = facts, isDark = isDark)
                Spacer(Modifier.height(24.dp))
            }

            // ——— Жанры ———
            val genres = details?.genres?.takeIf { it.isNotEmpty() }
                ?: anime.tags.takeIf { it.isNotEmpty() }
            if (!genres.isNullOrEmpty()) {
                SectionHeader(text = if (ru) "Жанры" else "Genres", color = onBg)
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    genres.forEach { genre ->
                        MetaChip(text = genre, chipBg = chipBg, fg = muted)
                    }
                }
                Spacer(Modifier.height(24.dp))
            }

            // ——— Русская озвучка: какие студии озвучивают (Shikimori) ———
            val dubs = enrichment?.russianDubs.orEmpty()
            if (ru && dubs.isNotEmpty()) {
                SectionHeader(text = "Русская озвучка", color = onBg)
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    dubs.take(12).forEach { studio -> MetaChip(text = studio, chipBg = chipBg, fg = muted) }
                }
                Spacer(Modifier.height(24.dp))
            }

            // ——— Сезоны: число серий каждого сезона (фоновый резолв AniList→Shikimori→MAL) ———
            if (seasons.isNotEmpty()) {
                SectionHeader(text = if (ru) "Сезоны" else "Seasons", color = onBg)
                Spacer(Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    seasons.forEach { season ->
                        SeasonChip(season = season, ru = ru, onClick = onOpenSeason)
                    }
                }
                Spacer(Modifier.height(24.dp))
            }

            // ——— Описание ———
            onFindTitle?.let { find ->
                UnlinkedTitleNotice(ru = ru, isDark = isDark, onFindTitle = find, modifier = Modifier.padding(bottom = 16.dp))
            }
            when (uiState) {
                is DetailsUiState.Idle, DetailsUiState.Loading -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.primary,
                            strokeWidth = 2.dp,
                        )
                        Text(
                            text = if (ru) "Загрузка..." else "Loading...",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = SnProFamily),
                            color = muted,
                        )
                    }
                }

                is DetailsUiState.Error -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = if (ru) "Не удалось загрузить" else "Could not load details",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = SnProFamily),
                            color = muted,
                        )
                    }
                }

                is DetailsUiState.MissingEnglishTitle -> {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = muted,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = if (ru) {
                                "Описание недоступно. Добавьте английское название или привяжите MAL/AniList id для более точной загрузки."
                            } else {
                                "Description unavailable. Add an English title or link a MAL/AniList id for accurate loading."
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = SnProFamily),
                            color = muted,
                        )
                    }
                }

                is DetailsUiState.Success -> {
                    val descText = details?.description?.takeIf { it.isNotBlank() && it != "null" }
                    if (descText != null) {
                        SectionHeader(text = if (ru) "Описание" else "Description", color = onBg)
                        Spacer(Modifier.height(12.dp))
                        // Описание лежит в плашке; рост плашки при «Подробнее» идёт той же пружиной, что и текст.
                        // Кнопка нужна, только когда текст реально не влез в 5 строк (замер при свёрнутом виде).
                        var descriptionOverflows by remember(descText) { mutableStateOf(false) }
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .animateContentSize(animationSpec = MotionTokens.standard())
                                .detailsCard()
                                .padding(horizontal = 22.dp, vertical = 20.dp),
                        ) {
                            Text(
                                text = descText,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = SnProFamily,
                                    lineHeight = 22.sp,
                                    lineBreak = LineBreak.Paragraph,
                                    hyphens = Hyphens.Auto,
                                ),
                                color = muted,
                                maxLines = if (descriptionExpanded) Int.MAX_VALUE else 5,
                                overflow = TextOverflow.Ellipsis,
                                onTextLayout = { if (!descriptionExpanded) descriptionOverflows = it.hasVisualOverflow },
                            )
                            if (descriptionOverflows || descriptionExpanded) {
                                Spacer(Modifier.height(16.dp))

                                val pillBg = if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f)
                                val chevronRotation by animateFloatAsState(
                                    targetValue = if (descriptionExpanded) 180f else 0f,
                                    animationSpec = MotionTokens.standard(),
                                    label = "descExpandChevron",
                                )
                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(pillBg)
                                        .border(1.dp, onBg.copy(alpha = 0.09f), CircleShape)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) { descriptionExpanded = !descriptionExpanded }
                                        .padding(horizontal = 18.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (descriptionExpanded) {
                                            if (ru) "Свернуть" else "Show less"
                                        } else {
                                            if (ru) "Подробнее" else "Show more"
                                        },
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontFamily = SnProFamily,
                                            fontWeight = FontWeight.SemiBold,
                                        ),
                                        color = onBg,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = null,
                                        tint = onBg,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .graphicsLayer { rotationZ = chevronRotation },
                                    )
                                }
                            }
                        }
                    }
                }
            }

                // ——— Отзывы других пользователей: пока их нет, секции нет вовсе; первый же отзыв появляется здесь, внизу ———
                ReviewsSection(state = reviewsState, ru = ru, isDark = isDark, onLoadMore = onLoadMoreReviews)

                // Запас под мини-док.
                Spacer(Modifier.height(140.dp))
            }
        }
    }
    }
}

/** Заголовок секции с оранжевой засечкой слева — секции читаются как разделы, а не как подписи. */
@Composable
internal fun SectionHeader(text: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(width = 4.dp, height = 18.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary),
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = SnProFamily,
                fontWeight = FontWeight.Bold,
            ),
            color = color,
        )
    }
}

/**
 * Кнопка «в избранное» — круг того же роста, что и пилюли действий. Тумблер уже есть сквозь весь
 * стек ([com.example.myapplication.data.repository.AnimeRepository.toggleFavorite]), поэтому здесь
 * только вид: заполненная закладка на оранжевом при включённом, контурная — при выключенном.
 */
@Composable
private fun FavoriteButton(
    isFavorite: Boolean,
    isDark: Boolean,
    ru: Boolean,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val bg by animateColorAsState(
        targetValue = when {
            isFavorite -> accent
            isDark -> Color.White.copy(alpha = 0.08f)
            else -> Color.Black.copy(alpha = 0.06f)
        },
        animationSpec = MotionTokens.standard(),
        label = "favoriteBg",
    )
    val tint by animateColorAsState(
        targetValue = if (isFavorite || isDark) Color.White else Color.Black,
        animationSpec = MotionTokens.standard(),
        label = "favoriteTint",
    )
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(
                if (isFavorite) R.drawable.ph_bookmark_simple_fill else R.drawable.ph_bookmark_simple,
            ),
            contentDescription = when {
                isFavorite && ru -> "Убрать из избранного"
                isFavorite -> "Remove from favorites"
                ru -> "В избранное"
                else -> "Add to favorites"
            },
            tint = tint,
            modifier = Modifier.size(24.dp),
        )
    }
}

/** Круг «Скачать» — тот же вид, что у выключенной кнопки «в избранное». */
@Composable
private fun DownloadButton(isDark: Boolean, ru: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ph_download_simple),
            contentDescription = if (ru) "Скачать" else "Download",
            tint = if (isDark) Color.White else Color.Black,
            modifier = Modifier.size(24.dp),
        )
    }
}

/**
 * Чип сезона: «▶ S2 · 12 эп.». Залит брендовым оранжевым с иконкой play — чип ведёт на список
 * серий, и плоская серая пилюля читалась бы как тег, а не как кнопка перехода.
 * У выходящего сезона фон ярче ([BrandOrangeBright]) — статус виден без отдельного индикатора.
 */
@Composable
private fun SeasonChip(
    season: com.example.myapplication.domain.seasons.SeasonInfo,
    ru: Boolean,
    onClick: () -> Unit,
) {
    val fill = if (season.ongoing) BrandOrangeBright else MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(fill)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.PlayCircleFilled,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = if (ru) {
                "${season.shortLabel(true)} · ${season.episodes} эп."
            } else {
                "${season.shortLabel(false)} · ${season.episodes} ep."
            },
            style = MaterialTheme.typography.labelLarge.copy(
                fontFamily = SnProFamily,
                fontWeight = FontWeight.Bold,
            ),
            color = Color.White,
        )
    }
}

/**
 * Poster-derived accent for the details sheet. Kept local to this screen so the Palette feature can
 * be removed without touching the image repository or the shared theme.
 */
@Composable
internal fun rememberPosterAccent(imgPath: String?): Color {
    val fallback = MaterialTheme.colorScheme.primary
    var accent by remember(imgPath) { mutableStateOf(fallback) }

    LaunchedEffect(imgPath, fallback) {
        val path = imgPath ?: run {
            accent = fallback
            return@LaunchedEffect
        }
        accent = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while (bounds.outWidth / sample > 320 || bounds.outHeight / sample > 320) {
                    sample *= 2
                }
                val bitmap = BitmapFactory.decodeFile(
                    path,
                    BitmapFactory.Options().apply {
                        inSampleSize = sample.coerceAtLeast(1)
                        inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
                    },
                ) ?: return@runCatching fallback
                try {
                    val palette = Palette.from(bitmap).maximumColorCount(16).generate()
                    val rgb = palette.vibrantSwatch?.rgb
                        ?: palette.mutedSwatch?.rgb
                        ?: palette.dominantSwatch?.rgb
                    rgb?.let(::Color) ?: fallback
                } finally {
                    bitmap.recycle()
                }
            }.getOrDefault(fallback)
        }
    }
    return accent
}
/**
 * Чипы в одну строку внутри горизонтальной прокрутки. Первый (статус) уступает место остальным и
 * обрезается многоточием, но не уже [minFirst]; дальше строка выходит шире [viewportPx] и
 * прокручивается.
 */
@Composable
private fun ShrinkFirstRow(
    viewportPx: Int,
    shrinkFirst: Boolean,
    gap: Dp,
    minFirst: Dp,
    content: @Composable () -> Unit,
) {
    Layout(content = content) { measurables, _ ->
        val gapPx = gap.roundToPx()
        val shrinking = if (shrinkFirst) measurables.firstOrNull() else null
        val rest = measurables.drop(if (shrinking != null) 1 else 0).map { it.measure(Constraints()) }
        val restWidth = rest.sumOf { it.width + gapPx }
        val first = shrinking?.measure(
            Constraints(maxWidth = maxOf(viewportPx - restWidth, minFirst.roundToPx())),
        )
        val placeables = listOfNotNull(first) + rest
        val width = placeables.sumOf { it.width } + gapPx * (placeables.size - 1).coerceAtLeast(0)
        layout(width, placeables.maxOfOrNull { it.height } ?: 0) {
            var x = 0
            placeables.forEach {
                it.placeRelative(x, 0)
                x += it.width + gapPx
            }
        }
    }
}

/** Пилюля статуса просмотра под названием: цвет и иконка по статусу, шеврон намекает, что она нажимается. */
@Composable
private fun WatchStatusChip(status: WatchStatus, ru: Boolean, manga: Boolean, game: Boolean, isDark: Boolean, onClick: () -> Unit) {
    val accent = status.accent(neutral = if (isDark) Color.White.copy(alpha = 0.78f) else Color.Black.copy(alpha = 0.66f))
    Row(
        modifier = Modifier
            .height(DetailsChipHeight)
            .clip(CircleShape)
            .background(accent.copy(alpha = if (isDark) 0.20f else 0.13f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(start = 9.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = status.icon(),
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(15.dp),
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = status.label(ru, manga, game),
            style = MaterialTheme.typography.labelLarge.copy(
                fontFamily = SnProFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
            ),
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Spacer(Modifier.width(1.dp))
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            tint = accent.copy(alpha = 0.7f),
            modifier = Modifier.size(14.dp),
        )
    }
}

@Composable
private fun MetaChip(text: String, chipBg: Color, fg: Color) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(chipBg)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(
                fontFamily = SnProFamily,
                fontWeight = FontWeight.Medium,
            ),
            color = fg,
        )
    }
}

/** Крупная пилюля-действие («Смотреть» / «Скачать») — референс-стиль, высота 52dp. */
@Composable
internal fun ActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    bg: Color,
    fg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(52.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = SnProFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
            ),
            color = fg,
        )
    }
}

// ==========================================
// Стеклянная кнопка «назад»
// ==========================================

@Composable
internal fun DetailsGlassBackButton(
    backdrop: Backdrop,
    isDark: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.AutoMirrored.Filled.ArrowBack,
    contentDescription: String = "Back",
) {
    val barTint = if (isDark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.14f)
    val barBorder = Color.White.copy(alpha = if (isDark) 0.22f else 0.28f)
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .glassControl(backdrop, CircleShape) {
                drawBackdrop(
                    backdrop = backdrop,
                    shape = { CircleShape },
                    effects = {
                        vibrancy()
                        blur(24f.dp.toPx())
                        lens(8f.dp.toPx(), 48f.dp.toPx())
                    },
                    onDrawSurface = { drawRect(barTint) },
                ).border(0.5.dp, barBorder, CircleShape)
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = contentDescription,
            // Белая стрелка — для прозрачного «жидкого» стекла поверх арта. Матовая подложка
            // (glassControl в новом интерфейсе) в светлой теме почти белая: стрелка на ней терялась.
            tint = if (LocalModernUi.current) MaterialTheme.colorScheme.onSurface else Color.White,
            modifier = Modifier.size(22.dp),
        )
    }
}

// ==========================================
// Мини-док: 2 вкладки, активная раскрывается с подписью
// ==========================================

@Composable
private fun DetailsMiniDock(
    backdrop: Backdrop,
    isDark: Boolean,
    language: AppLanguage,
    isManga: Boolean,
    activePage: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val glassEffects = rememberAdaptiveGlassEffects(GlassPreset.CompactNav)
    val dockShape = CircleShape
    val borderStroke = if (isDark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.8f)
    val ru = language == AppLanguage.RU
    Row(
        modifier = modifier
            .height(56.dp)
            .clip(dockShape)
            .adaptiveGlassBackdrop(backdrop = backdrop, shape = dockShape, effects = glassEffects)
            .border(0.5.dp, borderStroke, dockShape)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MiniDockItem(
            icon = Icons.Rounded.Info,
            label = if (ru) "Детали" else "Details",
            selected = activePage == 0,
            isDark = isDark,
            onClick = { onSelect(0) },
        )
        MiniDockItem(
            icon = if (isManga) Icons.AutoMirrored.Rounded.MenuBook else Icons.Rounded.PlayArrow,
            label = when {
                isManga && ru -> "Главы"
                isManga -> "Chapters"
                ru -> "Серии"
                else -> "Episodes"
            },
            selected = activePage == 1,
            isDark = isDark,
            onClick = { onSelect(1) },
        )
    }
}

/**
 * Вкладка мини-дока. Активная — светлая пилюля + подпись (подпись выезжает по ширине,
 * expandHorizontally); неактивная — только приглушённая иконка. Всё на пружинах MotionTokens.
 */
@Composable
internal fun MiniDockItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    isDark: Boolean,
    onClick: () -> Unit,
) {
    val contentColor = if (isDark) Color.White else MaterialTheme.colorScheme.onSurface
    val pillBg by animateColorAsState(
        targetValue = if (selected) {
            when {
                LocalNewDesign.current -> MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.26f else 0.16f)
                isDark -> Color.White.copy(alpha = 0.14f)
                else -> Color.Black.copy(alpha = 0.07f)
            }
        } else {
            Color.Transparent
        },
        animationSpec = MotionTokens.standard(),
        label = "miniDockPillBg",
    )
    val tint by animateColorAsState(
        targetValue = if (selected) contentColor else contentColor.copy(alpha = 0.55f),
        animationSpec = MotionTokens.standard(),
        label = "miniDockTint",
    )

    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(pillBg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        AnimatedVisibility(
            visible = selected,
            enter = expandHorizontally(animationSpec = MotionTokens.standard()) +
                fadeIn(animationSpec = androidx.compose.animation.core.tween(180)),
            exit = shrinkHorizontally(animationSpec = MotionTokens.sheetDismissForced()) +
                fadeOut(animationSpec = androidx.compose.animation.core.tween(120)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(7.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = SnProFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                    ),
                    color = contentColor,
                    maxLines = 1,
                )
            }
        }
    }
}
