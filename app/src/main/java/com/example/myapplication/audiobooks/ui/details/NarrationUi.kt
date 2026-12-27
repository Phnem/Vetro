package com.example.myapplication.audiobooks.ui.details

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import com.example.myapplication.audiobooks.narration.NarrationEngine
import com.example.myapplication.audiobooks.narration.NarrationEstimate
import com.example.myapplication.audiobooks.narration.NarrationJob
import com.example.myapplication.audiobooks.narration.NarrationLanguage
import com.example.myapplication.audiobooks.narration.NarrationTarget
import com.example.myapplication.audiobooks.narration.NarrationTextResult
import com.example.myapplication.audiobooks.narration.NarrationUiState
import com.example.myapplication.audiobooks.narration.NarrationViewModel
import com.example.myapplication.audiobooks.narration.NarrationVoices
import com.example.myapplication.audiobooks.narration.PcPairing
import com.example.myapplication.audiobooks.ui.home.OrangeButton
import com.example.myapplication.ui.settings.AiConnectSheet
import com.example.myapplication.ui.shared.components.MotionBottomSheet
import com.example.myapplication.ui.shared.theme.BrandOrange
import com.example.myapplication.ui.shared.theme.LightPalette
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.phnem.vetro.R

/** В системном выборе не фильтруем по типу: у FB2 нет единого MIME, формат проверяется по содержимому. */
private const val ANY_FILE = "*/*"

private const val VETRO_MIND_RELEASES = "https://github.com/Phnem/VetroMind/releases"

/**
 * Круг «Озвучить ИИ» в ряду действий. Пока книга озвучивается, вместо значка — заполняющееся
 * кольцо с оставшимися минутами; готовая озвучка помечена оранжевым.
 */
