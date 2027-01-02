package com.example.myapplication.ui.workspace

import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import com.example.myapplication.ui.design.nextColors
import com.example.myapplication.ui.design.Sight
import com.example.myapplication.ui.design.Scenery
import com.example.myapplication.ui.design.LocalTravel
import com.example.myapplication.ui.design.LandscapeCanvas
import androidx.compose.foundation.shape.RoundedCornerShape as FreeCornerShape
import com.example.myapplication.ui.design.padding
import androidx.compose.runtime.rememberUpdatedState
import com.example.myapplication.data.local.ContentSections
import com.example.myapplication.data.local.ContentSection
import com.example.myapplication.ui.shared.PlacedCoordinates
import com.example.myapplication.agent.AgentPreferences
import com.example.myapplication.agent.AgentResult
import com.example.myapplication.network.AppLanguage
import com.example.myapplication.ui.shared.theme.IosScroll
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import com.example.myapplication.ui.home.updates.EpisodeNotificationTray
import com.example.myapplication.ui.navigation.navigateToBook
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import android.content.Intent
import androidx.compose.runtime.LaunchedEffect
import androidx.core.net.toUri
import com.example.myapplication.NotificationSyncOverlay
import com.example.myapplication.ui.home.HomeScreen
import com.example.myapplication.ui.home.HomeViewModel
import com.example.myapplication.audiobooks.ui.MiniPlayerClearance
import com.example.myapplication.ui.home.CapsuleDockInset
import com.example.myapplication.ui.calendar.ReleaseCalendarOverlay
import com.example.myapplication.ui.home.StatsOverlay
import com.example.myapplication.ui.settings.SettingsScreen
import com.example.myapplication.ui.settings.SettingsViewModel
import com.example.myapplication.ui.navigation.navigateToAddEdit
import com.example.myapplication.ui.navigation.navigateToAgent
import com.example.myapplication.ui.navigation.navigateToDetails
import com.example.myapplication.ui.navigation.navigateToInspect
import com.example.myapplication.ui.navigation.navigateToWelcome
import com.example.myapplication.ui.shared.DONATION_URL
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.drawBehind
import com.example.myapplication.ui.shared.GlassBackdropRecovery
import com.example.myapplication.ui.shared.LocalBackdropPinned
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.utils.getStrings
import com.example.myapplication.utils.Haptic
import com.example.myapplication.utils.performHaptic
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.example.myapplication.security.findFragmentActivity
import com.example.myapplication.ui.secret.SecretFolderHostState
import com.example.myapplication.ui.secret.SecretFolderOverlay
import com.example.myapplication.ui.secret.SecretFolderViewModel
import com.example.myapplication.ui.secret.secretPullObserver
import org.koin.androidx.compose.koinViewModel

