package com.example.myapplication.ui.settings

import com.example.myapplication.ui.design.step
import com.example.myapplication.ui.design.OnBrand
import com.example.myapplication.ui.design.BrandOrange
import com.example.myapplication.ui.design.BrandOrangeBright
import com.example.myapplication.ui.design.Icon
import com.example.myapplication.ui.design.RoundedCornerShape
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.design.spacedBy
import com.example.myapplication.ui.shared.LocalNewDesign
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myapplication.data.ai.AiProvider
import com.example.myapplication.ui.shared.components.SheetStepBackEffect
import com.example.myapplication.data.ai.byok.FingerprintLevel
import com.example.myapplication.data.ai.byok.OriginRejection
import com.example.myapplication.data.ai.byok.ProbeOutcome
import com.example.myapplication.data.ai.byok.ProviderSpec
import com.example.myapplication.data.ai.byok.TargetProblem
import com.example.myapplication.data.ai.byok.UnreachableReason
import com.example.myapplication.ui.shared.components.SpringyBasicTextField
import com.example.myapplication.ui.shared.fluidClickable
import com.example.myapplication.ui.shared.mascot.LoginMascot
import com.example.myapplication.ui.shared.mascot.PeekAspect
import com.example.myapplication.ui.shared.mascot.PeekSeatFraction
import com.example.myapplication.ui.shared.mininotif.MiniNotif
import com.example.myapplication.ui.shared.theme.IosScroll
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.example.myapplication.network.AppLanguage
import com.example.myapplication.utils.ByokStrings
import com.example.myapplication.utils.getAiConnectStrings
import com.example.myapplication.utils.getByokStrings
import org.koin.androidx.compose.koinViewModel

private const val MAX_MODELS_SHOWN = 40
private val MascotWidth = 172.dp
private const val LOCK_ID = "lock"

/** Подписи экрана ввода ключа. Отдельным классом: общий UiStrings раздувать нельзя. */
private class KeyScreenStrings(private val ru: Boolean) {
    val close get() = text("Закрыть", "Close")
    val helper get() = text("Вставьте API-ключ — провайдер определится автоматически", "Paste an API key — the provider is detected automatically")
    val placeholder get() = text("sk-… или AIza…", "sk-… or AIza…")
    val paste get() = text("Вставить", "Paste")
    val clipboardEmpty get() = text("В буфере нет ключа", "No key in the clipboard")
    val waiting get() = text("Ожидание ключа", "Waiting for a key")
    val unknown get() = text("Провайдера выберем дальше", "You will pick the provider next")
    val enterKey get() = text("Введите ключ для продолжения", "Enter a key to continue")
    val pickProvider get() = text("Выбрать провайдера", "Choose a provider")
    val connectOwn get() = text("Подключить свой адрес", "Connect your address")
    val ownTitle get() = text("Свой адрес или прокси", "Own address or proxy")
    val ownSubtitle get() = text("OpenAI-совместимый Base URL", "OpenAI-compatible base URL")
    val ownNote get() = text(
        "Свои адреса и ключи новых провайдеров хранятся только на этом устройстве.",
        "Custom addresses and keys of new providers stay on this device only.",
    )
    val allTitle get() = text("Все провайдеры", "All providers")
    val allSubtitle get() = text("Выбрать вручную, включая Ollama и LM Studio", "Pick by hand, Ollama and LM Studio included")
    val noKeyTitle get() = text("Нет API-ключа?", "No API key?")
    val noKeyDefault get() = text("Бесплатный старт в Google AI Studio", "Free start in Google AI Studio")
    val getKey get() = text("Получить", "Get one")
    val footnoteSynced get() = text("Ключ шифруется на устройстве и синхронизируется с аккаунтом", "The key is encrypted on the device and synced with your account")
    val footnoteLocal get() = text("Ключ шифруется и хранится только на этом устройстве", "The key is encrypted and stays on this device only")

