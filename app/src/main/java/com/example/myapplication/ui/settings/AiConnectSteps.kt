package com.example.myapplication.ui.settings

import com.example.myapplication.ui.design.OnChosen
import com.example.myapplication.ui.design.OnBrand
import com.example.myapplication.ui.design.Chosen
import com.example.myapplication.ui.design.BrandOrange
import com.example.myapplication.ui.design.Icon
import com.example.myapplication.ui.design.RoundedCornerShape
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.design.spacedBy
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.ai.byok.Cap
import com.example.myapplication.data.ai.byok.FingerprintLevel
import com.example.myapplication.data.ai.byok.ModelInfo
import com.example.myapplication.data.ai.byok.ProbeOutcome
import com.example.myapplication.data.ai.byok.ProviderSpec
import com.example.myapplication.ui.redesign.ChoiceChip
import com.example.myapplication.ui.redesign.Redesign
import com.example.myapplication.ui.redesign.SheetChevron
import com.example.myapplication.ui.redesign.SheetRowCard
import com.example.myapplication.ui.redesign.SoftPill
import com.example.myapplication.ui.redesign.softSurface
import com.example.myapplication.ui.redesign.tactile
import com.example.myapplication.ui.shared.components.IosSwitch
import com.example.myapplication.ui.shared.components.SpringyBasicTextField
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.example.myapplication.utils.ByokStrings
import com.phnem.vetro.R

/*
 * Шаги AI Connect после ввода ключа в новом дизайне: провайдер → адрес → проверка → модель.
 * Логика и порядок те же, что у прежних шагов; «назад» живёт только в шапке шторки.
 */

private const val MODELS_SHOWN = 40
private const val PROVIDER_SEARCH_FROM = 9

private class StepStrings(private val ru: Boolean) {
    val findProvider get() = text("Найти провайдера", "Find a provider")
    val nothing get() = text("Ничего не нашлось", "Nothing found")
    val serverAddress get() = text("Адрес сервера", "Server address")
    val modelInUse get() = text("Выбранная модель", "Selected model")
    val noModel get() = text("Модель не выбрана", "No model selected")
    val otherModels get() = text("Другие модели", "Other models")
    val tapHint get() = text("Нажмите на модель, чтобы подключить её сразу.", "Tap a model to connect it right away.")
    val vision get() = text("Картинки", "Images")
    val free get() = text("Бесплатно", "Free")
    val clear get() = text("Очистить", "Clear")
    fun shown(n: Int, total: Int) = text("Показано $n из $total. Уточните поиск.", "Showing $n of $total. Refine the search.")

    private fun text(ruText: String, enText: String) = if (ru) ruText else enText
}

/** Плитка с первой буквой: у провайдеров и моделей разные буквы вместо одинаковых ключей. */
@Composable
private fun LetterTile(name: String, active: Boolean = false) {
    val isDark = isAppInDarkTheme()
    Box(
        Modifier.size(44.dp).clip(Redesign.InnerShape).background(if (active) Chosen else Redesign.inset(isDark)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?",
            color = if (active) OnChosen else MaterialTheme.colorScheme.onSurface,
            fontFamily = SnProFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
        )
    }
}

@Composable
private fun Muted(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text, modifier, color = color, fontFamily = SnProFamily, fontSize = 13.sp, lineHeight = 18.sp)
}

@Composable
private fun CardTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier, color = MaterialTheme.colorScheme.onSurface, fontFamily = SnProFamily,
        fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 22.sp,
    )
}

@Composable
private fun StepCard(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().softSurface(isAppInDarkTheme()).padding(16.dp),
        verticalArrangement = spacedBy(14.dp),
    ) { content() }
}

