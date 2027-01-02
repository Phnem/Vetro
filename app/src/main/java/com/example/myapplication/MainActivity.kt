package com.example.myapplication

import com.example.myapplication.ui.design.rememberTouchPhysics
import com.example.myapplication.ui.design.VetroDesign
import com.example.myapplication.ui.design.DesignSwitch
import com.example.myapplication.utils.runSuspendCatching
import com.example.myapplication.ui.shared.theme.iosOverscrollFactory
import androidx.compose.foundation.LocalOverscrollFactory
import android.content.Intent
import android.graphics.Color as AndroidGraphicsColor
import android.os.Build
import android.os.Bundle
import androidx.annotation.RequiresApi
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.fragment.app.FragmentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.myapplication.data.models.AppTheme
import com.example.myapplication.sync.ExternalListSyncCoordinator
import com.example.myapplication.ui.navigation.AppNavGraph
import com.example.myapplication.ui.navigation.isDeepLinkReady
import androidx.navigation.toRoute
import com.example.myapplication.ui.navigation.rememberStartupSplashState
import com.example.myapplication.ui.navigation.navigateToDetails
import com.example.myapplication.notifications.ACTION_OPEN_ANIME
import com.example.myapplication.notifications.EXTRA_OPEN_ANIME_ID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import androidx.navigation.NavDestination.Companion.hasRoute
import com.example.myapplication.sync.supabase.SupabaseAuthDeeplinkHandler
import io.github.jan.supabase.SupabaseClient
import com.example.myapplication.ui.shared.components.IosSheetScaffold
import com.example.myapplication.ui.update.UpdateSheet
import com.example.myapplication.ui.debug.FpsOverlay
import com.example.myapplication.ui.shared.LocalAdaptiveGlassEnabled
import com.example.myapplication.ui.shared.LocalModernUi
import com.example.myapplication.ui.shared.LocalFullBleedCards
import com.example.myapplication.ui.shared.mininotif.MiniNotifHost
import com.example.myapplication.ui.shared.back.LocalExteraBackEnabled
import com.example.myapplication.ui.shared.back.ProvideExteraBack
import com.example.myapplication.ui.shared.LocalWorkspaceSearch
import com.example.myapplication.ui.shared.WorkspaceSearchState
import com.example.myapplication.ui.shared.theme.OneUiTheme
import com.example.myapplication.ui.settings.SettingsViewModel
import org.koin.androidx.compose.koinViewModel
import org.koin.android.ext.android.inject

class MainActivity : FragmentActivity() {

    private val externalListSyncCoordinator: ExternalListSyncCoordinator by inject()
    private val supabaseClient: SupabaseClient by inject()
    private val animeLocalData: com.example.myapplication.data.local.AnimeLocalDataSource by inject()
    private val appUpdateManager: com.example.myapplication.update.AppUpdateManager by inject()
    private var startedOnce = false

    /** id тайтла из тапа по пушу «вышла новая серия»; открываем Details, когда граф готов. */
    private val pendingAnimeId = MutableStateFlow<String?>(null)

