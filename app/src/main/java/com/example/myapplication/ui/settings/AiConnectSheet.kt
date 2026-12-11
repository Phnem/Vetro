package com.example.myapplication.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myapplication.data.ai.byok.FingerprintLevel
import com.example.myapplication.data.ai.byok.OriginRejection
import com.example.myapplication.data.ai.byok.ProbeOutcome
import com.example.myapplication.data.ai.byok.ProviderSpec
import com.example.myapplication.data.ai.byok.TargetProblem
import com.example.myapplication.data.ai.byok.UnreachableReason
import com.example.myapplication.ui.shared.mascot.LoginMascot
import com.example.myapplication.ui.shared.mascot.PeekAspect
import com.example.myapplication.ui.shared.mascot.PeekSeatFraction
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.example.myapplication.utils.ByokStrings
import com.example.myapplication.utils.getAiConnectStrings
import com.example.myapplication.utils.getByokStrings
import org.koin.androidx.compose.koinViewModel

private const val MAX_MODELS_SHOWN = 40

/**
 * AI Connect (Universal BYOK): мастер подключения ключа и список подключений — карточками
 * в языке панели «Дополнительные источники» (см. SettingsPanelParts).
 *
 * Порядок: ключ → подтверждение адреса назначения → (регион/адрес) → проверка → модели → сохранение.
 * Ключ уходит в сеть только после того, как пользователь выбрал адрес.
 */
@Composable
fun AiConnectSheet(
    onDismiss: () -> Unit,
    sharedModifier: Modifier = Modifier,
) {
    val settingsVm: SettingsViewModel = koinViewModel()
    val settingsState by settingsVm.uiState.collectAsStateWithLifecycle()
    val strings = getAiConnectStrings(settingsState.language)
    val byok = getByokStrings(settingsState.language)

    val viewModel: AiConnectViewModel = koinViewModel()
    DisposableEffect(viewModel) { onDispose { viewModel.discardDraft() } }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    SettingsPanelColumn(modifier = sharedModifier.heightIn(max = 640.dp)) {
        SettingsPanelHeader(title = strings.sheetTitle, doneLabel = strings.doneButton, onDone = onDismiss)
        if (uiState.step != ConnectStep.INPUT) PanelHint(strings.sheetSubtitle)

        when (uiState.step) {
            ConnectStep.INPUT -> InputStep(uiState, viewModel, strings.sheetSubtitle, strings.inputPlaceholder, byok) {
                uriHandler.openUri(viewModel.apiKeyUrlForCurrentInput())
            }
            ConnectStep.CHOOSE -> ChooseStep(uiState, viewModel, byok)
            ConnectStep.DETAILS -> DetailsStep(uiState, viewModel, byok)
            ConnectStep.CHECKING -> PanelCard {
                Text(byok.checking, fontFamily = SnProFamily, style = MaterialTheme.typography.bodyMedium)
                uiState.destination?.let { DestinationLine(byok, it) }
            }
            ConnectStep.RESULT -> ResultStep(uiState, viewModel, byok)
        }

        Text(
            text = "${strings.storageHint} ${byok.localOnlyHint}",
            style = MaterialTheme.typography.bodySmall,
            fontFamily = SnProFamily,
            color = muted,
        )

        if (uiState.profiles.isNotEmpty()) {
            Text(
                text = byok.connectedTitle,
                style = MaterialTheme.typography.titleSmall,
                fontFamily = SnProFamily,
                color = muted,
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

@Composable
private fun InputStep(
    uiState: AiConnectUiState,
    viewModel: AiConnectViewModel,
    hint: String,
    placeholder: String,
    byok: ByokStrings,
    onGetKey: () -> Unit,
) {
    val isDark = isAppInDarkTheme()
    var focused by remember { mutableStateOf(false) }
    // Как на экране входа: пока в поле печатают скрытый ключ, маскот закрывает глаза ладонями;
    // стоит открыть ключ глазком, и он смотрит.
    val covered = focused && !uiState.showKey && !uiState.isBusy
    val mascotWidth = 190.dp
    val mascotHeight = mascotWidth / PeekAspect
    // Сиденье маскота — верхняя кромка карточки: корпус над ней, ноги свисают поверх карточки.
    val seatY = mascotHeight * PeekSeatFraction
    val legs = mascotHeight - seatY
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Box(Modifier.fillMaxWidth()) {
        Column {
            Spacer(Modifier.height(seatY - 3.dp))
            PanelCard {
                Spacer(Modifier.height(legs - 14.dp))
                PanelPillField(
                    value = uiState.input,
                    onValueChange = viewModel::onInputChange,
                    placeholder = placeholder,
                    icon = Icons.Outlined.Key,
                    enabled = !uiState.isBusy,
                    masked = !uiState.showKey,
                    revealIcon = if (uiState.showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    onToggleReveal = viewModel::toggleShowKey,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { viewModel.next() }),
                    onFocusChange = { focused = it },
                )
                PanelButton(
                    text = byok.next,
                    onClick = viewModel::next,
                    enabled = uiState.input.isNotBlank() && !uiState.isBusy,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InputLink(byok.getKey, MaterialTheme.colorScheme.primary, onGetKey)
                    InputLink(byok.pickProvider, muted, viewModel::openPicker, Modifier.weight(1f, fill = false))
                }
            }
        }
        Box(
            Modifier.align(Alignment.TopStart).fillMaxWidth(0.5f).height(seatY),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                text = hint,
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = SnProFamily,
                color = muted,
            )
        }
        LoginMascot(
            covered = covered,
            isDark = isDark,
            modifier = Modifier.align(Alignment.TopEnd).padding(end = 6.dp).width(mascotWidth),
        )
    }
}

/** Текстовая ссылка под кнопкой, как «Забыли пароль?» на экране входа. */
@Composable
private fun InputLink(text: String, color: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = color,
        fontFamily = SnProFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        maxLines = 2,
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
    )
}

@Composable
private fun ChooseStep(uiState: AiConnectUiState, viewModel: AiConnectViewModel, byok: ByokStrings) {
    val hint = when (uiState.level) {
        FingerprintLevel.HIGH -> null
        FingerprintLevel.AMBIGUOUS -> byok.ambiguousHint
        else -> byok.unknownHint
    }
    hint?.let { PanelHint(it) }

    val list = if (uiState.showAll || uiState.candidates.isEmpty()) uiState.allSpecs else uiState.candidates
    list.forEach { spec -> ProviderCard(spec, byok, onClick = { viewModel.choose(spec) }) }

    if (!uiState.showAll && uiState.candidates.isNotEmpty()) {
        PanelPillButton(text = byok.allProviders, compact = true, onClick = viewModel::showAllProviders)
    }
    PanelPillButton(text = byok.back, compact = true, onClick = viewModel::back)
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
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
            onClick = { viewModel.selectModel(model.id) },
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

private fun outcomeText(outcome: ProbeOutcome, s: ByokStrings): String = when (outcome) {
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

private fun problemText(problem: TargetProblem, rejection: OriginRejection?, s: ByokStrings): String = when {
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