/** Главное действие шага; недоступное видно, но не нажимается. */
@Composable
private fun StepAction(text: String, onClick: () -> Unit, enabled: Boolean = true, busy: Boolean = false) {
    val isDark = isAppInDarkTheme()
    if (busy) {
        Box(Modifier.fillMaxWidth().height(52.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(24.dp), color = BrandOrange, strokeWidth = 2.5.dp)
        }
        return
    }
    ByokCapsule(
        text = text,
        onClick = onClick,
        background = if (enabled) ByokCta else Redesign.inset(isDark),
        foreground = if (enabled) OnBrand else MaterialTheme.colorScheme.onSurfaceVariant,
        height = 52.dp,
        fontSize = 16.sp,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun QuietAction(text: String, onClick: () -> Unit, enabled: Boolean = true) {
    ByokCapsule(
        text = text,
        onClick = onClick,
        background = Redesign.inset(isAppInDarkTheme()),
        foreground = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f),
        height = 46.dp,
        fontSize = 15.sp,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Поле шага: ровная заливка, в фокусе — фирменный кант, у непустого — крестик. */
@Composable
private fun StepField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    clearLabel: String,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    actions: KeyboardActions = KeyboardActions.Default,
) {
    val isDark = isAppInDarkTheme()
    val shape = RoundedCornerShape(18.dp)
    var focused by remember { mutableStateOf(false) }
    val onSurface = MaterialTheme.colorScheme.onSurface
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(shape)
            .background(Redesign.inset(isDark))
            .then(if (focused) Modifier.border(1.5.dp, BrandOrange, shape) else Modifier)
            .padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f).padding(vertical = 14.dp), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    placeholder, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = SnProFamily, fontSize = 15.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            SpringyBasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = onSurface, fontFamily = SnProFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp),
                cursorBrush = SolidColor(BrandOrange),
                keyboardOptions = keyboard,
                keyboardActions = actions,
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
            )
        }
        if (value.isNotEmpty()) {
            Box(
                Modifier.size(40.dp).tactile(pressedScale = 0.88f, onClick = { onValueChange("") })
                    .semantics { contentDescription = clearLabel },
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ph_x), null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
internal fun ProviderStep(uiState: AiConnectUiState, viewModel: AiConnectViewModel, byok: ByokStrings, ru: Boolean) {
    val own = remember(ru) { StepStrings(ru) }
    val hint = when {
        uiState.manualPick -> byok.pickHint
        uiState.level == FingerprintLevel.HIGH -> null
        uiState.level == FingerprintLevel.AMBIGUOUS -> byok.ambiguousHint
        else -> byok.unknownHint
    }
    hint?.let { Muted(it) }

    val full = uiState.showAll || uiState.candidates.isEmpty()
    val list = if (full) uiState.allSpecs else uiState.candidates
    var query by rememberSaveable { mutableStateOf("") }
    if (list.size >= PROVIDER_SEARCH_FROM) StepField(query, { query = it }, own.findProvider, own.clear)
    val needle = if (list.size >= PROVIDER_SEARCH_FROM) query.trim() else ""
    val shown = list.filter { spec ->
        needle.isEmpty() || spec.displayName.contains(needle, true) || spec.aliases.any { it.contains(needle, true) }
    }
    Column(verticalArrangement = spacedBy(Redesign.Gap)) {
        shown.forEach { spec ->
            SheetRowCard(
                title = spec.displayName,
                summary = addressOf(spec, byok),
                onClick = { viewModel.choose(spec) },
                leading = { LetterTile(spec.displayName) },
                trailing = { SheetChevron() },
                summaryLines = 1,
            )
        }
    }
    if (shown.isEmpty()) Muted(own.nothing)
    if (!full) QuietAction(byok.allProviders, viewModel::showAllProviders)
}

private fun addressOf(spec: ProviderSpec, byok: ByokStrings): String? {
    if (spec.needsBaseUrl) return byok.ownAddress
    return spec.baseUrl.ifBlank { spec.regions.values.firstOrNull().orEmpty() }
        .substringAfter("://").substringBefore('/').takeIf { it.isNotBlank() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AddressStep(uiState: AiConnectUiState, viewModel: AiConnectViewModel, byok: ByokStrings, ru: Boolean) {
    val spec = uiState.selected ?: return
    val own = remember(ru) { StepStrings(ru) }
    StepCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacedBy(14.dp)) {
            LetterTile(spec.displayName)
            Column(Modifier.weight(1f)) {
                CardTitle(spec.displayName)
                if (spec.keyOptional) Muted(byok.keyOptionalHint)
            }
        }
        if (spec.needsRegion) {
            Muted(byok.regionLabel)
            FlowRow(horizontalArrangement = spacedBy(8.dp), verticalArrangement = spacedBy(8.dp)) {
                spec.regions.keys.forEach { region ->
                    ChoiceChip(region, selected = uiState.region == region, onClick = { viewModel.setRegion(region) })
                }
            }
        }
        if (spec.needsBaseUrl) {
            Muted(own.serverAddress)
            StepField(
                value = uiState.customUrl,
                onValueChange = viewModel::setCustomUrl,
                placeholder = spec.baseUrlHint.ifBlank { byok.urlPlaceholder },
                clearLabel = own.clear,
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                actions = KeyboardActions(onGo = { viewModel.confirmDetails() }),
            )
            uiState.problem?.let { Problem(problemText(it.kind, it.rejection, byok)) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacedBy(14.dp)) {
                Text(
                    byok.localSwitch, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurface,
                    fontFamily = SnProFamily, fontSize = 14.sp, lineHeight = 19.sp,
                )
                IosSwitch(checked = uiState.allowLocal, onCheckedChange = viewModel::setAllowLocal)
            }
        } else {
            uiState.problem?.let { Problem(problemText(it.kind, it.rejection, byok)) }
        }
    }
    StepAction(byok.connect, viewModel::confirmDetails)
}

@Composable
private fun Problem(text: String) {
    Row(horizontalArrangement = spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(R.drawable.ph_warning_fill), null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
        Muted(text, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
internal fun CheckingStep(uiState: AiConnectUiState, byok: ByokStrings) {
    StepCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacedBy(14.dp)) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp), color = BrandOrange, strokeWidth = 3.dp)
            }
            Column(Modifier.weight(1f)) {
                CardTitle(byok.checking)
                uiState.destination?.let { Muted("${byok.sendsTo} $it") }
            }
        }
    }
}

