package com.example.myapplication.ui.settings

import com.example.myapplication.ui.design.step
import com.example.myapplication.ui.design.faded
import com.example.myapplication.ui.design.touchOnly
import androidx.compose.ui.graphics.SolidColor
import com.example.myapplication.ui.design.TravelsWith
import com.example.myapplication.ui.design.BrandOrange
import com.example.myapplication.ui.design.BrandOrangeBright
import com.example.myapplication.ui.design.Icon
import com.example.myapplication.ui.design.PaddingValues
import com.example.myapplication.ui.design.RoundedCornerShape
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.design.spacedBy
import com.example.myapplication.ui.design.nextColors
import com.example.myapplication.ui.redesign.ThemeSheet
import com.example.myapplication.ui.redesign.LanguageSheet
import com.example.myapplication.ui.shared.LocalNewDesign
import com.example.myapplication.ui.shared.theme.LightPalette
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import com.example.myapplication.data.local.ContentSection
import com.example.myapplication.ui.shared.mininotif.MiniNotif
import com.example.myapplication.ui.shared.theme.IosScroll
import com.example.myapplication.ui.shared.glassControl
import com.example.myapplication.ui.shared.rememberPinnableBackdrop
import com.example.myapplication.data.ai.byok.ByokConnector
import android.content.Intent
import androidx.core.net.toUri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.launch
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import com.example.myapplication.ui.shared.fadedBlurEffect
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.phnem.vetro.R
import com.example.myapplication.data.models.AppTheme
import com.example.myapplication.data.models.UiStrings
import com.example.myapplication.microml.MicroMlEngine
import com.example.myapplication.network.AppLanguage
import com.example.myapplication.ui.navigation.navigateToWelcome
import com.example.myapplication.ui.shared.rememberDockAutoHide
import com.example.myapplication.ui.shared.components.GlassMenuHeader
import com.example.myapplication.ui.shared.components.GrabberReservedTop
import com.example.myapplication.ui.shared.components.IosDialogAnimatedContent
import com.example.myapplication.ui.shared.components.IosIconWell
import com.example.myapplication.ui.shared.components.IosSelectionOption
import com.example.myapplication.ui.shared.components.IosSelectionSheet
import com.example.myapplication.ui.shared.components.IosSheetScaffold
import com.example.myapplication.ui.shared.components.IosListGroup
import com.example.myapplication.ui.shared.components.IosRow
import com.example.myapplication.ui.shared.components.IosSegmentedControl
import com.example.myapplication.ui.shared.DONATION_URL
import com.example.myapplication.ui.shared.components.IosSwitch
import com.example.myapplication.ui.shared.components.LocalSettingHelp
import com.example.myapplication.ui.shared.components.SettingHelpBinding
import com.example.myapplication.ui.shared.components.SettingHelpController
import com.example.myapplication.ui.shared.components.SettingHelpRequest
import com.example.myapplication.ui.settings.help.SettingHelpIds
import com.example.myapplication.ui.settings.help.SettingHelpText
import androidx.compose.material3.AlertDialog
import com.example.myapplication.ui.settings.help.SettingHelpSheet
import com.example.myapplication.ui.settings.help.SettingsSpotlight
import com.example.myapplication.ui.settings.help.SettingsSpotlightOverlay
import com.example.myapplication.ui.settings.help.SpotlightUi
import com.example.myapplication.ui.settings.help.settingHelpText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import com.example.myapplication.ui.shared.theme.rememberReducedMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import org.koin.compose.koinInject
import org.koin.core.qualifier.named
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.compose.material.icons.filled.NotificationsActive
import com.example.myapplication.ui.shared.theme.BrandDeepRed
import com.example.myapplication.ui.shared.theme.IosDesign
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.ui.shared.theme.SquircleShape
import com.example.myapplication.utils.DevRepairDbStrings
import com.example.myapplication.utils.formatApkSizeLabel
import com.example.myapplication.utils.getDevRepairDbStrings
import com.example.myapplication.utils.getTitleDubbingStrings
import com.example.myapplication.utils.TitleDubbingStrings
import com.example.myapplication.utils.getPlayerSettingsStrings
import com.example.myapplication.utils.getStrings
import com.example.myapplication.utils.Haptic
import com.example.myapplication.utils.performHaptic
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

// Ссылка живёт в ui/shared/Links.kt — её открывает ещё и меню дока рабочей области.

// Единая палитра icon-well по категориям (IosDesign.Category — один цвет = одна категория).
private val IconLanguage get() = IosDesign.Category.Language
private val IconAppearance get() = IosDesign.Category.Appearance
private val IconContent get() = IosDesign.Category.Media
private val IconCloud get() = IosDesign.Category.Account
private val IconContact get() = IosDesign.Category.Support
private val IconUpdate get() = IosDesign.Category.Update
private val IconUpdateReady get() = IosDesign.Category.Network
private val IconDonate get() = IosDesign.Category.Donate
private val IconDeveloper get() = IosDesign.Category.Storage

/**
 * Порядок элементов LazyColumn настроек по ключам: экран прокручивает к пункту по индексу, а у
 * LazyListState поиска по ключу нет. Меняете порядок `item(key = …)` ниже — меняйте и здесь.
 */
private val SETTINGS_ITEM_ORDER = listOf(
    "ai_card",
    "group_general",
    "group_security",
    "group_reminders",
    "group_account",
    "group_availability",
    "group_games",
    "group_smart_models",
    "group_about",
    "group_developer",
    "version_footer",
)

/** Ключ элемента списка, в котором живёт пункт с пояснением [helpId]. */
private fun spotlightItemKey(helpId: String): String? = when (helpId) {
    SettingHelpIds.AVAILABILITY_THRESHOLD -> "group_availability"
    else -> null
}

/** Описание пункта без своего текста: его же заголовок и подпись. */
private fun autoHelpText(binding: SettingHelpBinding): SettingHelpText? {
    val title = binding.autoTitle ?: return null
    return SettingHelpText(title = title, lead = binding.autoLead.orEmpty())
}