/**
 * Рабочая область — корень приложения при включённом флаге `SELECT_DOCK_NAVIGATION`.
 *
 * Пять равноправных разделов ([WorkspacePage]) живут страницами одного пейджера; переключение —
 * свайпом или тапом по [WorkspaceDock]. Details и редактирование по id остаются push-экранами
 * поверх рабочей области и открываются через тот же [navController].
 *
 * TICKET-01: переход пока дефолтный пейджерный, «наезд» — TICKET-03; стекло и автоскрытие дока —
 * TICKET-04; статистика — TICKET-05.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun WorkspaceScreen(
    navController: NavHostController,
    homeViewModel: HomeViewModel,
    settingsViewModel: SettingsViewModel,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val context = LocalContext.current
    val language by homeViewModel.uiLanguage.collectAsStateWithLifecycle()

    // Выделенная долгим удержанием карточка запирает рабочую область: страницы не листаются,
    // док гаснет и не нажимается. Скрим самого меню лежит внутри главной и до дока не достаёт —
    // он ей сосед, а не потомок, поэтому состояние приходит наверх колбэком.
    var cardSelectionActive by remember { mutableStateOf(false) }
    // Любая шторка или диалог на странице → док уезжает вниз. Страницы сообщают об этом
    // колбэком: док им сосед, а не потомок, и сам про их состояние не знает.
    var homeOverlayVisible by remember { mutableStateOf(false) }
    var settingsOverlayVisible by remember { mutableStateOf(false) }
    var booksOverlayVisible by remember { mutableStateOf(false) }
    // Автоскрытие дока (D9) живёт здесь по той же причине: страницы доку не родители.
    var homeDockVisible by remember { mutableStateOf(true) }
    var settingsDockVisible by remember { mutableStateOf(true) }
    var showSyncPanel by remember { mutableStateOf(false) }
    // Меню последнего гнезда дока раскрывается поверх страницы, поэтому его состояние живёт
    // рядом с доком, а не внутри какой-либо страницы.
    var menuOpen by remember { mutableStateOf(false) }
    val agentPreferences: AgentPreferences = koinInject()
    val agentEnabled by agentPreferences.enabled.collectAsStateWithLifecycle(initialValue = false)
    val agentStatus by agentPreferences.status.collectAsStateWithLifecycle()
    val availableAgent = (agentStatus as? AgentResult.Success)?.value?.takeIf {
        agentEnabled && it.enabled && it.entitled && (it.skill ?: 0) >= 2
    }
    LaunchedEffect(agentEnabled, menuOpen) {
        if (agentEnabled && (menuOpen || agentStatus == null)) agentPreferences.refresh()
    }
    // Точка, из которой растёт меню: снимается по нажатию на гнездо, а не пишется на каждом
    // кадре, пока док едет (раньше это пересобирало всю рабочую область на кадр).
    var menuOrigin by remember { mutableStateOf<Rect?>(null) }
    val menuAnchor = remember { PlacedCoordinates() }
    // Статистика переехала из верхнего дока в меню, поэтому и рисуется теперь здесь: страница
    // коллекции к ней больше отношения не имеет.
    var showStats by remember { mutableStateOf(false) }
    var showCalendar by remember { mutableStateOf(false) }
    // Какое окно открыто пунктом меню — его корень морфит из гнезда «Ещё» и обратно. Saveable:
    // пока окно на экране, рабочая область снята с композиции, а на возврате ключ обязан быть
    // тем же, иначе окну не во что схлопнуться.
    var menuWindowKey by rememberSaveable { mutableStateOf<String?>(null) }
    val syncPanelState = remember { MutableTransitionState(false) }
    syncPanelState.targetState = showSyncPanel

    // Страницы резервируют место под док сами — ровно под капсулу, без запаса на всякий случай.
    val dockInset = CapsuleDockInset

    // «Книги» — последняя страница, поэтому выключенный раздел просто укорачивает пейджер: индексы остальных не едут.
    val sections by koinInject<ContentSections>().enabled.collectAsStateWithLifecycle()
    val pages = remember(sections) {
        WorkspacePage.Ordered.filter { it != WorkspacePage.BOOKS || ContentSection.BOOKS in sections }
    }
    val pageCount by rememberUpdatedState(pages.size)
    val pagerState = rememberPagerState(
        initialPage = WorkspacePage.Start.index,
        pageCount = { pageCount },
    )
    val pageDockVisible = when (WorkspacePage.ofIndex(pagerState.currentPage)) {
        WorkspacePage.HOME -> homeDockVisible
        WorkspacePage.SETTINGS -> settingsDockVisible
        else -> true
    }
    val dockHidden = homeOverlayVisible || settingsOverlayVisible || booksOverlayVisible || showSyncPanel || !pageDockVisible
    // Капсула мини-плеера аудиокниг стоит над доком, пока он на экране (высота капсулы дока + отступ).
    val miniClearanceOwner = remember { Any() }
    SideEffect { MiniPlayerClearance.set(miniClearanceOwner, if (dockHidden) 0.dp else CapsuleDockInset - 12.dp) }
    DisposableEffect(miniClearanceOwner) { onDispose { MiniPlayerClearance.clear(miniClearanceOwner) } }

    // Секретная папка слева от главной: сессия живёт в Activity (Details поверх неё не закрывает
    // папку), жест и анимация — в host. Подробности — ui/secret.
    val secretOwner = remember(context) { context.findFragmentActivity() } ?: checkNotNull(LocalViewModelStoreOwner.current)
    val secretViewModel: SecretFolderViewModel = koinViewModel(viewModelStoreOwner = secretOwner)
    val secretHost = remember(scope, secretViewModel) { SecretFolderHostState(scope, secretViewModel) }
    SideEffect {
        secretHost.haptic = { performHaptic(view, it) }
        secretHost.gestureAllowed = {
            pagerState.currentPage == WorkspacePage.HOME.index &&
                pagerState.currentPageOffsetFraction == 0f &&
                !cardSelectionActive &&
                !com.example.myapplication.ui.shared.SheetGate.anyOpen &&
                !homeOverlayVisible && !menuOpen && !showSyncPanel && !showStats && !showCalendar
        }
    }

    val goTo: (WorkspacePage) -> Unit = { page ->
        scope.launch {
            pagerState.animateScrollToPage(page.index, animationSpec = MotionTokens.sheetPresent())
        }
    }

    // «В настройки» из плеера: уезжаем на страницу настроек и сообщаем ей, что она перед глазами —
    // дальше экран сам прокрутит к нужному пункту и подсветит его (см. SettingsSpotlight).
    val spotlightTarget by com.example.myapplication.ui.settings.help.SettingsSpotlight.target
        .collectAsStateWithLifecycle()
    LaunchedEffect(spotlightTarget) {
        if (spotlightTarget == null) return@LaunchedEffect
        menuOpen = false
        showSyncPanel = false
        if (pagerState.currentPage != WorkspacePage.SETTINGS.index) {
            pagerState.animateScrollToPage(WorkspacePage.SETTINGS.index, animationSpec = MotionTokens.sheetPresent())
        }
        com.example.myapplication.ui.settings.help.SettingsSpotlight.pageReady.value = true
    }

    // targetPage, а не currentPage: во время броска пальцем «назад» должен считаться от того,
    // куда мы едем, иначе Back посреди жеста уводит не туда.
    val backTarget = WorkspacePage.backTargetFrom(WorkspacePage.ofIndex(pagerState.targetPage))
    // Открытое меню перехватывает «назад» первым: оно верхнее на экране, и листать страницу
    // под ним было бы неожиданностью.
    BackHandler(enabled = menuOpen) { menuOpen = false }
    BackHandler(enabled = !menuOpen && backTarget != null) {
        backTarget?.let { target ->
            performHaptic(view, Haptic.Light)
            goTo(target)
        }
    }

    // Живой бэкдроп для дока — тот же приём, что в Details: страницы лежат ПОД узлом
    // layerBackdrop, и капсула дока преломляет их содержимое. Узел не размонтируется.
    val screenBg = MaterialTheme.colorScheme.background
    val backdrop = rememberLayerBackdrop {
        drawRect(screenBg)
        drawContent()
    }

    // Запись backdrop иногда остаётся пустой (док заливается чёрным): после меню, панелей и возврата из
    // фона просим узел перезаписать её — тем же приёмом, что в списке главной (см. GlassBackdropRecovery).
    val backdropRedraw = remember { mutableIntStateOf(0) }
    GlassBackdropRecovery(
        overlayActive = menuOpen || showSyncPanel || showStats || showCalendar,
        effectsSettled = true,
        onRedraw = { backdropRedraw.intValue++ },
    )
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) backdropRedraw.intValue++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Свайп между страницами и меню дока — тоже «пользователь что-то делает»: стопка обновлений
    // серий схлопывается в колокольчик (см. EpisodeNotificationTray).
    val notificationTray: EpisodeNotificationTray = koinInject()
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress }.first { it }
        notificationTray.collapse()
    }
    LaunchedEffect(menuOpen) { if (menuOpen) notificationTray.collapse() }

    // Пейзаж нового дизайна: один на все разделы, камеру ведёт пейджер. В прежнем виде его никто не рисует.
    val scenery = remember(pagerState) {
        Scenery(SectionSights) { pagerState.currentPage + pagerState.currentPageOffsetFraction }
    }
    if (nextColors) LaunchedEffect(scenery, homeViewModel) {
        // Солнце горит ярче, пока в коллекции есть непросмотренные обновления.
        homeViewModel.uiState.map { it.updates.isNotEmpty() }.distinctUntilChanged().collectLatest { fresh ->
            scenery.sun.animateTo(if (fresh) Scenery.FRESH else Scenery.CALM, MotionTokens.camera())
        }
    }

    // Пока страницы едут, их стекло неподвижно относительно собственных бэкдропов — координаты
    // ему не нужны, и kyant не должен пересчитывать его на каждом кадре (см. PinnableBackdrop).
    val pinnedDuringSwipe = remember(pagerState) { { pagerState.isScrollInProgress } }

    // Под уходящими деталями: каркас с доком — первым кадром, страница — вторым, её список — третьим.
    val pagesReady = com.example.myapplication.ui.shared.rememberBuildStep(1, staged = com.example.myapplication.ui.shared.LocalHiddenEntry.current) == 1

    Box(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize().drawBehind { backdropRedraw.intValue }.layerBackdrop(backdrop)) {
        CompositionLocalProvider(
            LocalBackdropPinned provides pinnedDuringSwipe,
            com.example.myapplication.agent.LocalAgentOpener provides if (availableAgent != null) { id: String? -> navController.navigateToAgent(id) } else null,
        ) {
        if (nextColors) LandscapeCanvas(scenery, Modifier.fillMaxSize())
        if (pagesReady) HorizontalPager(
            flingBehavior = IosScroll.pagerFlingBehavior(pagerState),
            // Резинка на краях у «наезда» страниц читается как дёрганье (см. IosScroll.pagerFlingBehavior).
            overscrollEffect = null,
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                // Нулевая страница: остаток свайпа вправо тянет секретную папку (см. ui/secret).
                .secretPullObserver(secretHost)
                .nestedScroll(secretHost.connection),
            // Соседняя страница обязана быть готова заранее: иначе переход показывает пустой кадр.
            beyondViewportPageCount = com.example.myapplication.ui.shared.rememberSettledBeyondPages(),
            // Открытая шторка владеет жестами: горизонтальный драг по её ползунку не листает страницы.
            userScrollEnabled = !cardSelectionActive && !com.example.myapplication.ui.shared.SheetGate.anyOpen,
        ) { index ->
            Box(modifier = Modifier.workspacePageMotion(pagerState, index)) {
            CompositionLocalProvider(LocalTravel provides if (nextColors) scenery.travels[index] else null) {
            when (WorkspacePage.ofIndex(index)) {
                WorkspacePage.HOME -> HomeScreen(
                    navController = navController,
                    viewModel = homeViewModel,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    hostedInWorkspace = true,
                    onCardSelectionChange = { cardSelectionActive = it },
                    onOverlayVisibleChange = { homeOverlayVisible = it },
                    onDockVisibleChange = { homeDockVisible = it },
                )

                WorkspacePage.BOOKS -> BooksScreen(
                    language = language,
                    bottomInset = dockInset,
                    onOverlayVisibleChange = { booksOverlayVisible = it },
                    onOpenBook = { source, key, title, cover -> navController.navigateToBook(source, key, title, cover) },
                )

                WorkspacePage.SETTINGS -> SettingsScreen(
                    navController = navController,
                    viewModel = settingsViewModel,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    bottomInset = dockInset,
                    onOpenSyncPanel = { showSyncPanel = true },
                    onOverlayVisibleChange = { settingsOverlayVisible = it },
                    onDockVisibleChange = { settingsDockVisible = it },
                )
            }
            }
            }
        }
        }
        }

        // Панель подключения и синхронизации: раньше жила в верхнем доке главной, теперь
        // открывается пунктом настроек. Рендерим её здесь, поверх пейджера, — своим скримом
        // она накрывает и док.
        if (syncPanelState.currentState || syncPanelState.targetState) {
            // Подписки — только пока панель на экране: состояние главной меняется на каждую букву
            // поиска, и держать его в корне значило пересобирать рабочую область вместе с доком.
            val homeUiState by homeViewModel.uiState.collectAsStateWithLifecycle()
            val syncReport by homeViewModel.syncReport.collectAsStateWithLifecycle()
            Box(modifier = Modifier.fillMaxSize().zIndex(8f)) {
                NotificationSyncOverlay(
                    syncCoordinator = koinInject(),
                    authRepository = koinInject(),
                    visibleState = syncPanelState,
                    strings = getStrings(language),
                    syncReport = syncReport,
                    updates = homeUiState.updates,
                    isCheckingUpdates = homeUiState.isCheckingUpdates,
                    currentLanguage = language,
                    onDismiss = { showSyncPanel = false },
                    onLogout = { navController.navigateToWelcome() },
                    onCheckUpdates = {
                        performHaptic(view, Haptic.Light)
                        homeViewModel.checkForUpdates(force = true)
                    },
                )
            }
        }

        if (showStats) {
            val homeUiState by homeViewModel.uiState.collectAsStateWithLifecycle()
            LaunchedEffect(Unit) { homeViewModel.loadStatsAnimeList() }
            StatsOverlay(
                animeList = homeUiState.statsAnimeList,
                strings = getStrings(language),
                appLanguage = language,
                footerPhrase = homeUiState.statsFooterPhrase,
                onDismiss = { showStats = false },
            )
        }

        if (showCalendar) {
            ReleaseCalendarOverlay(
                language = language,
                onOpenTitle = { id -> navController.navigateToDetails(id) },
                onDismiss = { showCalendar = false },
            )
        }

        TtmMenu(
            expanded = menuOpen,
            origin = menuOrigin,
            backdrop = backdrop,
            onDismiss = { menuOpen = false },
            items = remember(language, availableAgent != null, sections) { ttmMenuItems(
                language = language,
                onStats = { showStats = true },
                onCalendar = { showCalendar = true },
                onFrame = if (
                    sections.any { it == ContentSection.ANIME || it == ContentSection.MOVIES || it == ContentSection.SERIES }
                ) {
                    {
                        menuWindowKey = MENU_WINDOW_INSPECT
                        navController.navigateToInspect()
                    }
                } else null,
                onSync = { showSyncPanel = true },
                onAdd = {
                    menuWindowKey = MENU_WINDOW_ADD
                    navController.navigateToAddEdit()
                },
                onDonate = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, DONATION_URL.toUri()))
                    }
                },
                onAgent = if (availableAgent != null) ({ navController.navigateToAgent(null) }) else null,
            ) },
        )


        // Секретная папка накрывает всё, включая док.
        SecretFolderOverlay(
            host = secretHost,
            viewModel = secretViewModel,
            language = language,
            navController = navController,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
            modifier = Modifier.zIndex(7f),
        )

        WorkspaceDock(
            pages = pages,
            backdrop = backdrop,
            hidden = dockHidden,
            menuOpen = menuOpen,
            onOpenMenu = {
                performHaptic(view, Haptic.Light)
                menuOrigin = menuAnchor.boundsInRoot()
                menuOpen = true
            },
            menuAnchor = menuAnchor,
            menuWindowMorph = remember(menuWindowKey, sharedTransitionScope, animatedVisibilityScope) {
                MenuWindowMorph(
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    key = menuWindowKey,
                )
            },
            // targetPage, а не settledPage: как только жест перешёл порог, пилюля уже едет к
            // новому разделу. С settledPage она стояла бы на старом до конца анимации и потом
            // прыгала.
            selected = WorkspacePage.ofIndex(pagerState.targetPage),
            position = { pagerState.currentPage + pagerState.currentPageOffsetFraction },
            language = language,
            dimmed = cardSelectionActive,
            onSelect = { page ->
                performHaptic(view, Haptic.Light)
                goTo(page)
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
                .zIndex(6f),
        )
    }
}

/**
 * «Наезд» между страницами (TICKET-03).
 *
 * Страница с бо́льшим индексом лежит выше по `zIndex` и едет за пальцем один в один; соседка
 * слева уходит вглубь и параллаксит. Значения считает чистая [workspacePageTransform].
 *
 * Состояние пейджера читается ВНУТРИ лямбд `graphicsLayer` и `drawWithContent`, а не в
 * композиции: иначе каждый кадр жеста перекомпоновывал бы обе страницы целиком. Сами модификаторы
 * при этом не появляются и не исчезают — узел над `layerBackdrop` остаётся неизменным.
 */