    fun detected(name: String) = text("Определён: $name", "Detected: $name")
    fun connect(name: String) = text("Подключить $name", "Connect $name")
    fun goesTo(host: String) = text("Ключ уйдёт на $host", "The key goes to $host")
    fun keyPage(name: String) = text("Страница ключей $name", "$name key page")
    fun connectedNow(name: String) = text("$name подключён", "$name connected")

    private fun text(ruText: String, enText: String) = if (ru) ruText else enText
}

/**
 * AI Connect (Universal BYOK): мастер подключения ключа и список подключений.
 *
 * Порядок: ключ → подтверждение адреса назначения → (регион/адрес) → проверка → модели → сохранение.
 * Ключ уходит в сеть только после нажатия кнопки, для которой назван адрес, либо после выбора провайдера в списке.
 *
 * [initialKey] — ключ из буфера, принесённый кнопкой карточки настроек.
 */
@Composable
fun AiConnectSheet(
    onDismiss: () -> Unit,
    sharedModifier: Modifier = Modifier,
    initialKey: String? = null,
    onInitialKeyConsumed: () -> Unit = {},
) {
    val settingsVm: SettingsViewModel = koinViewModel()
    val settingsState by settingsVm.uiState.collectAsStateWithLifecycle()
    val strings = getAiConnectStrings(settingsState.language)
    val byok = getByokStrings(settingsState.language)
    val ru = settingsState.language == AppLanguage.RU
    val screen = remember(ru) { KeyScreenStrings(ru) }
    val colors = ByokColors(isAppInDarkTheme())
    val newDesign = LocalNewDesign.current

    val viewModel: AiConnectViewModel = koinViewModel()
    DisposableEffect(viewModel) { onDispose { viewModel.discardDraft() } }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    // С открытой клавиатурой шторка не должна залезать под строку состояния: прокручивается её содержимое.
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    val maxHeight = minOf(screenHeight * 0.88f, screenHeight - statusTop - imeBottom - 40.dp).coerceAtLeast(240.dp)

    LaunchedEffect(initialKey) {
        if (initialKey != null) {
            viewModel.onInputChange(initialKey)
            onInitialKeyConsumed()
        }
    }
    LaunchedEffect(uiState.savedLabel) {
        val label = uiState.savedLabel ?: return@LaunchedEffect
        MiniNotif.show(context, screen.connectedNow(label))
        viewModel.consumeSaved()
        onDismiss()
    }

    // Внутренний шаг закрывается первым: «назад», крестик-стрелка, свайп вниз и тап по фону.
    val inStep = uiState.step == ConnectStep.CHOOSE ||
        uiState.step == ConnectStep.DETAILS ||
        uiState.step == ConnectStep.RESULT
    BackHandler(enabled = inStep, onBack = viewModel::back)
    SheetStepBackEffect(enabled = inStep, onBack = viewModel::back)

    // Высота первого экрана: подразделы занимают ровно её, поэтому переход не дёргает шторку.
    var rootHeightPx by remember { mutableIntStateOf(0) }
    val rootHeight = with(LocalDensity.current) { rootHeightPx.toDp() }

    CompositionLocalProvider(LocalContentColor provides colors.text) {
        AnimatedContent(
            targetState = uiState.step,
            modifier = sharedModifier.fillMaxWidth(),
            transitionSpec = {
                // Вперёд страница приходит справа, назад — слева; высоту переход не анимирует.
                val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
                (
                    slideInHorizontally(MotionTokens.springSurface()) { direction * it / 4 } +
                        fadeIn(MotionTokens.easeEnter(delayMillis = MotionTokens.ContentRevealDelayMillis))
                    )
                    .togetherWith(
                        slideOutHorizontally(MotionTokens.springExit()) { -direction * it / 4 } +
                            fadeOut(MotionTokens.easeExit()),
                    )
                    .using(SizeTransform(clip = false) { _, _ -> snap() })
            },
            label = "aiConnectStep",
        ) { step ->
            val root = step == ConnectStep.INPUT
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (root || rootHeightPx == 0) {
                            Modifier.heightIn(max = maxHeight)
                        } else {
                            Modifier.height(minOf(rootHeight, maxHeight))
                        },
                    )
                    .onSizeChanged { if (root) rootHeightPx = it.height }
                    .verticalScroll(rememberScrollState(), flingBehavior = IosScroll.flingBehavior())
                    .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp)
                    // Нижнюю панель отступает сама шторка; здесь нужен только отступ под клавиатуру.
                    .imePadding(),
                verticalArrangement = spacedBy(14.dp),
            ) {
                if (step == ConnectStep.CHOOSE || step == ConnectStep.DETAILS || step == ConnectStep.RESULT) {
                    SheetTitle(
                        title = if (step == ConnectStep.CHOOSE && uiState.manualPick) screen.allTitle else strings.sheetTitle,
                        buttonLabel = byok.back,
                        colors = colors,
                        onClick = viewModel::back,
                        back = true,
                    )
                } else {
                    SheetTitle(strings.sheetTitle, screen.close, colors, onDismiss)
                }

                when (step) {
                    ConnectStep.INPUT -> InputStep(uiState, viewModel, screen, colors) {
                        uriHandler.openUri(viewModel.apiKeyUrlForCurrentInput())
                    }
                    ConnectStep.CHOOSE -> if (newDesign) ProviderStep(uiState, viewModel, byok, ru) else ChooseStep(uiState, viewModel, byok)
                    ConnectStep.DETAILS -> if (newDesign) AddressStep(uiState, viewModel, byok, ru) else DetailsStep(uiState, viewModel, byok)
                    ConnectStep.CHECKING -> if (newDesign) CheckingStep(uiState, byok) else PanelCard {
                        Text(byok.checking, fontFamily = SnProFamily, style = MaterialTheme.typography.bodyMedium)
                        uiState.destination?.let { DestinationLine(byok, it) }
                    }
                    ConnectStep.RESULT -> if (newDesign) ModelStep(uiState, viewModel, byok, ru) else ResultStep(uiState, viewModel, byok)
                }

                Footnote(if (keyStaysLocal(uiState)) screen.footnoteLocal else screen.footnoteSynced, colors)

                if (uiState.profiles.isNotEmpty()) {
                    Text(
                        text = byok.connectedTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontFamily = SnProFamily,
                        color = colors.muted,
                    )
                    uiState.profiles.asReversed().forEach { profile ->
                        PanelRowCard(
                            title = profile.label,
                            summary = profile.selectedModel,
                            status = if (profile.state == com.example.myapplication.data.ai.byok.ProfileState.VERIFIED) {
                                strings.connectedLabel
                            } else {
                                byok.unverifiedLabel
                            },
                            leading = { PanelGlyphTile(if (profile.local) Icons.Outlined.Language else Icons.Outlined.Key) },
                            trailing = {
                                IconButton(onClick = { viewModel.delete(profile) }) {
                                    Icon(
                                        Icons.Outlined.Delete,
                                        contentDescription = strings.removeCd,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Облачная синхронизация есть только у встроенных провайдеров; о прочих ключах подпись не должна обещать лишнего. */
private fun keyStaysLocal(uiState: AiConnectUiState): Boolean {
    if (uiState.endpoint.isNotBlank()) return true
    val spec = uiState.selected ?: uiState.detected ?: return false
    return AiProvider.entries.none { it.id == spec.id }
}

private fun hostOf(url: String): String = url.substringAfter("://").substringBefore('/')

/** Шапка шторки. На внутреннем шаге вместо крестика стрелка слева: она закрывает только подраздел. */
@Composable
private fun SheetTitle(
    title: String,
    buttonLabel: String,
    colors: ByokColors,
    onClick: () -> Unit,
    back: Boolean = false,
) {
    val button: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .fluidClickable(scaleDown = 0.96f, onClick = onClick)
                .size(44.dp)
                .clip(CircleShape)
                .background(colors.quiet)
                .border(1.dp, colors.border, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (back) Icons.AutoMirrored.Outlined.ArrowBack else Icons.Outlined.Close,
                contentDescription = buttonLabel,
                tint = colors.soft,
                modifier = Modifier.size(20.dp),
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacedBy(12.dp)) {
        if (back) button()
        Text(
            text = title,
            color = colors.text,
            fontFamily = SnProFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            lineHeight = 30.sp,
            modifier = Modifier.weight(1f),
        )
        if (!back) button()
    }
}

/** Экран ввода: слева пояснение и распознанный провайдер, справа маскот, сидящий на карточке с полем ключа. */
@Composable
private fun InputStep(
    uiState: AiConnectUiState,
    viewModel: AiConnectViewModel,
    screen: KeyScreenStrings,
    colors: ByokColors,
    onGetKey: () -> Unit,
) {
    val isDark = isAppInDarkTheme()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var focused by remember { mutableStateOf(false) }
    var endpointOpen by rememberSaveable { mutableStateOf(false) }
    // Как на экране входа: пока в поле печатают скрытый ключ, маскот закрывает глаза ладонями;
    // стоит открыть ключ глазком, и он смотрит.
    val covered = focused && !uiState.showKey && !uiState.isBusy
    val mascotHeight = MascotWidth / PeekAspect
    // Сиденье маскота — верхняя кромка карточки: корпус над ней, ноги свисают поверх карточки.
    val seatY: Dp = mascotHeight * PeekSeatFraction
    val legs = mascotHeight - seatY

    val detected = uiState.detected
    val endpoint = uiState.endpoint.trim()
    val hasKey = uiState.input.isNotBlank()
    val destination = if (endpoint.isNotEmpty()) {
        hostOf(endpoint)
    } else {
        detected?.let { spec -> spec.baseUrl.ifBlank { spec.regions.values.firstOrNull().orEmpty() } }
            ?.takeIf { it.isNotBlank() }
            ?.let(::hostOf)
    }

    Box(Modifier.fillMaxWidth()) {
        Column {
            Spacer(Modifier.height(seatY - 3.dp))
            val cardShape = RoundedCornerShape(24.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(cardShape)
                    .background(colors.surface)
                    .border(1.dp, colors.border, cardShape)
                    .padding(14.dp),
                verticalArrangement = spacedBy(12.dp),
            ) {
                // Свободная полоса под ногами маскота, чтобы они не ложились на поле ввода.
                Spacer(Modifier.height((legs - 26.dp).coerceAtLeast(0.dp)))
                KeyField(
                    value = uiState.input,
                    onValueChange = viewModel::onInputChange,
                    screen = screen,
                    colors = colors,
                    focused = focused,
                    enabled = !uiState.isBusy,
                    showKey = uiState.showKey,
                    onToggleReveal = viewModel::toggleShowKey,
                    onPaste = {
                        val key = clipboardKey(clipboard.getText()?.text)
                        if (key == null) MiniNotif.show(context, screen.clipboardEmpty) else viewModel.onInputChange(key)
                    },
                    onSubmit = viewModel::submit,
                    onFocusChange = { focused = it },
                )
                val ready = hasKey && !uiState.isBusy
                ByokCapsule(
                    text = when {
                        !hasKey -> screen.enterKey
                        endpoint.isNotEmpty() -> screen.connectOwn
                        detected != null -> screen.connect(detected.displayName)
                        else -> screen.pickProvider
                    },
                    onClick = viewModel::submit,
                    background = if (ready) ByokCta else colors.quiet,
                    foreground = if (ready) OnBrand else colors.muted,
                    height = 52.dp,
                    fontSize = 16.sp,
                    enabled = ready,
                    modifier = Modifier.fillMaxWidth(),
                )
                // Куда уйдёт ключ, названо прямо под кнопкой, которая его отправляет.
                destination?.let {
                    Text(
                        screen.goesTo(it),
                        color = colors.muted,
                        fontFamily = SnProFamily,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Spacer(Modifier.height(14.dp.step()))
            val groupShape = RoundedCornerShape(24.dp)
            val rowShape = RoundedCornerShape(18.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(groupShape)
                    .background(colors.group)
                    .border(1.dp, colors.border, groupShape)
                    .padding(6.dp),
                verticalArrangement = spacedBy(6.dp),
            ) {
                Column(Modifier.fillMaxWidth().clip(rowShape).background(colors.surface)) {
                    val turn by animateFloatAsState(
                        targetValue = if (endpointOpen) 180f else 0f,
                        animationSpec = MotionTokens.springSnappy(),
                        label = "endpointChevron",
                    )
                    OptionRow(
                        icon = Icons.Outlined.Language,
                        title = screen.ownTitle,
                        subtitle = screen.ownSubtitle,
                        colors = colors,
                        onClick = {
                            endpointOpen = !endpointOpen
                            // Свёрнутая строка не должна тайком решать, куда уйдёт ключ.
                            if (!endpointOpen) viewModel.setEndpoint("")
                        },
                    ) {
                        Icon(
                            Icons.Outlined.KeyboardArrowDown,
                            contentDescription = null,
                            tint = colors.muted,
                            modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = turn },
                        )
                    }
                    AnimatedVisibility(
                        visible = endpointOpen,
                        enter = expandVertically(MotionTokens.springSurface()) + fadeIn(),
                        exit = shrinkVertically(MotionTokens.springExit()) + fadeOut(),
                    ) {
                        Column(
                            modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                            verticalArrangement = spacedBy(8.dp),
                        ) {
                            EndpointField(uiState.endpoint, viewModel::setEndpoint, viewModel::submit, colors)
                            Text(screen.ownNote, color = colors.muted, fontFamily = SnProFamily, fontSize = 11.sp, lineHeight = 15.sp)
                        }
                    }
                }
                OptionRow(
                    icon = Icons.Outlined.Apps,
                    title = screen.allTitle,
                    subtitle = screen.allSubtitle,
                    colors = colors,
                    modifier = Modifier.clip(rowShape).background(colors.surface),
                    onClick = viewModel::openPicker,
                ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = colors.muted, modifier = Modifier.size(20.dp))
                }
                OptionRow(
                    icon = Icons.Outlined.AutoAwesome,
                    iconTint = BrandOrangeBright,
                    title = screen.noKeyTitle,
                    subtitle = detected?.let { screen.keyPage(it.displayName) } ?: screen.noKeyDefault,
                    colors = colors,
                    modifier = Modifier.clip(rowShape).background(colors.surface),
                    onClick = null,
                ) {
                    ByokCapsule(
                        text = screen.getKey,
                        onClick = onGetKey,
                        background = colors.quiet,
                        foreground = BrandOrangeBright,
                        border = colors.borderStrong,
                        height = 36.dp,
                        fontSize = 13.sp,
                    )
                }
            }
        }

        Column(
            modifier = Modifier.align(Alignment.TopStart).fillMaxWidth(0.52f).height(seatY).padding(start = 4.dp),
            verticalArrangement = spacedBy(8.dp, Alignment.CenterVertically),
        ) {
            Text(screen.helper, color = colors.soft, fontFamily = SnProFamily, fontSize = 14.sp, lineHeight = 19.sp)
            ProviderPill(
                text = when {
                    detected != null -> screen.detected(detected.displayName)
                    hasKey -> screen.unknown
                    else -> screen.waiting
                },
                found = detected != null,
                colors = colors,
                isDark = isDark,
            )
        }
        LoginMascot(
            covered = covered,
            isDark = isDark,
            modifier = Modifier.align(Alignment.TopEnd).width(MascotWidth),
        )
    }
}

@Composable
private fun ProviderPill(text: String, found: Boolean, colors: ByokColors, isDark: Boolean) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (found) ByokSuccess.copy(alpha = 0.14f) else colors.quiet)
            .border(1.dp, if (found) ByokSuccess.copy(alpha = 0.35f) else colors.border, CircleShape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = spacedBy(6.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (found) ByokSuccess else colors.muted))
        Text(
            text = text,
            color = when {
                !found -> colors.muted
                isDark -> Color(0xFF6EE798)
                else -> Color(0xFF1B7A35)
            },
            fontFamily = SnProFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            maxLines = 2,
        )
    }
}

/** Поле ключа: значок, скрытый ввод, «Вставить» из буфера и глазок. В фокусе — акцентный кант. */
@Composable
private fun KeyField(
    value: String,
    onValueChange: (String) -> Unit,
    screen: KeyScreenStrings,
    colors: ByokColors,
    focused: Boolean,
    enabled: Boolean,
    showKey: Boolean,
    onToggleReveal: () -> Unit,
    onPaste: () -> Unit,
    onSubmit: () -> Unit,
    onFocusChange: (Boolean) -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(shape)
            .background(colors.field)
            .border(if (focused) 1.5.dp else 1.dp, if (focused) BrandOrange else colors.borderStrong, shape)
            .padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.Key, contentDescription = null, tint = colors.muted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp.step()))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(screen.placeholder, color = colors.muted.copy(alpha = 0.75f), fontFamily = SnProFamily, fontSize = 15.sp, maxLines = 1)
            }
            SpringyBasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                textStyle = TextStyle(color = colors.text, fontFamily = SnProFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp),
                cursorBrush = SolidColor(BrandOrange),
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                // Тип «пароль»: клавиатура не показывает ключ в подсказках и не запоминает его.
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                modifier = Modifier.fillMaxWidth().onFocusChanged { onFocusChange(it.isFocused) },
            )
        }
        Spacer(Modifier.width(8.dp))
        ByokCapsule(
            text = screen.paste,
            onClick = onPaste,
            background = colors.quiet,
            foreground = colors.text,
            enabled = enabled,
            height = 32.dp,
            fontSize = 12.sp,
            horizontalPadding = 12.dp,
        )
        IconButton(onClick = onToggleReveal) {
            Icon(
                if (showKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                contentDescription = null,
                tint = colors.muted,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun EndpointField(value: String, onValueChange: (String) -> Unit, onSubmit: () -> Unit, colors: ByokColors) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .background(colors.field)
            .border(if (focused) 1.5.dp else 1.dp, if (focused) BrandOrange else colors.borderStrong, shape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = spacedBy(8.dp),
    ) {
        Text("URL", color = colors.muted, fontFamily = SnProFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text("https://api.example.com/v1", color = colors.muted.copy(alpha = 0.6f), fontFamily = SnProFamily, fontSize = 14.sp, maxLines = 1)
            }
            SpringyBasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = colors.text, fontFamily = SnProFamily, fontSize = 14.sp),
                cursorBrush = SolidColor(BrandOrange),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onSubmit() }),
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
            )
        }
    }
}