    /** Какой пункт настроек показать (кнопка «В настройки» в плеере); исполняет SettingsScreen. */
    private val pendingSettingsTarget = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                AndroidGraphicsColor.TRANSPARENT,
                AndroidGraphicsColor.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.auto(
                AndroidGraphicsColor.TRANSPARENT,
                AndroidGraphicsColor.TRANSPARENT
            )
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            // Иначе система может нарисовать непрозрачный скрим в status bar
            // поверх edge-to-edge контента при открытых шторках.
            window.disableStatusBarContrastEnforced()
        }
        handleSupabaseAuthDeeplink(intent)
        handleExternalListOAuthIntent(intent)
        handleOpenAnimeIntent(intent)
        handleOpenSettingsIntent(intent)

        setContent {
            val isSystemDark = isSystemInDarkTheme()
            val context = LocalContext.current

            val settingsViewModel: SettingsViewModel =
                koinViewModel(viewModelStoreOwner = this@MainActivity)
            val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()
            val updateManager: com.example.myapplication.update.AppUpdateManager = org.koin.compose.koinInject()
            val startupOverlayEligible by updateManager.startupOffer.collectAsStateWithLifecycle(initialValue = false)

            val useDarkTheme = when (settingsState.theme) {
                AppTheme.LIGHT -> false
                AppTheme.DARK -> true
                AppTheme.SYSTEM -> isSystemDark
            }

            // Вид приложения ставится до темы: её цвета, шрифты и формы уже читают его.
            val design = if (settingsState.devNextDesign) VetroDesign.Next else VetroDesign.Classic
            if (DesignSwitch.current != design) DesignSwitch.current = design
            if (DesignSwitch.dark != useDarkTheme) DesignSwitch.dark = useDarkTheme

            OneUiTheme(darkTheme = useDarkTheme) {
                val view = LocalView.current
                SideEffect {
                    val window = (view.context as? ComponentActivity)?.window ?: return@SideEffect
                    WindowCompat.getInsetsController(window, view).apply {
                        isAppearanceLightStatusBars = !useDarkTheme
                        isAppearanceLightNavigationBars = !useDarkTheme
                    }
                }
                val navController = rememberNavController()
                val navEntry by navController.currentBackStackEntryAsState()
                val destinationId = navEntry?.destination?.id
                val startupSplash = rememberStartupSplashState()
                val splashVisible = startupSplash.visible

                // Тап по пушу «вышла новая серия» → Details тайтла. Ждём, пока уйдёт сплэш
                // и граф будет не на логине: раньше push'ить Details некуда.
                val openAnimeId by pendingAnimeId.collectAsStateWithLifecycle()
                LaunchedEffect(openAnimeId, destinationId, splashVisible) {
                    val animeId = openAnimeId ?: return@LaunchedEffect
                    val destination = navEntry?.destination
                    if (splashVisible || !destination.isDeepLinkReady()) return@LaunchedEffect
                    pendingAnimeId.value = null
                    // Пуш открыт — прочитано и в колокольчике приложения.
                    runSuspendCatching { animeLocalData.markTitleUpdatesRead(animeId) }
                    // Из плеера «Выйти» зовёт сюда же: если Details этого тайтла уже под плеером, второй не кладём.
                    val shown = navEntry
                    val alreadyOnTitle = shown?.destination?.hasRoute<com.example.myapplication.ui.navigation.DetailsRoute>() == true &&
                        shown.toRoute<com.example.myapplication.ui.navigation.DetailsRoute>().animeId == animeId
                    if (!alreadyOnTitle) navController.navigateToDetails(animeId)
                }

                // «В настройки» из плеера: настройки — страница рабочей области под Home, поэтому сначала
                // снимаем всё, что лежит сверху (Details), а затем отдаём заявку экрану настроек.
                val openSettingsTarget by pendingSettingsTarget.collectAsStateWithLifecycle()
                LaunchedEffect(openSettingsTarget, destinationId, splashVisible) {
                    val target = openSettingsTarget ?: return@LaunchedEffect
                    val destination = navEntry?.destination
                    if (splashVisible || !destination.isDeepLinkReady()) return@LaunchedEffect
                    if (destination?.hasRoute<com.example.myapplication.ui.navigation.HomeRoute>() != true) {
                        // Успех меняет destinationId, и эффект запустится заново уже на Home.
                        if (navController.popBackStack<com.example.myapplication.ui.navigation.HomeRoute>(inclusive = false)) {
                            return@LaunchedEffect
                        }
                    }
                    pendingSettingsTarget.value = null
                    com.example.myapplication.ui.settings.help.SettingsSpotlight.request(target)
                }

                var showStartupUpdateOverlay by remember { mutableStateOf(false) }
                // Показываем, когда пользователю есть что сделать; убираем, только когда с релизом покончено
                // (иначе окно исчезало бы в тот момент, когда он нажал «Обновить» и пошла загрузка).
                val startupOverlayKeep by updateManager.startupOfferKeep.collectAsStateWithLifecycle(initialValue = false)
                LaunchedEffect(startupOverlayEligible, splashVisible) {
                    if (startupOverlayEligible && !splashVisible) showStartupUpdateOverlay = true
                }
                LaunchedEffect(startupOverlayKeep) {
                    if (!startupOverlayKeep) showStartupUpdateOverlay = false
                }

                fun dismissStartupUpdateOverlay() {
                    showStartupUpdateOverlay = false
                    updateManager.dismissStartupOffer()
                }

                BackHandler(enabled = showStartupUpdateOverlay) {
                    dismissStartupUpdateOverlay()
                }

                val overlayVisible = showStartupUpdateOverlay

                // Напоминание о поддержке — та же шторка: предложение обновиться в приоритете, а панель
                // держит последнее содержимое, пока уезжает вниз.
                val supportManager: com.example.myapplication.support.SupportReminderManager = org.koin.compose.koinInject()
                val supportOffer by supportManager.offer.collectAsStateWithLifecycle()
                val supportVisible = supportOffer != null && !overlayVisible
                var lastShowedSupport by remember { mutableStateOf(false) }
                var lastSupportOffer by remember { mutableStateOf<com.example.myapplication.support.SupportOffer?>(null) }
                val sheetShowsSupport = when {
                    overlayVisible -> false
                    supportVisible -> true
                    else -> lastShowedSupport
                }
                val displayedOffer = supportOffer ?: lastSupportOffer
                SideEffect {
                    lastShowedSupport = sheetShowsSupport
                    supportOffer?.let { lastSupportOffer = it }
                }
                BackHandler(enabled = supportVisible) { supportManager.dismiss() }
                com.example.myapplication.ui.support.SupportReminderTrigger(
                    manager = supportManager,
                    atHome = navEntry?.destination?.hasRoute<com.example.myapplication.ui.navigation.HomeRoute>() == true,
                    blocked = overlayVisible || splashVisible,
                )
                val supportScope = androidx.compose.runtime.rememberCoroutineScope()

                // Первая привязка коллекции к каталогу Vetro: стартует, когда сплэш ушёл и вход выполнен; экран закрывает приложение, пока идёт.
                val vetroGate: com.example.myapplication.mediacatalog.VetroLinkGate = org.koin.compose.koinInject()
                val vetroState by vetroGate.state.collectAsStateWithLifecycle()
                val stockCoverRunner: com.example.myapplication.mediacatalog.StockCoverRepairRunner = org.koin.compose.koinInject()
                LaunchedEffect(splashVisible, destinationId) {
                    if (!splashVisible && navEntry?.destination.isDeepLinkReady()) {
                        vetroGate.startIfNeeded()
                        // Заглушки вместо обложек: ждёт конца первой привязки и включённого сценария «умных моделей».
                        stockCoverRunner.start()
                    }
                }
                BackHandler(enabled = vetroState.showScreen) { }

                val workspaceSearch = remember { WorkspaceSearchState() }
                val overscrollFactory = remember { iosOverscrollFactory(this@MainActivity) }
                CompositionLocalProvider(
                    LocalAdaptiveGlassEnabled provides false,
                    LocalModernUi provides settingsState.modernUi,
                    LocalFullBleedCards provides settingsState.devFullBleedCards,
                    LocalExteraBackEnabled provides settingsState.devExteraBack,
                    LocalWorkspaceSearch provides workspaceSearch,
                    // iOS-«резинка» на краю всех списков и скроллов приложения (IosScroll.kt).
                    LocalOverscrollFactory provides overscrollFactory,
                    *rememberTouchPhysics(design == VetroDesign.Next),
                ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                ) {
                    // Предложение обновиться - та же iOS-шторка, что и в настройках (а не отдельная
                    // карточка со своим скримом): одна панель на всё приложение.
                    IosSheetScaffold(
                        sheetVisible = overlayVisible || supportVisible,
                        onDismiss = { if (overlayVisible) dismissStartupUpdateOverlay() else supportManager.dismiss() },
                        sheetHeightFraction = null,
                        content = {
                            // Dev-флаг «назад как в extera»: пока выключен, слой пропускает всё как есть.
                            ProvideExteraBack(enabled = settingsState.devExteraBack) {
                                AppNavGraph(
                                    navController = navController,
                                    settingsViewModel = settingsViewModel,
                                    startupSplash = startupSplash,
                                )
                            }
                        },
                        sheetContent = {
                            if (sheetShowsSupport && displayedOffer != null) {
                                com.example.myapplication.ui.support.SupportReminderSheet(
                                    language = settingsState.language,
                                    offer = displayedOffer,
                                    visible = supportVisible,
                                    manager = supportManager,
                                    onDonate = {
                                        supportManager.donateClicked()
                                        com.example.myapplication.ui.support.openSupportLink(context, com.example.myapplication.ui.shared.DONATION_URL)
                                    },
                                    onGithub = {
                                        // Сначала запоминаем, что GitHub принят (больше не предлагаем), потом открываем.
                                        supportScope.launch {
                                            supportManager.githubClicked()
                                            com.example.myapplication.ui.support.openSupportLink(context, com.example.myapplication.ui.shared.GITHUB_REPO_URL)
                                        }
                                    },
                                    onLater = { supportManager.dismiss() },
                                )
                            } else {
                                UpdateSheet(
                                    language = settingsState.language,
                                    manual = false,
                                    onDismiss = { dismissStartupUpdateOverlay() },
                                )
                            }
                        },
                    )

                    androidx.compose.animation.AnimatedVisibility(
                        visible = vetroState.showScreen,
                        enter = androidx.compose.animation.fadeIn(),
                        exit = androidx.compose.animation.fadeOut(),
                    ) {
                        com.example.myapplication.ui.vetrolink.VetroSyncScreen(
                            state = vetroState,
                            russian = settingsState.language == com.example.myapplication.network.AppLanguage.RU,
                            onSkip = vetroGate::dismiss,
                        )
                    }

                    if (settingsState.devFpsOverlay) {
                        FpsOverlay(modifier = Modifier.align(Alignment.TopStart))
                    }

                    // mininotif: хост плашек поверх всего приложения.
                    MiniNotifHost()
                }
                }
            }
        }
    }

    /**
     * Первый запуск проверяет обновление сам (сплэш и отложенный старт приложения); здесь - возвраты
     * из фона: приложение могло пролежать в памяти днями, а релиз выйти за это время. Срок давности
     * проверки короткий, поэтому лишних походов в GitHub нет.
     */
    override fun onStart() {
        super.onStart()
        if (startedOnce) appUpdateManager.refreshInBackground()
        startedOnce = true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSupabaseAuthDeeplink(intent)
        handleExternalListOAuthIntent(intent)
        handleOpenAnimeIntent(intent)
        handleOpenSettingsIntent(intent)
    }

    private fun handleOpenSettingsIntent(intent: Intent?) {
        if (intent?.action != com.example.myapplication.ui.settings.help.SettingsSpotlight.ACTION_OPEN_SETTINGS) return
        val target = intent.getStringExtra(com.example.myapplication.ui.settings.help.SettingsSpotlight.EXTRA_TARGET) ?: return
        pendingSettingsTarget.value = target
        intent.removeExtra(com.example.myapplication.ui.settings.help.SettingsSpotlight.EXTRA_TARGET)
    }

    /** Тап по пушу о новой серии: запоминаем id, навигация — когда NavHost дойдёт до Home. */
    private fun handleOpenAnimeIntent(intent: Intent?) {
        if (intent?.action != ACTION_OPEN_ANIME) return
        val animeId = intent.getStringExtra(EXTRA_OPEN_ANIME_ID) ?: return
        pendingAnimeId.value = animeId
        // Иначе поворот экрана/возврат в активити повторно открыл бы тот же тайтл.
        intent.removeExtra(EXTRA_OPEN_ANIME_ID)
    }

    private fun handleSupabaseAuthDeeplink(intent: Intent?) {
        SupabaseAuthDeeplinkHandler.handle(
            lifecycleOwner = this,
            supabase = supabaseClient,
            intent = intent,
            onConsumed = ::clearSupabaseAuthIntent,
        )
    }

    private fun clearSupabaseAuthIntent() {
        val current = intent ?: return
        val uri = current.data ?: return
        if (!SupabaseAuthDeeplinkHandler.isAuthCallback(uri)) return
        setIntent(Intent(current).apply { data = null })
    }

    private fun handleExternalListOAuthIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        externalListSyncCoordinator.handleOAuthRedirect(uri)
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
@Suppress("DEPRECATION")
private fun Window.disableStatusBarContrastEnforced() {
    isStatusBarContrastEnforced = false
}