@Composable
internal fun ModelStep(uiState: AiConnectUiState, viewModel: AiConnectViewModel, byok: ByokStrings, ru: Boolean) {
    val own = remember(ru) { StepStrings(ru) }
    val outcome = uiState.outcome
    val isDark = isAppInDarkTheme()
    val tone = when {
        outcome == null || outcome.isValid -> ByokSuccess
        outcome.allowsSaveUnverified -> BrandOrange
        else -> MaterialTheme.colorScheme.error
    }
    StepCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacedBy(14.dp)) {
            Box(Modifier.size(44.dp).clip(Redesign.InnerShape).background(tone.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(
                    painterResource(if (tone == ByokSuccess) R.drawable.ph_check else R.drawable.ph_warning_fill),
                    null, tint = tone, modifier = Modifier.size(22.dp),
                )
            }
            Column(Modifier.weight(1f)) {
                outcome?.let { CardTitle(outcomeText(it, byok)) }
                Muted(listOfNotNull(uiState.selected?.displayName, uiState.destination?.substringAfter("://")).joinToString(" · "))
            }
        }
        if (uiState.duplicate) Problem(byok.duplicate)
    }
    if (!uiState.canSave) return

    val saveLabel = if (uiState.verified) byok.connect else byok.saveUnverified
    if (uiState.models.isEmpty()) {
        StepCard {
            CardTitle(byok.modelId)
            Muted(byok.modelsEmpty)
            StepField(uiState.manualModel, viewModel::setManualModel, byok.modelId, own.clear)
            StepAction(saveLabel, viewModel::save, busy = uiState.busy)
        }
        TestRequest(uiState, viewModel, byok)
        return
    }

    // Выбранная модель и кнопка стоят над списком: под сорока строками их никто не находил.
    val current = uiState.models.firstOrNull { it.id == uiState.selectedModelId }
    StepCard {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacedBy(14.dp)) {
            LetterTile(current?.let(::shortName) ?: "?", active = current != null)
            Column(Modifier.weight(1f)) {
                Muted(own.modelInUse)
                CardTitle(current?.let(::shortName) ?: own.noModel)
            }
        }
        StepAction(saveLabel, viewModel::save, enabled = current != null, busy = uiState.busy)
    }
    TestRequest(uiState, viewModel, byok)

    val query = uiState.modelQuery.trim()
    val found = remember(uiState.models, query) {
        uiState.models.filter { query.isEmpty() || it.id.contains(query, true) || it.name.contains(query, true) }
    }
    val rest = found.filter { it.id != uiState.selectedModelId }
    Column(verticalArrangement = spacedBy(4.dp)) {
        CardTitle(own.otherModels)
        Muted(own.tapHint)
    }
    StepField(uiState.modelQuery, viewModel::setModelQuery, byok.modelsFilter, own.clear)
    Column(verticalArrangement = spacedBy(Redesign.Gap)) {
        rest.take(MODELS_SHOWN).forEach { model -> ModelRow(model, own, isDark, !uiState.busy) { viewModel.pickModel(model.id) } }
    }
    if (rest.isEmpty()) Muted(own.nothing)
    if (rest.size > MODELS_SHOWN) Muted(own.shown(MODELS_SHOWN, rest.size))
}