private sealed interface SettingsOverlaySheet {
    data object Help : SettingsOverlaySheet
    data object Cloud : SettingsOverlaySheet
    data object AiConnect : SettingsOverlaySheet
    data object PlaybackSources : SettingsOverlaySheet
    data object Contact : SettingsOverlaySheet
    data object Update : SettingsOverlaySheet
    data object MangaModels : SettingsOverlaySheet
    data class Picker(val key: String) : SettingsOverlaySheet
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SettingsScreen(
    navController: NavController,
    viewModel: SettingsViewModel,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    /**
     * Что делает «назад». null — кнопки в шапке нет: экран показан страницей рабочей области,
     * где уходить некуда, а системный Back перехватывает хозяин (TICKET-07).
     */
    onBack: (() -> Unit)? = null,
    /** Резерв снизу под чужой док (рабочая область). 0 — экран сам себе хозяин. */
    bottomInset: Dp = 0.dp,
    /**
     * Открыть панель подключения и синхронизации. Не-null только в рабочей области: там она
     * уехала из верхнего дока сюда отдельным пунктом. В старой навигации панель по-прежнему
     * висит в доке главной, и пункта здесь нет.
     */
    onOpenSyncPanel: (() -> Unit)? = null,
    /** Сообщает наружу, что открыта шторка/диалог: хозяин прячет док. */
    onOverlayVisibleChange: (Boolean) -> Unit = {},
    /** Список скроллится: хозяин переводит стекло своего дока в экономный режим. */
    onContentScrollChange: (Boolean) -> Unit = {},
    /** Автоскрытие (D9): скролл вниз прячет док хозяина, скролл вверх возвращает. */
    onDockVisibleChange: (Boolean) -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isDark = isAppInDarkTheme()
    val bg = IosDesign.groupedBackground(isDark)
    // Общий с меню серий и меню глав градиент — значение живёт в теме, а не тремя копиями по
    // экранам (две из них уже успели разъехаться в светлой теме).
    val newDesign = LocalNewDesign.current
    val settingsBackground = remember(isDark, nextColors) { IosDesign.screenGradient(isDark) }
    val textC = MaterialTheme.colorScheme.onBackground
    val view = LocalView.current
    val context = LocalContext.current
    val density = LocalDensity.current

    val strings = getStrings(uiState.language)
    val devRepairStrings = getDevRepairDbStrings(uiState.language)
    val titleDubbingStrings = getTitleDubbingStrings(uiState.language)
    val updateStrings = remember(uiState.language) { com.example.myapplication.update.updateStrings(uiState.language) }
    val updateManager: com.example.myapplication.update.AppUpdateManager = org.koin.compose.koinInject()
    val updateState by updateManager.state.collectAsStateWithLifecycle()
    val playerSettingsStrings = getPlayerSettingsStrings(uiState.language)

    var activeSheet by remember { mutableStateOf<SettingsOverlaySheet?>(null) }
    // Ключ из буфера, пока мастер AI Connect его не забрал.
    var clipboardAiKey by remember { mutableStateOf<String?>(null) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    // Пояснения к пунктам (удержание на строке) и сценарий «покажи пункт» из плеера.
    val help = remember { SettingHelpController() }
    val spotlightUi = remember { SpotlightUi() }
    val settingsStore: DataStore<Preferences> = koinInject(qualifier = named("settings"))
    val reducedMotion = rememberReducedMotion()
    val ruUi = uiState.language == AppLanguage.RU
    // Карточка сверху: у кого подключён ИИ. Читается с фонового потока (ключи лежат в зашифрованном хранилище) и обновляется,
    // когда мастер AI Connect добавил, заменил или убрал подключение.
    val audiobookPlayer: com.example.myapplication.audiobooks.ui.AudiobookPlayerState = koinInject()
    val byokConnector: ByokConnector = koinInject()
    val aiCardStrings = remember(ruUi) { AiCardStrings(ruUi) }
    val aiSummary by remember(byokConnector) {
        byokConnector.changes
            .map { AiConnectionSummary.of(byokConnector.allRoutes()) }
            .flowOn(kotlinx.coroutines.Dispatchers.Default)
    }.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(help.sheetOpen) { if (help.sheetOpen) activeSheet = SettingsOverlaySheet.Help }
    LaunchedEffect(activeSheet) { if (activeSheet != SettingsOverlaySheet.Help && help.sheetOpen) help.close() }
    var showDeveloperSection by rememberSaveable { mutableStateOf(false) }
    // Активный picker-лист: "lang" | "theme" | "content" | null.

    val importDbPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri -> uri?.let { viewModel.importDbFromFile(context, it) } }

    val anyOverlayVisible = activeSheet != null ||
        uiState.showTitleDubbingNoAiDialog
    LaunchedEffect(anyOverlayVisible) { onOverlayVisibleChange(anyOverlayVisible) }

    // Автоскрытие и экономный режим стекла для дока рабочей области: он соседний узел и про
    // скролл настроек сам не знает. Правило направления общее с главной (TICKET-04, D9).
    val dockAutoHide = rememberDockAutoHide()
    LaunchedEffect(dockAutoHide.visible) { onDockVisibleChange(dockAutoHide.visible) }
    DisposableEffect(Unit) {
        onDispose {
            onOverlayVisibleChange(false)
            onContentScrollChange(false)
            onDockVisibleChange(true)
        }
    }

    BackHandler(enabled = anyOverlayVisible) {
        when {
            uiState.showTitleDubbingNoAiDialog -> viewModel.dismissTitleDubbingNoAiDialog()
            else -> activeSheet = null
        }
    }

    // Мягкий блюр фона под модальными листами (§10, но без ударной физики — тут sheet).
    // Радиус постоянный, проявляется размытая копия (см. fadedBlurEffect); значение читается в
    // слое — анимация не пересобирает экран настроек.
    val backgroundBlur = animateFloatAsState(
        targetValue = if (activeSheet != null) 1f else 0f,
        animationSpec = tween(300),
        label = "backgroundBlur"
    )

    LaunchedEffect(uiState.importDbMessage) {
        val msg = uiState.importDbMessage ?: return@LaunchedEffect
        MiniNotif.show(context, msg)
        viewModel.clearImportDbMessage()
    }
    LaunchedEffect(uiState.repairDbMessage) {
        val msg = uiState.repairDbMessage ?: return@LaunchedEffect
        MiniNotif.show(context, msg, long = true)
        viewModel.clearRepairDbMessage()
    }
    LaunchedEffect(uiState.titleDubbingMessage) {
        val msg = uiState.titleDubbingMessage ?: return@LaunchedEffect
        MiniNotif.show(context, msg, long = true)
        viewModel.clearTitleDubbingMessage()
    }

    if (uiState.showTitleDubbingNoAiDialog) {
        TitleDubbingNoAiDialog(
            strings = titleDubbingStrings,
            onConnect = {
                performHaptic(view, Haptic.Light)
                viewModel.dismissTitleDubbingNoAiDialog()
                activeSheet = SettingsOverlaySheet.AiConnect
            },
            onDismiss = { performHaptic(view, Haptic.Light); viewModel.dismissTitleDubbingNoAiDialog() },
        )
    }
    uiState.fullEnrichmentPromptGapCount?.let { gapCount ->
        FullEnrichmentPromptDialog(gapCount = gapCount, viewModel = viewModel)
    }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize()) {
    CompositionLocalProvider(LocalSettingHelp provides help) {
    IosSheetScaffold(
        sheetVisible = activeSheet != null,
        onDismiss = { activeSheet = null },
        sheetHeightFraction = null,
        // Все шторки настроек — та же панель, что и в остальном приложении (iosSheetContainer).
        // Раньше здесь стоял Transparent, и каждая шторка рисовала свою плавающую карточку.
        sheetContainerColor = null,
        showGrabber = true,
        // Режим extera: поля вокруг вдавленного экрана настроек — тот же градиент, что у списка.
        backdropBrush = settingsBackground,
        content = {
      CompositionLocalProvider(com.example.myapplication.ui.shared.components.LocalSettingHelpAuto provides true) {
      Box(modifier = Modifier.fillMaxSize()) {
        // Единый backdrop: список настроек пишет в него свой контент через layerBackdrop,
        // а плавающие стеклянные элементы (шапка, Share-FAB) сэмплируют его → настоящее
        // жидкое стекло с преломлением контента под ними (как бегунок рейтинга сэмплирует трек).
        val backdrop = rememberLayerBackdrop {
            drawRect(brush = settingsBackground)
            drawContent()
        }
        with(sharedTransitionScope) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // Постоянный слой вместо Modifier.blur: тот добавлял слой в цепочку только при
                    // радиусе > 0, то есть над layerBackdrop при каждом открытии листа.
                    .graphicsLayer {
                        val amount = backgroundBlur.value
                        renderEffect = fadedBlurEffect(SETTINGS_SHEET_BLUR.toPx(), amount)
                        clip = amount > 0.01f
                    }
                    .sharedBounds(
                        rememberSharedContentState(key = "settings_container"),
                        animatedVisibilityScope = animatedVisibilityScope,
                        // ScaleToBounds вместо RemeasureToBounds: список настроек не переразмечается
                        // каждый кадр открытия/закрытия (осн. причина падения FPS 120→105), а
                        // масштабируется на этапе отрисовки. Анимация сохранена (§ perf).
                        resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
                        clipInOverlayDuringTransition = OverlayClip(SquircleShape(IosDesign.RadiusLg))
                    )
                    .clip(SquircleShape(IosDesign.RadiusLg))
                    // На рабочей области нового дизайна под списком лежит пейзаж; отдельный экран рисует свой фон.
                    .background(if (nextColors && onBack == null) SolidColor(Color.Transparent) else settingsBackground)
            ) {
                val listState = rememberLazyListState()
                TravelsWith(listState)
                val settingsScrollInProgress by remember {
                    derivedStateOf { listState.isScrollInProgress }
                }
                LaunchedEffect(settingsScrollInProgress) {
                    onContentScrollChange(settingsScrollInProgress)
                }

                // «Покажи пункт»: прокрутить к нему, плавно мигнуть, а в самый первый раз ещё и показать
                // указателем, как удержанием открывается описание. Заявку ставит плеер (MainActivity).
                val spotlightTarget by SettingsSpotlight.target.collectAsStateWithLifecycle()
                val spotlightReady by SettingsSpotlight.pageReady.collectAsStateWithLifecycle()
                LaunchedEffect(spotlightTarget, spotlightReady) {
                    val id = spotlightTarget ?: return@LaunchedEffect
                    // Страница рабочей области сообщает о готовности сама; отдельный экран (есть «назад») готов сразу.
                    if (!spotlightReady && onBack == null) return@LaunchedEffect
                    try {
                        val index = spotlightItemKey(id)?.let { SETTINGS_ITEM_ORDER.indexOf(it) } ?: -1
                        if (index >= 0) {
                            val viewport = listState.layoutInfo.viewportSize.height
                            listState.animateScrollToItem(index, scrollOffset = -(viewport / 3))
                        }
                        delay(300)
                        help.pulse(id, times = 3, reducedMotion = reducedMotion)
                        val seen = settingsStore.data.first()[SettingsSpotlight.TUTORIAL_SEEN] == true
                        val bounds = help.bounds[id]
                        if (!seen && bounds != null) {
                            val to = Offset(bounds.left + bounds.width * 0.42f, bounds.center.y)
                            val from = to + Offset(with(density) { 90.dp.toPx() }, with(density) { 170.dp.toPx() })
                            spotlightUi.pressAt(to, from, reducedMotion)
                            help.open(
                                SettingHelpRequest(
                                    binding = SettingHelpBinding(
                                        id = id,
                                        checked = uiState.availabilityThreshold,
                                        onToggle = { viewModel.setAvailabilityThreshold(it) },
                                    ),
                                    onGo = null,
                                    fromTutorial = true,
                                ),
                            )
                            spotlightUi.release()
                            delay(700)
                            settingsStore.edit { it[SettingsSpotlight.TUTORIAL_SEEN] = true }
                            spotlightUi.hintVisible = true
                            delay(6_000)
                            spotlightUi.hintVisible = false
                        }
                    } finally {
                        SettingsSpotlight.finish()
                    }
                }

                LazyColumn(
                    flingBehavior = IosScroll.flingBehavior(),
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        // Строго ПОСЛЕ layerBackdrop: над узлом-провайдером бэкдропа лишних
                        // модификаторов не заводим (правило кодовой базы).
                        .layerBackdrop(backdrop)
                        .nestedScroll(dockAutoHide.connection),
                    contentPadding = PaddingValues(
                        // Резерв под плавающую стеклянную шапку (§11): statusBar + пузырёк 48 + отступы.
                        top = statusBarTop + 76.dp,
                        // Снизу резервируем ровно занятое место: нав-панель, док (его высоту
                        // присылает вызывающий) и воздух. Прежние 120dp ПОВЕРХ инсета дока были
                        // ничем не заняты — список прокручивался на пол-экрана мимо последнего
                        // пункта, и это читалось как сломанный overscroll.
                        bottom = 24.dp + bottomInset + navigationBarBottom,
                    ),
                    verticalArrangement = spacedBy(30.dp),
                ) {
                    // Карточка ИИ-подключения (2×4): первой в списке. Нажатие открывает мастер AI Connect: подключить ключ или сменить.
                    item(key = "ai_card") {
                        AiConnectionCard(
                            strings = aiCardStrings,
                            summary = aiSummary,
                            isDark = isDark,
                            onClick = {
                                performHaptic(view, Haptic.Light)
                                activeSheet = SettingsOverlaySheet.AiConnect
                            },
                            onPasteFromClipboard = {
                                performHaptic(view, Haptic.Light)
                                val key = clipboardKey(clipboard.getText()?.text)
                                if (key == null) {
                                    MiniNotif.show(context, aiCardStrings.clipboardEmpty)
                                } else {
                                    clipboardAiKey = key
                                    activeSheet = SettingsOverlaySheet.AiConnect
                                }
                            },
                        )
                    }

                    // ГРУППА: Общие (picker-строки → bottom sheet со списком).
                    item(key = "group_general") {
                        IosListGroup(
                            isDark = isDark,
                            rows = listOf(
                                {
                                    IosRow(
                                        title = if (uiState.language == AppLanguage.RU) "Дополнительные источники" else "Additional sources",
                                        subtitle = if (uiState.language == AppLanguage.RU) {
                                            "WebDAV, Jellyfin и Emby"
                                        } else {
                                            "WebDAV, Jellyfin and Emby"
                                        },
                                        isDark = isDark,
                                        icon = Icons.Filled.PlayCircle,
                                        help = SettingHelpBinding(SettingHelpIds.PLAYBACK_SOURCES),
                                        iconWell = false,
                                        showChevron = true,
                                        onClick = { performHaptic(view, Haptic.Light); activeSheet = SettingsOverlaySheet.PlaybackSources },
                                    )
                                },
                                {
                                    IosRow(
                                        title = strings.languageCardTitle,
                                        isDark = isDark,
                                        iconRes = R.drawable.hugeicon_language,
                                        help = SettingHelpBinding(SettingHelpIds.LANGUAGE),
                                        iconWell = false,
                                        value = if (uiState.language == AppLanguage.RU) "Русский" else "English",
                                        showChevron = true,
                                        onClick = { performHaptic(view, Haptic.Light); activeSheet = SettingsOverlaySheet.Picker("lang") },
                                    )
                                },
                                {
                                    IosRow(
                                        title = strings.themeTitle,
                                        isDark = isDark,
                                        iconRes = R.drawable.hugeicon_appearance,
                                        help = SettingHelpBinding(SettingHelpIds.THEME),
                                        iconWell = false,
                                        value = when (uiState.theme) {
                                            AppTheme.LIGHT -> strings.themeLight
                                            AppTheme.DARK -> strings.themeDark
                                            AppTheme.SYSTEM -> strings.themeSystem
                                        },
                                        showChevron = true,
                                        onClick = { performHaptic(view, Haptic.Light); activeSheet = SettingsOverlaySheet.Picker("theme") },
                                    )
                                },
                            ),
                        )
                    }

                    item(key = "group_security") {
                        IosListGroup(
                            isDark = isDark,
                            rows = listOf({
                                com.example.myapplication.security.BiometricLockSettingRow(
                                    ru = uiState.language == AppLanguage.RU,
                                    isDark = isDark,
                                )
                            }),
                        )
                    }

                    item(key = "group_reminders") {
                        IosListGroup(
                            isDark = isDark,
                            rows = listOf({
                                com.example.myapplication.reminders.AbandonedRemindersSettingRow(
                                    ru = uiState.language == AppLanguage.RU,
                                    isDark = isDark,
                                )
                            }),
                        )
                    }

                    // ГРУППА: Аккаунт / связь.
                    item(key = "group_account") {
                        IosListGroup(
                            isDark = isDark,
                            rows = listOf(
                                {
                                    IosRow(
                                        title = strings.cloudSettingsTitle,
                                        subtitle = strings.cloudSettingsSubtitle,
                                        isDark = isDark,
                                        iconRes = R.drawable.hugeicon_account,
                                        help = SettingHelpBinding(SettingHelpIds.CLOUD),
                                        iconWell = false,
                                        showChevron = true,
                                        onClick = { performHaptic(view, Haptic.Light); activeSheet = SettingsOverlaySheet.Cloud },
                                    )
                                },
                                *(if (onOpenSyncPanel != null) {
                                    // Панель подключения: в рабочей области она уехала из
                                    // верхнего дока сюда. Подписи зашиты рядом — в UiStrings
                                    // свободных полей почти не осталось (252 из 254).
                                    val ru = uiState.language == AppLanguage.RU
                                    arrayOf<@Composable () -> Unit>({
                                        IosRow(
                                            title = if (ru) "Синхронизация" else "Sync",
                                            subtitle = if (ru) {
                                                "Аккаунты, списки и проверка новых серий"
                                            } else {
                                                "Accounts, lists and episode checks"
                                            },
                                            isDark = isDark,
                                            icon = Icons.Filled.Sync,
                                            help = SettingHelpBinding(SettingHelpIds.SYNC),
                                            iconWell = false,
                                            showChevron = true,
                                            onClick = { performHaptic(view, Haptic.Light); onOpenSyncPanel() },
                                        )
                                    })
                                } else emptyArray()),
                                {
                                    MangaAutoTranslateRow(
                                        language = uiState.language,
                                        isDark = isDark,
                                        onHaptic = { performHaptic(view, Haptic.Light) },
                                        onOpenModels = { activeSheet = SettingsOverlaySheet.MangaModels },
                                    )
                                },
                                {
                                    IosRow(
                                        title = playerSettingsStrings.autoSkipTitle,
                                        subtitle = playerSettingsStrings.autoSkipSubtitle,
                                        isDark = isDark,
                                        icon = Icons.Filled.FastForward,
                                        help = SettingHelpBinding(
                                            id = SettingHelpIds.AUTO_SKIP,
                                            checked = uiState.autoSkipSegments,
                                            onToggle = { viewModel.setAutoSkipSegments(it) },
                                        ),
                                        iconWell = false,
                                        trailing = {
                                            IosSwitch(
                                                checked = uiState.autoSkipSegments,
                                                onCheckedChange = {
                                                    performHaptic(view, Haptic.Light)
                                                    viewModel.setAutoSkipSegments(it)
                                                },
                                            )
                                        },
                                    )
                                },
                                {
                                    IosRow(
                                        title = playerSettingsStrings.autoNextTitle,
                                        subtitle = playerSettingsStrings.autoNextSubtitle,
                                        isDark = isDark,
                                        icon = Icons.Filled.SkipNext,
                                        help = SettingHelpBinding(
                                            id = SettingHelpIds.AUTO_NEXT,
                                            checked = uiState.autoNextEpisode,
                                            onToggle = { viewModel.setAutoNextEpisode(it) },
                                        ),
                                        iconWell = false,
                                        trailing = {
                                            IosSwitch(
                                                checked = uiState.autoNextEpisode,
                                                onCheckedChange = {
                                                    performHaptic(view, Haptic.Light)
                                                    viewModel.setAutoNextEpisode(it)
                                                },
                                            )
                                        },
                                    )
                                },
                                {
                                    IosRow(
                                        title = strings.contactTitle,
                                        subtitle = strings.contactSubtitle,
                                        isDark = isDark,
                                        iconRes = R.drawable.hugeicon_contact,
                                        help = SettingHelpBinding(SettingHelpIds.CONTACT),
                                        iconWell = false,
                                        showChevron = true,
                                        onClick = { performHaptic(view, Haptic.Light); activeSheet = SettingsOverlaySheet.Contact },
                                    )
                                },
                            ),
                        )
                    }

                    // ГРУППА: Порог доступности (уведомление о серии ждёт озвучек). Позиция — в SETTINGS_ITEM_ORDER.
                    item(key = "group_availability") {
                        IosListGroup(
                            isDark = isDark,
                            rows = listOf({
                                IosRow(
                                    title = if (ruUi) "Порог доступности" else "Availability threshold",
                                    subtitle = if (ruUi) "Уведомление, когда серию уже озвучили" else "Notify once the episode is dubbed",
                                    isDark = isDark,
                                    icon = Icons.Filled.NotificationsActive,
                                    iconWell = false,
                                    help = SettingHelpBinding(
                                        id = SettingHelpIds.AVAILABILITY_THRESHOLD,
                                        checked = uiState.availabilityThreshold,
                                        onToggle = { viewModel.setAvailabilityThreshold(it) },
                                    ),
                                    trailing = {
                                        IosSwitch(
                                            checked = uiState.availabilityThreshold,
                                            onCheckedChange = {
                                                performHaptic(view, Haptic.Light)
                                                viewModel.setAvailabilityThreshold(it)
                                            },
                                        )
                                    },
                                )
                            }),
                        )
                    }

                    // ГРУППА: разделы приложения. Выключенный раздел пропадает везде, записи не удаляются.
                    item(key = "group_sections") {
                        IosListGroup(
                            isDark = isDark,
                            rows = contentSectionRows(ruUi).map { row ->
                                {
                                    IosRow(
                                        title = row.title,
                                        subtitle = row.subtitle,
                                        isDark = isDark,
                                        icon = row.icon,
                                        iconWell = false,
                                        trailing = {
                                            IosSwitch(
                                                checked = row.section in uiState.sections,
                                                onCheckedChange = {
                                                    performHaptic(view, Haptic.Light)
                                                    // Плеер выключенных книг убирается вместе с разделом: звучать ему нечем управлять.
                                                    if (row.section == ContentSection.BOOKS && !it) audiobookPlayer.controller?.pause()
                                                    viewModel.setSection(row.section, it)
                                                },
                                            )
                                        },
                                    )
                                }
                            },
                        )
                    }

                    // ГРУППА: Умные модели (три тумблера моделей и добровольный сбор данных).
                    item(key = "group_smart_models") {
                        SmartModelsGroup(ru = strings.languageName == "RU", isDark = isDark)
                    }

                    // ГРУППА: О приложении.
                    item(key = "group_about") {
                        val updateAvailable = updateState is com.example.myapplication.update.UpdateState.Available ||
                            updateState is com.example.myapplication.update.UpdateState.Ready ||
                            updateState is com.example.myapplication.update.UpdateState.NeedsPermission
                        val updateValue: String? = when (val u = updateState) {
                            is com.example.myapplication.update.UpdateState.Checking -> updateStrings.rowChecking
                            is com.example.myapplication.update.UpdateState.Available -> updateStrings.rowAvailable(u.release.tag)
                            is com.example.myapplication.update.UpdateState.Downloading -> updateStrings.rowDownloading((u.fraction * 100).toInt())
                            is com.example.myapplication.update.UpdateState.Ready,
                            is com.example.myapplication.update.UpdateState.NeedsPermission -> updateStrings.rowReady
                            is com.example.myapplication.update.UpdateState.Failed -> updateStrings.rowFailed
                            else -> null
                        }
                        IosListGroup(
                            isDark = isDark,
                            rows = listOf(
                                {
                                    IosRow(
                                        title = updateStrings.rowTitle,
                                        isDark = isDark,
                                        iconRes = R.drawable.hugeicon_update,
                                        help = SettingHelpBinding(SettingHelpIds.UPDATE),
                                        iconWell = false,
                                        value = updateValue,
                                        valueColor = if (updateAvailable) IconUpdateReady else null,
                                        showChevron = true,
                                        onClick = {
                                            performHaptic(view, Haptic.Light)
                                            // Окно уже открыто здесь: предложение при запуске для этого релиза не нужно.
                                            updateManager.dismissStartupOffer()
                                            activeSheet = SettingsOverlaySheet.Update
                                        },
                                    )
                                },
                                {
                                    IosRow(
                                        title = strings.donationCardTitle,
                                        subtitle = strings.donationCardSubtitle,
                                        isDark = isDark,
                                        iconRes = R.drawable.hugeicon_donate,
                                        help = SettingHelpBinding(SettingHelpIds.DONATION),
                                        iconWell = false,
                                        showChevron = true,
                                        onClick = {
                                            performHaptic(view, Haptic.Light)
                                            context.startActivity(Intent(Intent.ACTION_VIEW, DONATION_URL.toUri()))
                                        },
                                    )
                                },
                                {
                                    IosRow(
                                        title = strings.devSectionTitle,
                                        isDark = isDark,
                                        iconRes = R.drawable.hugeicon_developer,
                                        iconWell = false,
                                        chevronExpanded = showDeveloperSection,
                                        help = SettingHelpBinding(SettingHelpIds.DEV_SECTION),
                                        onClick = {
                                            performHaptic(view, Haptic.Light)
                                            showDeveloperSection = !showDeveloperSection
                                        },
                                    )
                                },
                            ),
                        )
                    }

                    // ГРУППА: Разработчик (раскрывается).
                    item(key = "group_developer") {
                        AnimatedVisibility(
                            visible = showDeveloperSection,
                            enter = expandVertically(animationSpec = tween(300)) + fadeIn(tween(300)),
                            exit = shrinkVertically(animationSpec = tween(220)) + fadeOut(tween(180)),
                        ) {
                            DeveloperGroups(
                                strings = strings,
                                uiState = uiState,
                                isDark = isDark,
                                onNextDesignToggle = { performHaptic(view, Haptic.Light); viewModel.setDevNextDesign(it) },
                                onMirrorDbToggle = { performHaptic(view, Haptic.Light); viewModel.setDevMirrorDb(it) },
                                onHideShareToggle = { performHaptic(view, Haptic.Light); viewModel.setDevHideShare(it) },
                                onFpsOverlayToggle = { performHaptic(view, Haptic.Light); viewModel.setDevFpsOverlay(it) },
                                onFullBleedCardsToggle = { performHaptic(view, Haptic.Light); viewModel.setDevFullBleedCards(it) },
                                onExperimentalGridToggle = { performHaptic(view, Haptic.Light); viewModel.setDevExperimentalGrid(it) },
                                onNewBooksToggle = { performHaptic(view, Haptic.Light); viewModel.setDevNewBooks(it) },
                                onLegacySplashToggle = { performHaptic(view, Haptic.Light); viewModel.setDevLegacySplash(it) },
                                onAlphaUpdatesToggle = { performHaptic(view, Haptic.Light); viewModel.setDevAlphaUpdates(it) },
                                onExportLogs = { performHaptic(view, Haptic.Light); viewModel.exportLogs(context) },
                                onExportPdf = { performHaptic(view, Haptic.Light); viewModel.exportCollectionPdf(context) },
                                onImportDb = { performHaptic(view, Haptic.Light); importDbPicker.launch("*/*") },
                            )
                        }
                    }

                    item(key = "version_footer") {
                        if (uiState.currentVersion.isNotBlank()) {
                            Text(
                                text = "Vetro · ${uiState.currentVersion}",
                                color = textC.copy(alpha = 0.4f),
                                fontFamily = SnProFamily,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }

                // Плавающая стеклянная шапка (§11): пузырёк-назад + капсула-заголовок скользят
                // поверх прокручиваемого списка (единый компонент с Details / AddEdit).
                GlassMenuHeader(
                    backdrop = backdrop,
                    title = strings.settingsScreenTitle,
                    onBack = onBack,
                    isDark = isDark,
                    contentColor = textC,
                    iconModifier = Modifier.sharedElement(
                        rememberSharedContentState(key = "settings_icon"),
                        animatedVisibilityScope = animatedVisibilityScope,
                    ),
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }

            // Share FAB (стеклянный) — сохранён.
            if (!uiState.devHideShareButton) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(bottom = 24.dp + bottomInset, end = 24.dp)
                ) {
                    val shareBackdrop = rememberPinnableBackdrop(backdrop)
                    // Тот же рецепт жидкого стекла, что у бегунка рейтинга: сэмплируем
                    // общий backdrop списка, слабый blur + крупная линза преломляют контент
                    // под кнопкой, сверху — стеклянный блик и светлая окантовка.
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .glassControl(shareBackdrop, CircleShape) {
                                drawBackdrop(
                                    backdrop = shareBackdrop,
                                    shape = { CircleShape },
                                    effects = {
                                        vibrancy()
                                        blur(2f.dp.toPx())
                                        lens(16f.dp.toPx(), 44f.dp.toPx())
                                    },
                                )
                                    .background(
                                        Brush.verticalGradient(
                                            0f to Color.White.copy(alpha = 0.22f),
                                            0.5f to Color.Transparent,
                                            1f to Color.Black.copy(alpha = 0.10f),
                                        ),
                                        CircleShape,
                                    )
                                    .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = touchOnly,
                                onClick = { performHaptic(view, Haptic.Light); viewModel.shareApp(context) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Share",
                            tint = textC,
                            modifier = Modifier.size(26.dp).offset(x = (-2).dp)
                        )
                    }
                }
            }
        }

      }
      }
        },
        sheetContent = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(top = GrabberReservedTop, bottom = 8.dp),
            ) {
                when {
                    activeSheet == SettingsOverlaySheet.Help -> {
                        val request = help.request
                        val text = request?.let { settingHelpText(it.binding.id, ruUi) ?: autoHelpText(it.binding) }
                        if (request != null && text != null) {
                            SettingHelpSheet(
                                request = request,
                                text = text,
                                ru = ruUi,
                                isDark = isDark,
                                onBack = { help.close(); activeSheet = null },
                                onGo = { help.close(); request.onGo?.invoke() },
                                extra = if (request.binding.id == SettingHelpIds.CONTRIBUTION) {
                                    { ContributionPreviewBlock(ruUi) }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                    newDesign && activeSheet == SettingsOverlaySheet.Picker("lang") -> LanguageSheet(
                        title = strings.languageCardTitle,
                        russian = uiState.language == AppLanguage.RU,
                        isDark = isDark,
                        onSelect = { russian ->
                            performHaptic(view, Haptic.Light)
                            viewModel.setLanguage(if (russian) AppLanguage.RU else AppLanguage.EN)
                            activeSheet = null
                        },
                    )
                    newDesign && activeSheet == SettingsOverlaySheet.Picker("theme") -> ThemeSheet(
                        title = strings.themeTitle,
                        labels = listOf(strings.themeLight, strings.themeDark, strings.themeSystem),
                        selected = uiState.theme,
                        isDark = isDark,
                        // Шторка остаётся открытой: тема видна сразу, её можно сравнить с соседней.
                        onSelect = { performHaptic(view, Haptic.Light); viewModel.setTheme(it) },
                    )
                    activeSheet == SettingsOverlaySheet.Picker("lang") -> IosSelectionSheet(
                        title = strings.languageCardTitle,
                        options = listOf(
                            IosSelectionOption("English", Icons.Outlined.Language, IconLanguage),
                            IosSelectionOption("Русский", Icons.Outlined.Language, IconLanguage),
                        ),
                        selectedIndex = if (uiState.language == AppLanguage.RU) 1 else 0,
                        isDark = isDark,
                        cardCornerRadius = 22.dp,
                        onSelect = { i ->
                            performHaptic(view, Haptic.Light)
                            viewModel.setLanguage(if (i == 1) AppLanguage.RU else AppLanguage.EN)
                            activeSheet = null
                        },
                    )
                    activeSheet == SettingsOverlaySheet.Picker("theme") -> IosSelectionSheet(
                        title = strings.themeTitle,
                        options = listOf(
                            IosSelectionOption(strings.themeLight, Icons.Outlined.LightMode, IconAppearance),
                            IosSelectionOption(strings.themeDark, Icons.Outlined.DarkMode, IconAppearance),
                            IosSelectionOption(strings.themeSystem, Icons.Outlined.BrightnessAuto, IconAppearance),
                        ),
                        selectedIndex = when (uiState.theme) {
                            AppTheme.LIGHT -> 0
                            AppTheme.DARK -> 1
                            AppTheme.SYSTEM -> 2
                        },
                        isDark = isDark,
                        cardCornerRadius = 22.dp,
                        onSelect = { i ->
                            performHaptic(view, Haptic.Light)
                            viewModel.setTheme(
                                when (i) {
                                    0 -> AppTheme.LIGHT
                                    1 -> AppTheme.DARK
                                    else -> AppTheme.SYSTEM
                                }
                            )
                            activeSheet = null
                        },
                    )
                    activeSheet == SettingsOverlaySheet.Cloud -> CloudSettingsSheet(
                        onDismiss = { activeSheet = null },
                        onLogout = { activeSheet = null; navController.navigateToWelcome() },
                    )
                    activeSheet == SettingsOverlaySheet.AiConnect -> AiConnectSheet(
                        onDismiss = { activeSheet = null },
                        initialKey = clipboardAiKey,
                        onInitialKeyConsumed = { clipboardAiKey = null },
                    )
                    activeSheet == SettingsOverlaySheet.PlaybackSources -> PlaybackSourcesSettingsSheet(
                        language = uiState.language,
                        onDismiss = { activeSheet = null },
                    )
                    activeSheet == SettingsOverlaySheet.MangaModels -> MangaModelsSheet(
                        language = uiState.language,
                        onDismiss = { activeSheet = null },
                    )
                    activeSheet == SettingsOverlaySheet.Contact -> ContactSheet(
                        onDismiss = { activeSheet = null },
                    )
                    activeSheet == SettingsOverlaySheet.Update -> com.example.myapplication.ui.update.UpdateSheet(
                        language = uiState.language,
                        manual = true,
                        onDismiss = { activeSheet = null },
                    )
                }
            }
        },
    )
    }
    SettingsSpotlightOverlay(ui = spotlightUi, ru = ruUi)
    }
}

/**
 * Локальный ИИ в разделе разработчика одним пунктом: состояние трёх пакетов моделей в подписи, по нажатию
 * окно с возвратом к предыдущей версии каждого пакета и теневыми счётчиками. Названия из коллекции не
 * хранятся и никуда не уходят.
 */
@Composable
private fun DevAiRow(ru: Boolean, isDark: Boolean, devIcon: Color) {
    val microMl = org.koin.compose.koinInject<MicroMlEngine>()
    val titleMatch = org.koin.compose.koinInject<com.example.myapplication.domain.titleidentityintegration.TitleIdentityService>()
    val controls by microMl.controlRevision.collectAsStateWithLifecycle()
    val status = androidx.compose.runtime.produceState(initialValue = "…", microMl, controls, ru) {
        value = microMl.status().joinToString(" · ") { st ->
            val name = st.pack.key.replaceFirstChar { it.uppercase() }
            when (st.state) {
                MicroMlEngine.PackState.READY -> "$name ✓" + if (st.rolledBack) " (prev)" else ""
                MicroMlEngine.PackState.DISABLED -> "$name ${if (ru) "выкл" else "off"}"
                MicroMlEngine.PackState.SUSPENDED -> "$name ${if (ru) "сбой" else "failed"}"
                MicroMlEngine.PackState.MISSING -> "$name ${if (ru) "нет пакета" else "no pack"}"
            }
        }
    }
    var open by remember { mutableStateOf(false) }
    IosRow(
        title = if (ru) "Локальный ИИ" else "Local AI",
        subtitle = status.value,
        isDark = isDark,
        icon = Icons.Filled.Code,
        iconBackground = devIcon,
        showChevron = true,
        onClick = { open = true },
        help = SettingHelpBinding(SettingHelpIds.DEV_AI),
    )
    if (open) {
        val observed = microMl.shadowCounts().entries.sortedByDescending { it.value }.take(6)
        val matchObserved = titleMatch.shadowCounts().entries
            .groupBy({ it.key.split(':').getOrNull(1).orEmpty() }, { it.value })
            .mapValues { (_, counts) -> counts.sum() }
            .entries.sortedByDescending { it.value }.take(5)
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = { TextButton(onClick = { open = false }) { Text(if (ru) "Закрыть" else "Close") } },
            title = { Text(if (ru) "Локальный ИИ" else "Local AI") },
            text = {
                Column(verticalArrangement = spacedBy(10.dp)) {
                    MicroMlEngine.Pack.values().forEach { pack ->
                        var previous by remember(pack) { mutableStateOf(microMl.isRolledBack(pack)) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = pack.key.replaceFirstChar { it.uppercase() } +
                                    if (ru) " — предыдущая версия" else " — previous version",
                                modifier = Modifier.weight(1f),
                            )
                            IosSwitch(checked = previous, onCheckedChange = { on -> microMl.setRolledBack(pack, on); previous = on })
                        }
                    }
                    Text(
                        text = if (ru) "Если версии нет, используются обычные правила Vetro." else "Vetro's standard rules are used if a version is unavailable.",
                        fontSize = 12.sp,
                    )
                    val lines = buildList {
                        if (matchObserved.isNotEmpty()) add("TitleMatch: " + matchObserved.joinToString(" · ") { "${it.key} ${it.value}" })
                        if (observed.isNotEmpty()) add("MicroML: " + observed.joinToString(" · ") { "${it.key.substringAfter(':')} ${it.value}" })
                    }
                    if (lines.isEmpty()) {
                        Text(if (ru) "Наблюдений пока нет." else "No observations yet.", fontSize = 12.sp)
                    } else {
                        lines.forEach { Text(it, fontSize = 12.sp) }
                    }
                }
            },
        )
    }
}