private fun Modifier.workspacePageMotion(pagerState: PagerState, index: Int): Modifier = this
    .zIndex(index.toFloat())
    .graphicsLayer {
        val transform = pagerState.transformFor(index)
        scaleX = transform.scale
        scaleY = transform.scale
        translationX = transform.translationXFraction * size.width
        shape = FreeCornerShape(transform.cornerDp.dp)
        clip = transform.cornerDp > 0f
    }
    .drawWithContent {
        // Второй расчёт вместо общего состояния: функция чистая и дешёвая, а лишний
        // `mutableStateOf` между слоем и отрисовкой добавил бы кадр рассинхрона.
        val transform = pagerState.transformFor(index)
        // Тень по ведущему краю наезжающей страницы — градиентом слева от её границы. Раньше это
        // была `shadowElevation` слоя на весь экран: RenderThread заново строил мягкую тень
        // полноэкранного контура на каждом кадре свайпа. У наезжающей страницы клипа нет
        // (скругление только у уходящей), поэтому рисовать за её левым краем можно.
        if (transform.shadowAlpha > 0f) {
            val width = PAGE_SHADOW_WIDTH.toPx()
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    1f to Color.Black.copy(alpha = PAGE_SHADOW_MAX_ALPHA * transform.shadowAlpha),
                    startX = -width,
                    endX = 0f,
                ),
                topLeft = Offset(-width, 0f),
                size = Size(width, size.height),
            )
        }
        drawContent()
        if (transform.dimAlpha > 0f) drawRect(color = Color.Black, alpha = transform.dimAlpha)
    }
    // Содержимое страницы — в собственном offscreen-слое: растеризуется в текстуру, когда
    // меняется само, а на кадрах свайпа только масштабируется и сдвигается.
    //
    // Без этого содержимое заново проигрывалось на каждом кадре свайпа под масштабом уходящей
    // страницы, а скругления-сквирклы (произвольный контур) Skia на каждом таком проходе
    // растеризует маской на CPU и грузит текстурой: в трассе ~12 загрузок на кадр, 58 % кадров
    // длиннее 16,7 мс. Включать слой только на время свайпа пробовали: первый кадр растеризует
    // обе страницы сразу и даёт рывок в начале жеста (4,5 % против 1,4 % кадров > 16,7 мс), а
    // выигрыш в обычном скролле в пределах шума. Цена — текстура размером со страницу.
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)