@Composable
private fun TestRequest(uiState: AiConnectUiState, viewModel: AiConnectViewModel, byok: ByokStrings) {
    if (!uiState.canTestWithRequest && uiState.outcome !is ProbeOutcome.Unverifiable) return
    StepCard {
        Muted(byok.testHint)
        QuietAction(byok.testRequest, viewModel::testWithRequest, enabled = uiState.canTestWithRequest)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelRow(model: ModelInfo, own: StepStrings, isDark: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .tactile(pressedScale = 0.98f, enabled = enabled, onClick = onClick)
            .softSurface(isDark)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = spacedBy(14.dp),
    ) {
        LetterTile(shortName(model))
        Column(Modifier.weight(1f), verticalArrangement = spacedBy(3.dp)) {
            Text(
                shortName(model), color = MaterialTheme.colorScheme.onSurface, fontFamily = SnProFamily,
                fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 19.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                model.id, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = SnProFamily,
                fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val facts = remember(model, own) { factsOf(model, own) }
            if (facts.isNotEmpty()) {
                FlowRow(
                    Modifier.padding(top = 3.dp),
                    horizontalArrangement = spacedBy(6.dp), verticalArrangement = spacedBy(6.dp),
                ) { facts.forEach { SoftPill(it, isDark) } }
            }
        }
        SheetChevron()
    }
}

/** «Anthropic: Claude …» → «Claude …»: разработчик уже есть в идентификаторе под названием. */
private fun shortName(model: ModelInfo): String =
    model.name.ifBlank { model.id }.let { name -> name.substringAfter(": ", name) }

/** Только то, что сообщил сам провайдер: пустые сведения не показываются. */
private fun factsOf(model: ModelInfo, own: StepStrings): List<String> = buildList {
    model.contextWindow?.takeIf { it > 0 }?.let { add(if (it >= 1_000_000) "${it / 1_000_000}M" else "${(it / 1000).coerceAtLeast(1)}K") }
    if (model.capabilities.vision == Cap.YES) add(own.vision)
    val price = model.pricing
    if (price != null && price.input == 0.0 && price.output == 0.0) add(own.free)
}