/** Группы раздела «Разработчик» в iOS-стиле. */
@Composable
private fun DeveloperGroups(
    strings: UiStrings,
    uiState: SettingsUiState,
    isDark: Boolean,
    onNextDesignToggle: (Boolean) -> Unit,
    onMirrorDbToggle: (Boolean) -> Unit,
    onHideShareToggle: (Boolean) -> Unit,
    onFpsOverlayToggle: (Boolean) -> Unit,
    onFullBleedCardsToggle: (Boolean) -> Unit,
    onExperimentalGridToggle: (Boolean) -> Unit,
    onNewBooksToggle: (Boolean) -> Unit,
    onLegacySplashToggle: (Boolean) -> Unit,
    onAlphaUpdatesToggle: (Boolean) -> Unit,
    onExportLogs: () -> Unit,
    onExportPdf: () -> Unit,
    onImportDb: () -> Unit,
) {
    val devIcon = Color(0xFF8E8E93)
    Column(verticalArrangement = spacedBy(30.dp)) {
        IosListGroup(
            isDark = isDark,
            header = strings.devSectionTitle,
            rows = listOfNotNull<@Composable () -> Unit>(
                {
                    val ru = strings.languageName == "RU"
                    IosRow(
                        title = if (ru) "Новый дизайн" else "New UI redesign",
                        subtitle = if (ru) "Следующая версия интерфейса" else "The next version of the interface",
                        isDark = isDark,
                        icon = Icons.Filled.AutoAwesome,
                        iconBackground = devIcon,
                        help = SettingHelpBinding(SettingHelpIds.DEV_NEXT_DESIGN, checked = uiState.devNextDesign, onToggle = onNextDesignToggle),
                        trailing = { IosSwitch(checked = uiState.devNextDesign, onCheckedChange = onNextDesignToggle) },
                    )
                },
                {
                    IosRow(
                        title = strings.devMirrorDbTitle,
                        subtitle = strings.devMirrorDbSubtitle,
                        isDark = isDark,
                        icon = Icons.Filled.FileOpen,
                        iconBackground = devIcon,
                        help = SettingHelpBinding(SettingHelpIds.DEV_MIRROR_DB, checked = uiState.devMirrorDbToDocuments, onToggle = onMirrorDbToggle),
                        trailing = { IosSwitch(checked = uiState.devMirrorDbToDocuments, onCheckedChange = onMirrorDbToggle) },
                    )
                },
                {
                    IosRow(
                        title = strings.devHideShareTitle,
                        subtitle = strings.devHideShareSubtitle,
                        isDark = isDark,
                        icon = Icons.Filled.Share,
                        iconBackground = devIcon,
                        help = SettingHelpBinding(SettingHelpIds.DEV_HIDE_SHARE, checked = uiState.devHideShareButton, onToggle = onHideShareToggle),
                        trailing = { IosSwitch(checked = uiState.devHideShareButton, onCheckedChange = onHideShareToggle) },
                    )
                },
                {
                    // Подписи зашиты здесь, а не в UiStrings: там 252 поля из 254 допустимых
                    // (за пределом RELEASE падает с VerifyError в clinit).
                    val ru = strings.languageName == "RU"
                    IosRow(
                        title = if (ru) "Карточки с обложкой" else "Full-cover cards",
                        subtitle = if (ru) {
                            "Обложка на всю карточку, текст поверх"
                        } else {
                            "Cover fills the card, text on top"
                        },
                        isDark = isDark,
                        icon = Icons.Filled.Image,
                        iconBackground = devIcon,
                        help = SettingHelpBinding(SettingHelpIds.DEV_FULL_COVER, checked = uiState.devFullBleedCards, onToggle = onFullBleedCardsToggle),
                        trailing = {
                            IosSwitch(
                                checked = uiState.devFullBleedCards,
                                onCheckedChange = onFullBleedCardsToggle,
                            )
                        },
                    )
                },
                {
                    val ru = strings.languageName == "RU"
                    IosRow(
                        title = if (ru) "Экспериментальная сетка" else "Experimental grid",
                        subtitle = if (ru) {
                            "Избранное в горизонтальной ленте над коллекцией"
                        } else {
                            "Favorites in a horizontal strip above the collection"
                        },
                        isDark = isDark,
                        icon = Icons.Filled.ViewCarousel,
                        iconBackground = devIcon,
                        help = SettingHelpBinding(SettingHelpIds.DEV_EXPERIMENTAL_GRID, checked = uiState.devExperimentalGrid, onToggle = onExperimentalGridToggle),
                        trailing = {
                            IosSwitch(
                                checked = uiState.devExperimentalGrid,
                                onCheckedChange = onExperimentalGridToggle,
                            )
                        },
                    )
                },
                if (android.os.Build.VERSION.SDK_INT >= 29) ({
                    val ru = strings.languageName == "RU"
                    IosRow(
                        title = if (ru) "Новые книги" else "New books",
                        subtitle = if (ru) "Объёмные обложки и корешки на полках" else "3D book covers and spines on shelves",
                        isDark = isDark,
                        iconRes = R.drawable.ph_books,
                        iconBackground = devIcon,
                        help = SettingHelpBinding(SettingHelpIds.DEV_NEW_BOOKS, checked = uiState.devNewBooks, onToggle = onNewBooksToggle),
                        trailing = { IosSwitch(checked = uiState.devNewBooks, onCheckedChange = onNewBooksToggle) },
                    )
                }) else null,
                { DevAiRow(strings.languageName == "RU", isDark, devIcon) },
                {
                    val ru = strings.languageName == "RU"
                    IosRow(
                        title = if (ru) "Старая заставка старта" else "Legacy startup splash",
                        subtitle = if (ru) {
                            "Переливание вместо анимации логотипа; применяется при следующем запуске"
                        } else {
                            "The wave instead of the logo animation; applies on the next launch"
                        },
                        isDark = isDark,
                        icon = Icons.Filled.Code,
                        iconBackground = devIcon,
                        help = SettingHelpBinding(SettingHelpIds.DEV_LEGACY_SPLASH, checked = uiState.devLegacySplash, onToggle = onLegacySplashToggle),
                        trailing = {
                            IosSwitch(
                                checked = uiState.devLegacySplash,
                                onCheckedChange = onLegacySplashToggle,
                            )
                        },
                    )
                },
                {
                    val ru = strings.languageName == "RU"
                    IosRow(
                        title = if (ru) "Альфа-канал обновлений" else "Alpha update channel",
                        subtitle = if (ru) {
                            "Альфа-сборки приходят обновлениями, как обычные версии"
                        } else {
                            "Alpha builds arrive as updates, like regular versions"
                        },
                        isDark = isDark,
                        icon = Icons.Filled.Code,
                        iconBackground = devIcon,
                        help = SettingHelpBinding(SettingHelpIds.DEV_ALPHA_UPDATES, checked = uiState.devAlphaUpdates, onToggle = onAlphaUpdatesToggle),
                        trailing = {
                            IosSwitch(
                                checked = uiState.devAlphaUpdates,
                                onCheckedChange = onAlphaUpdatesToggle,
                            )
                        },
                    )
                },
                {
                    IosRow(
                        title = strings.devFpsOverlayTitle,
                        subtitle = strings.devFpsOverlaySubtitle,
                        isDark = isDark,
                        icon = Icons.Filled.BugReport,
                        iconBackground = devIcon,
                        help = SettingHelpBinding(SettingHelpIds.DEV_FPS, checked = uiState.devFpsOverlay, onToggle = onFpsOverlayToggle),
                        trailing = { IosSwitch(checked = uiState.devFpsOverlay, onCheckedChange = onFpsOverlayToggle) },
                    )
                },
            ),
        )
        IosListGroup(
            isDark = isDark,
            rows = listOf(
                {
                    val ru = strings.languageName == "RU"
                    val view = LocalView.current
                    val support = koinInject<com.example.myapplication.support.SupportReminderManager>()
                    IosRow(
                        title = if (ru) "Показать напоминание о поддержке" else "Preview support reminder",
                        subtitle = if (ru) "Превращение маскота через 3 секунды" else "The mascot transforms after 3 seconds",
                        icon = Icons.Filled.NotificationsActive,
                        iconBackground = devIcon,
                        isDark = isDark,
                        showChevron = true,
                        onClick = {
                            performHaptic(view, Haptic.Light)
                            support.debugPreview()
                        },
                    )
                },
                {
                    DevActionRow(
                        title = strings.devExportLogsTitle, subtitle = strings.devExportLogsSubtitle,
                        icon = Icons.Filled.BugReport, iconBg = devIcon, isLoading = uiState.isExportingLogs,
                        isDark = isDark, helpId = SettingHelpIds.DEV_EXPORT_LOGS, onClick = onExportLogs,
                    )
                },
                {
                    DevActionRow(
                        title = strings.devExportPdfTitle, subtitle = strings.devExportPdfSubtitle,
                        icon = Icons.Filled.PictureAsPdf, iconBg = devIcon, isLoading = uiState.isExportingPdf,
                        isDark = isDark, helpId = SettingHelpIds.DEV_EXPORT_PDF, onClick = onExportPdf,
                    )
                },
                {
                    DevActionRow(
                        title = strings.devImportDbTitle, subtitle = strings.devImportDbSubtitle,
                        icon = Icons.Filled.FileOpen, iconBg = devIcon, isLoading = uiState.isImportingDb,
                        isDark = isDark, helpId = SettingHelpIds.DEV_IMPORT_DB, onClick = onImportDb,
                    )
                },
            ),
        )
    }
}