@UnstableApi
@Composable
internal fun NarrationCircle(viewModel: NarrationViewModel, isDark: Boolean, strings: NarrationStrings, onClick: () -> Unit) {
    val job by viewModel.job.collectAsStateWithLifecycle()
    val active = job?.takeIf { it.status != NarrationJob.Status.DONE && it.status != NarrationJob.Status.FAILED }
    val fraction by animateFloatAsState(active?.fraction ?: 0f, label = "narrationRing")
    val ready = job?.status == NarrationJob.Status.DONE
    val bg = when {
        ready -> BrandOrange
        isDark -> Color.White.copy(alpha = 0.08f)
        LightPalette.warm -> LightPalette.Fill
        else -> Color.Black.copy(alpha = 0.06f)
    }
    val fg = if (isDark || ready) Color.White else Color.Black
    Box(
        Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(bg)
            .semantics { contentDescription = strings.action }
            .clickable(onClickLabel = strings.action, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (active == null) {
            Icon(painterResource(R.drawable.ph_waveform), contentDescription = null, tint = fg, modifier = Modifier.size(24.dp))
            if (job?.status == NarrationJob.Status.FAILED) {
                Box(Modifier.align(Alignment.TopEnd).padding(9.dp).size(9.dp).clip(CircleShape).background(BrandOrange))
            }
        } else {
            val track = fg.copy(alpha = 0.16f)
            // Ждём лимит или сеть — дуга приглушена.
            val arc = if (active.status == NarrationJob.Status.RUNNING) BrandOrange else BrandOrange.copy(alpha = 0.45f)
            Canvas(Modifier.fillMaxSize().padding(4.dp)) {
                val stroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                val inset = stroke.width / 2
                val arcSize = Size(size.width - stroke.width, size.height - stroke.width)
                drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = stroke)
                drawArc(arc, -90f, 360f * fraction, false, Offset(inset, inset), arcSize, style = stroke)
            }
            Text(
                active.etaSeconds?.let(strings::ring) ?: "${(active.fraction * 100).toInt()}%",
                color = fg,
                fontFamily = SnProFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
    }
}

/** Шторка озвучки и мастер ключа поверх неё. */
@UnstableApi
@Composable
internal fun NarrationSheets(
    viewModel: NarrationViewModel,
    target: NarrationTarget,
    isDark: Boolean,
    strings: NarrationStrings,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.pick(uri)
    }

    NarrationSheetHost(state.open, isDark, viewModel::close) {
        val job by viewModel.job.collectAsStateWithLifecycle()
        Column(
            Modifier.verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 28.dp).navigationBarsPadding().padding(bottom = 20.dp),
        ) {
            val onSurface = MaterialTheme.colorScheme.onSurface
            Text(strings.title, color = onSurface, fontFamily = SnProFamily, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Note(strings.hint)
            Spacer(Modifier.height(16.dp))
            val current = job
            if (current != null) {
                JobContent(current, state, strings, viewModel)
            } else {
                SetupContent(state, strings, viewModel, target) { picker.launch(arrayOf(ANY_FILE)) }
            }
        }
    }

    if (state.scanning) {
        VcaScanner(strings, onScanned = { viewModel.scanned(it, target) }, onDismiss = viewModel::scanCancelled)
    }

    NarrationSheetHost(state.connecting, isDark, viewModel::keyConnected) {
        AiConnectSheet(onDismiss = viewModel::keyConnected)
    }
}

@Composable
private fun NarrationSheetHost(visible: Boolean, isDark: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val transition = remember { MutableTransitionState(false) }
    LaunchedEffect(visible) { transition.targetState = visible }
    if (!transition.currentState && !transition.targetState) return
    MotionBottomSheet(visibleState = transition, onDismiss = onDismiss, isDark = isDark, panelModifier = Modifier.fillMaxWidth()) {
        content()
    }
}

@UnstableApi
@Composable
private fun JobContent(job: NarrationJob, state: NarrationUiState, strings: NarrationStrings, viewModel: NarrationViewModel) {
    val percent = (job.fraction * 100).toInt()
    when (job.status) {
        NarrationJob.Status.DONE -> {
            Heading(strings.done)
            Note("${strings.service(job.engine)} · ${job.voice.replaceFirstChar(Char::titlecase)}")
            if (state.launchFailed) Note(strings.launchFailed)
            Actions(strings.delete, viewModel::remove, strings.listen, viewModel::listen)
        }
        NarrationJob.Status.FAILED -> {
            Heading(strings.problem(job.problem))
            job.detail?.let { Note(it) }
            Note(strings.progress(percent, null))
            PairingState(state, strings)
            if (job.problem == NarrationJob.Problem.UNPAIRED) {
                Actions(strings.delete, viewModel::remove, strings.pcScan, viewModel::scan)
            } else {
                Actions(strings.delete, viewModel::remove, strings.resume, viewModel::resume)
            }
        }
        else -> {
            val onPc = job.engine == NarrationEngine.PC
            Heading(
                when {
                    onPc -> strings.pcStage(job.stage, job.downloadPercent)
                    job.status == NarrationJob.Status.QUEUED -> strings.queued
                    else -> strings.running
                },
            )
            Note(strings.progress(percent, job.etaSeconds))
            if (job.status == NarrationJob.Status.WAITING) Note(strings.problem(job.problem))
            if (onPc && job.status == NarrationJob.Status.WAITING) {
                Actions(strings.cancel, viewModel::remove, strings.checkNow, viewModel::resume)
            } else {
                Spacer(Modifier.height(16.dp))
                TextAction(strings.cancel, Modifier.fillMaxWidth(), viewModel::remove)
            }
        }
    }
}

@UnstableApi
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SetupContent(
    state: NarrationUiState,
    strings: NarrationStrings,
    viewModel: NarrationViewModel,
    target: NarrationTarget,
    onPick: () -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip(strings.byKey, !state.onPc) { viewModel.selectPc(false) }
        Chip(strings.onPc, state.onPc) { viewModel.selectPc(true) }
    }
    Spacer(Modifier.height(14.dp))
    if (state.onPc) {
        PcContent(state, strings, viewModel, target, onPick)
        return
    }

    val engine = state.engine
    if (engine == null) {
        Note(if (state.hasAnyKey) strings.keyWithoutVoice else strings.needKey)
        Spacer(Modifier.height(16.dp))
        OrangeButton(strings.addKey, Modifier.fillMaxWidth(), onClick = viewModel::connectKey)
        return
    }
    val text = readyText(state, strings, onPick) ?: return

    TextFacts(text, strings)
    Fact(strings.time, strings.duration(NarrationEstimate.processingSeconds(engine, text.chars)))
    Fact(strings.cost, strings.money(NarrationEstimate.costUsd(engine, text.chars)))

    if (state.engines.size > 1) {
        Spacer(Modifier.height(12.dp))
        Note(strings.engine)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.engines.forEach { Chip(strings.service(it), it == engine) { viewModel.selectEngine(it) } }
        }
    } else {
        Fact(strings.engine, strings.service(engine))
    }

    Spacer(Modifier.height(12.dp))
    Note(strings.voice)
    Spacer(Modifier.height(8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NarrationVoices.of(engine).forEach { Chip(it.name, it.id == state.voice) { viewModel.selectVoice(it.id) } }
    }
    if (engine == NarrationEngine.GEMINI) {
        Spacer(Modifier.height(12.dp))
        Note(strings.geminiFree)
    }
    Actions(strings.otherFile, onPick, strings.start) { viewModel.start(target) }
}