/** В новом дизайне страницы прозрачные и лежат на общем пейзаже: они просто едут рядом, «наезд» смешал бы их. */
private val FlatPage = PageTransform(scale = 1f, translationXFraction = 0f, dimAlpha = 0f, cornerDp = 0f, shadowAlpha = 0f)

/** Точки разделов на панораме, в порядке [WorkspacePage]: мыс слева от солнца, река под солнцем, остров. */
private val SectionSights = listOf(Sight(pan = .28f, horizon = .29f), Sight(pan = .60f, horizon = .22f), Sight(pan = .94f, horizon = .25f))

private fun PagerState.transformFor(index: Int): PageTransform =
    if (nextColors) FlatPage else workspacePageTransform(workspacePageOffset(index, currentPage, currentPageOffsetFraction))

/** Ширина и предельная плотность тени по ведущему краю наезжающей страницы. */
private val PAGE_SHADOW_WIDTH = 24.dp
private const val PAGE_SHADOW_MAX_ALPHA = 0.22f

/** Ключи shared-bounds корней окон — те же, что ждут InspectScreen и AddEditScreen. */
private const val MENU_WINDOW_INSPECT = "inspect_container"
private const val MENU_WINDOW_ADD = "fab_container"

/** Ключ Koin для формы-страницы: отделяет её ViewModel от push-экрана редактирования. */