@Composable
private fun DevActionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconBg: Color,
    isLoading: Boolean,
    isDark: Boolean,
    helpId: String,
    onClick: () -> Unit,
) {
    IosRow(
        title = title,
        subtitle = subtitle,
        help = SettingHelpBinding(helpId),
        isDark = isDark,
        icon = icon,
        iconBackground = iconBg,
        showChevron = !isLoading,
        trailing = if (isLoading) {
            { CircularProgressIndicator(modifier = Modifier.size(18.dp), color = BrandOrange, strokeWidth = 2.dp) }
        } else null,
        onClick = if (isLoading) null else onClick,
    )
}

@Composable
private fun TitleDubbingNoAiDialog(
    strings: TitleDubbingStrings,
    onConnect: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isDark = isAppInDarkTheme()
    val accent = if (isDark) BrandOrangeBright else BrandDeepRed
    val surface = IosDesign.rowBackground(isDark)
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurface.faded(0.55f)
    val shape = SquircleShape(IosDesign.RadiusMd)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        IosDialogAnimatedContent {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 40.dp),
                shape = shape,
                color = surface,
                tonalElevation = 0.dp,
                shadowElevation = if (isDark) 0.dp else 8.dp,
            ) {
                DialogBody(
                    title = strings.noAiTitle,
                    body = strings.noAiMessage,
                    cancel = strings.noAiCancel,
                    confirm = strings.noAiConnect,
                    accent = accent,
                    onSurface = onSurface,
                    muted = muted,
                    onDismiss = onDismiss,
                    onConfirm = onConnect,
                )
            }
        }
    }
}