/** Готовый текст книги или то, что мешает его получить, вместе с выбором своего файла. */
@Composable
private fun readyText(state: NarrationUiState, strings: NarrationStrings, onPick: () -> Unit): NarrationTextResult.Ready? {
    if (state.loading) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(color = BrandOrange, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(10.dp))
            Note(strings.preparing)
        }
        return null
    }
    val text = state.text as? NarrationTextResult.Ready
    if (text == null) {
        Note(
            when (state.text) {
                NarrationTextResult.WrongLanguage -> strings.wrongLanguage
                NarrationTextResult.Unreadable -> strings.unreadable
                else -> strings.noText
            },
        )
        Spacer(Modifier.height(16.dp))
        OrangeButton(strings.pickFile, Modifier.fillMaxWidth(), onClick = onPick)
    }
    return text
}

@Composable
private fun TextFacts(text: NarrationTextResult.Ready, strings: NarrationStrings) {
    Fact(strings.textLanguage, if (text.language == NarrationLanguage.RU) strings.russian else strings.english)
    Fact(strings.volume, strings.characters(text.chars))
    Fact(strings.audio, strings.duration(NarrationEstimate.audioSeconds(text.chars)))
}

/** Озвучка на своём ПК: пока не подключён — инструкция и сканер, потом — книга и запуск. */
@UnstableApi
@Composable
private fun PcContent(
    state: NarrationUiState,
    strings: NarrationStrings,
    viewModel: NarrationViewModel,
    target: NarrationTarget,
    onPick: () -> Unit,
) {
    if (!state.pcSupported) {
        Note(strings.pcUnsupported)
        return
    }
    val computer = state.pcName
    if (computer == null) {
        val uriHandler = LocalUriHandler.current
        Note(strings.pcIntro)
        Spacer(Modifier.height(8.dp))
        Note(VETRO_MIND_RELEASES)
        PairingState(state, strings)
        Actions(strings.pcDownload, { uriHandler.openUri(VETRO_MIND_RELEASES) }, strings.pcScan, viewModel::scan)
        return
    }
    Fact(strings.pcComputer, computer)
    PairingState(state, strings)
    val text = readyText(state, strings, onPick)
    if (text != null) {
        TextFacts(text, strings)
        Fact(strings.time, strings.pcTime)
        Fact(strings.cost, strings.pcFree)
        Spacer(Modifier.height(10.dp))
        Note(strings.pcRoute)
        Actions(strings.otherFile, onPick, strings.pcStart) { viewModel.startOnPc(target) }
    }
    Spacer(Modifier.height(8.dp))
    TextAction(strings.pcRescan, Modifier.fillMaxWidth(), viewModel::scan)
    TextAction(strings.pcForget, Modifier.fillMaxWidth(), viewModel::forgetPc)
}

@Composable
private fun PairingState(state: NarrationUiState, strings: NarrationStrings) {
    val problem = state.pairingProblem?.takeIf { it != PcPairing.PAIRED }
    val message = when {
        state.pairing -> strings.pcConnecting
        problem != null -> strings.pairing(problem)
        else -> return
    }
    Spacer(Modifier.height(10.dp))
    Heading(message)
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurface,
        fontFamily = SnProFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    )
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun Note(text: String) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = SnProFamily, fontSize = 13.sp, lineHeight = 18.sp)
}

@Composable
private fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Note(label)
        Text(
            value,
            color = MaterialTheme.colorScheme.onSurface,
            fontFamily = SnProFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
        fontFamily = SnProFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) BrandOrange else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun TextAction(text: String, modifier: Modifier, onClick: () -> Unit) {
    Text(
        text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontFamily = SnProFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        textAlign = TextAlign.Center,
        modifier = modifier.clip(CircleShape).clickable(onClick = onClick).padding(vertical = 10.dp),
    )
}

@Composable
private fun Actions(secondary: String, onSecondary: () -> Unit, primary: String, onPrimary: () -> Unit) {
    Spacer(Modifier.height(18.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        TextAction(secondary, Modifier.weight(1f), onSecondary)
        OrangeButton(primary, Modifier.weight(1f), onClick = onPrimary)
    }
}