/** Строка второстепенного сценария: значок в плитке, название, пояснение и хвост. */
@Composable
private fun OptionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    colors: ByokColors,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    iconTint: Color = colors.soft,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.fluidClickable(scaleDown = 0.98f, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = spacedBy(12.dp),
    ) {
        ByokIconTile(icon, colors, tint = iconTint)
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = colors.text,
                fontFamily = SnProFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(subtitle, color = colors.muted, fontFamily = SnProFamily, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

/** Подпись о хранении ключа. Замок стоит в самой строке: так он держится у текста и при переносе на вторую. */
@Composable
private fun Footnote(text: String, colors: ByokColors) {
    val lock = InlineTextContent(Placeholder(18.sp, 14.sp, PlaceholderVerticalAlign.TextCenter)) {
        Icon(Icons.Outlined.Lock, contentDescription = null, tint = ByokSuccess, modifier = Modifier.size(14.dp))
    }
    Text(
        text = buildAnnotatedString {
            appendInlineContent(LOCK_ID)
            append(text)
        },
        inlineContent = mapOf(LOCK_ID to lock),
        color = colors.muted,
        fontFamily = SnProFamily,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
    )
}

@Composable
private fun ChooseStep(uiState: AiConnectUiState, viewModel: AiConnectViewModel, byok: ByokStrings) {
    val hint = when {
        uiState.manualPick -> byok.pickHint
        uiState.level == FingerprintLevel.HIGH -> null
        uiState.level == FingerprintLevel.AMBIGUOUS -> byok.ambiguousHint
        else -> byok.unknownHint
    }
    hint?.let { PanelHint(it) }

    val list = if (uiState.showAll || uiState.candidates.isEmpty()) uiState.allSpecs else uiState.candidates
    list.forEach { spec -> ProviderCard(spec, byok, onClick = { viewModel.choose(spec) }) }

    if (!uiState.showAll && uiState.candidates.isNotEmpty()) {
        PanelPillButton(text = byok.allProviders, compact = true, onClick = viewModel::showAllProviders)
    }
}

@Composable
private fun ProviderCard(spec: ProviderSpec, byok: ByokStrings, onClick: () -> Unit) {
    val domain = (spec.baseUrl ?: spec.regions.values.firstOrNull())
        ?.substringAfter("://")?.substringBefore('/')
    val suffix = when {
        spec.needsBaseUrl -> byok.ownAddress
        domain != null -> domain
        else -> null
    }
    PanelRowCard(
        title = spec.displayName,
        summary = suffix,
        status = if (spec.status != com.example.myapplication.data.ai.byok.RegistryStatus.VERIFIED) byok.notVerifiedBadge else null,
        onClick = onClick,
        leading = { PanelGlyphTile(if (spec.isLocal || spec.needsBaseUrl) Icons.Outlined.Language else Icons.Outlined.Key) },
    )
}

@Composable
private fun DetailsStep(uiState: AiConnectUiState, viewModel: AiConnectViewModel, byok: ByokStrings) {
    val spec = uiState.selected ?: return
    PanelCard {
        Text(spec.displayName, fontFamily = SnProFamily, style = MaterialTheme.typography.titleMedium)
        if (spec.needsRegion) {
            Text(byok.regionLabel, fontFamily = SnProFamily, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = spacedBy(8.dp)) {
                spec.regions.keys.forEach { region ->
                    FilterChip(
                        selected = uiState.region == region,
                        onClick = { viewModel.setRegion(region) },
                        label = { Text(region, fontFamily = SnProFamily) },
                    )
                }
            }
        }
        if (spec.needsBaseUrl) {
            PanelPillField(
                value = uiState.customUrl,
                onValueChange = viewModel::setCustomUrl,
                placeholder = spec.baseUrlHint ?: byok.urlPlaceholder,
                icon = Icons.Outlined.Language,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { viewModel.confirmDetails() }),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacedBy(10.dp)) {
                Switch(checked = uiState.allowLocal, onCheckedChange = viewModel::setAllowLocal)
                Text(byok.localSwitch, fontFamily = SnProFamily, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (spec.keyOptional) {
            Text(
                byok.keyOptionalHint,
                fontFamily = SnProFamily,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        uiState.problem?.let {
            Text(
                text = problemText(it.kind, it.rejection, byok),
                fontFamily = SnProFamily,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PanelPillButton(text = byok.back, compact = true, onClick = viewModel::back)
            PanelButton(text = byok.connect, onClick = viewModel::confirmDetails)
        }
    }
}

@Composable
private fun ResultStep(uiState: AiConnectUiState, viewModel: AiConnectViewModel, byok: ByokStrings) {
    val outcome = uiState.outcome
    PanelCard {
        uiState.destination?.let { DestinationLine(byok, it) }
        if (outcome != null) {
            Text(
                text = outcomeText(outcome, byok),
                fontFamily = SnProFamily,
                style = MaterialTheme.typography.bodyMedium,
                color = if (outcome.isValid) MaterialTheme.colorScheme.primary
                else if (outcome.allowsSaveUnverified) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.error,
            )
        }
        if (uiState.duplicate) {
            Text(byok.duplicate, fontFamily = SnProFamily, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
    }

    if (uiState.canSave) {
        ModelPicker(uiState, viewModel, byok)
        if (uiState.canTestWithRequest || outcome is ProbeOutcome.Unverifiable) {
            PanelHint(byok.testHint)
            PanelPillButton(
                text = byok.testRequest,
                enabled = uiState.canTestWithRequest,
                compact = true,
                onClick = viewModel::testWithRequest,
            )
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PanelPillButton(text = byok.back, compact = true, onClick = viewModel::back)
        if (uiState.canSave) {
            PanelButton(
                text = if (uiState.verified) byok.save else byok.saveUnverified,
                onClick = viewModel::save,
                enabled = !uiState.busy,
                busy = uiState.busy,
            )
        }
    }
}

@Composable
private fun ModelPicker(uiState: AiConnectUiState, viewModel: AiConnectViewModel, byok: ByokStrings) {
    if (uiState.models.isEmpty()) {
        PanelHint(byok.modelsEmpty)
        PanelCard {
            PanelPillField(
                value = uiState.manualModel,
                onValueChange = viewModel::setManualModel,
                placeholder = byok.modelId,
                icon = Icons.Outlined.Key,
            )
        }
        return
    }
    Text(
        text = byok.modelsTitle,
        style = MaterialTheme.typography.titleSmall,
        fontFamily = SnProFamily,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    PanelCard {
        PanelPillField(
            value = uiState.modelQuery,
            onValueChange = viewModel::setModelQuery,
            placeholder = byok.modelsFilter,
            icon = Icons.Outlined.Language,
        )
    }
    val query = uiState.modelQuery.trim()
    val shown = uiState.models
        .filter { query.isEmpty() || it.id.contains(query, ignoreCase = true) || it.name.contains(query, ignoreCase = true) }
        .take(MAX_MODELS_SHOWN)
    shown.forEach { model ->
        PanelRowCard(
            title = model.name.ifBlank { model.id },
            summary = model.id.takeIf { it != model.name },
            status = if (model.id == uiState.selectedModelId) byok.selected else null,
            onClick = { viewModel.pickModel(model.id) },
            leading = { PanelGlyphTile(Icons.Outlined.Key) },
        )
    }
}

@Composable
private fun DestinationLine(byok: ByokStrings, origin: String) {
    Text(
        text = "${byok.sendsTo} $origin",
        fontFamily = SnProFamily,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

internal fun outcomeText(outcome: ProbeOutcome, s: ByokStrings): String = when (outcome) {
    ProbeOutcome.Valid -> s.resultValid
    ProbeOutcome.Rejected -> s.resultRejected
    ProbeOutcome.Restricted -> s.resultRestricted
    ProbeOutcome.NotFound -> s.resultNotFound
    is ProbeOutcome.RateLimited -> s.resultRateLimited
    is ProbeOutcome.ServerError -> "${s.resultServerError} (${outcome.code})"
    ProbeOutcome.Redirected -> s.resultRedirected
    is ProbeOutcome.Unreachable -> when (outcome.reason) {
        UnreachableReason.DNS -> s.resultDns
        UnreachableReason.TLS -> s.resultTls
        UnreachableReason.TIMEOUT -> s.resultTimeout
        UnreachableReason.OFFLINE, UnreachableReason.OTHER -> s.resultOffline
    }
    ProbeOutcome.Unverifiable -> s.resultUnverifiable
    is ProbeOutcome.Other -> "${s.resultOther} (${outcome.code})"
}

internal fun problemText(problem: TargetProblem, rejection: OriginRejection?, s: ByokStrings): String = when {
    rejection != null -> when (rejection) {
        OriginRejection.INSECURE_SCHEME -> s.urlInsecure
        OriginRejection.USERINFO -> s.urlUserinfo
        OriginRejection.LOCAL_NOT_ALLOWED -> s.urlLocal
        OriginRejection.FORBIDDEN_HOST -> s.urlForbidden
        else -> s.urlMalformed
    }
    problem == TargetProblem.REGION_REQUIRED || problem == TargetProblem.REGION_UNKNOWN -> s.problemRegion
    problem == TargetProblem.URL_REQUIRED -> s.problemUrl
    problem == TargetProblem.ORIGIN_NOT_ALLOWED -> s.originMismatch
    else -> s.urlMalformed
}