@Composable
private fun DialogBody(
    title: String,
    body: String,
    cancel: String,
    confirm: String,
    accent: Color,
    onSurface: Color,
    muted: Color,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Column(
        modifier = Modifier.padding(20.dp),
        verticalArrangement = spacedBy(12.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontFamily = SnProFamily,
            fontWeight = FontWeight.SemiBold,
            color = onSurface,
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = SnProFamily,
            color = muted,
            lineHeight = 20.sp,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onDismiss) {
                Text(text = cancel, fontFamily = SnProFamily, color = muted)
            }
            Spacer(modifier = Modifier.width(4.dp.step()))
            Button(
                onClick = onConfirm,
                shape = SquircleShape(IosDesign.RadiusSm),
                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color.White),
            ) {
                Text(text = confirm, fontFamily = SnProFamily, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/**
 * Сегментированный переключатель (капсульный) — используется на экране Inspect.
 * Оставлен для обратной совместимости; в самих настройках теперь [IosSegmentedControl].
 */
@Composable
fun CapsuleChipRow(
    options: List<SegmentedOption>,
    selectedIndex: Int,
    accentColor: Color,
    modifier: Modifier = Modifier,
    contentDescription: (Int) -> String? = { null },
    onOptionClick: (Int) -> Unit
) {
    val containerHeight = 44.dp
    val containerCornerRadius = containerHeight / 2
    val containerShape = RoundedCornerShape(containerCornerRadius)
    val isDark = isAppInDarkTheme()
    val unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isDark) 0.92f else 0.86f)
    val selectedContentColor = Color.White
    val containerColor = if (isDark) {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }
    val selectedPillColor = if (isDark) accentColor.copy(alpha = 0.9f) else Color(0xFF2C2C2E)
    val selectedPillBorder = if (isDark) Color.White.copy(alpha = 0.2f) else Color.Black.copy(alpha = 0.08f)

    BoxWithConstraints(
        modifier = modifier
            .height(containerHeight)
            .clip(containerShape)
            .background(containerColor)
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outline.copy(alpha = if (isDark) 0.36f else 0.24f),
                shape = containerShape
            )
    ) {
        val innerWidth = maxWidth
        val segmentWidth = innerWidth / options.size
        val pillInsetHorizontal = 2.dp
        val pillInsetVertical = 3.dp
        val pillCornerRadius = (containerHeight - pillInsetVertical * 2) / 2
        val innerShape = RoundedCornerShape(pillCornerRadius)
        val pillOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = tween(300, easing = FastOutSlowInEasing),
            label = "pill_offset"
        )

        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = pillOffset)
                    .width(segmentWidth)
                    .fillMaxHeight()
                    .padding(pillInsetHorizontal, pillInsetVertical)
                    .clip(innerShape)
                    .background(selectedPillColor, innerShape)
                    .border(1.dp, selectedPillBorder, innerShape),
            )
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                options.forEachIndexed { index, opt ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = touchOnly
                            ) { onOptionClick(index) },
                        contentAlignment = Alignment.Center
                    ) {
                        if (opt.icon != null) {
                            Icon(
                                opt.icon,
                                contentDescription = contentDescription(index),
                                modifier = Modifier.size(20.dp),
                                tint = if (selectedIndex == index) selectedContentColor else unselectedContentColor
                            )
                        } else {
                            Text(
                                opt.label ?: "",
                                fontFamily = SnProFamily,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (selectedIndex == index) selectedContentColor else unselectedContentColor
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Радиус размытия фона под листами настроек. */
private val SETTINGS_SHEET_BLUR = 16.dp

private data class ContentSectionRow(
    val section: ContentSection,
    val title: String,
    val subtitle: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
)

private fun contentSectionRows(ru: Boolean): List<ContentSectionRow> = listOf(
    ContentSectionRow(ContentSection.ANIME, if (ru) "Аниме" else "Anime", if (ru) "Коллекция, поиск и жанры аниме" else "Anime collection, search and genres", Icons.Filled.AutoAwesome),
    ContentSectionRow(ContentSection.MANGA, if (ru) "Манга" else "Manga", if (ru) "Коллекция и поиск манги" else "Manga collection and search", Icons.AutoMirrored.Filled.MenuBook),
    ContentSectionRow(ContentSection.MOVIES, if (ru) "Фильмы" else "Movies", if (ru) "Коллекция, поиск и жанры фильмов" else "Movie collection, search and genres", Icons.Filled.Movie),
    ContentSectionRow(ContentSection.SERIES, if (ru) "Сериалы" else "Series", if (ru) "Коллекция, поиск и жанры сериалов" else "Series collection, search and genres", Icons.Filled.Tv),
    ContentSectionRow(ContentSection.BOOKS, if (ru) "Книги" else "Books", if (ru) "Вкладка аудиокниг и поиск книг" else "Audiobooks tab and book search", Icons.Filled.Headphones),
    ContentSectionRow(ContentSection.GAMES, if (ru) "Игры" else "Games", if (ru) "Поиск, тип контента и жанры игр" else "Game search, content type and genres", Icons.Filled.SportsEsports),
)
