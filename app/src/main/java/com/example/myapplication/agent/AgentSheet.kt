package com.example.myapplication.agent

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myapplication.ui.shared.FrostedMaterials
import com.example.myapplication.ui.shared.components.MotionBottomSheet
import com.example.myapplication.ui.shared.components.rememberIosSheetSwipe
import com.example.myapplication.ui.shared.frostedGlass
import com.example.myapplication.ui.shared.mascot.MascotEmptyState
import com.example.myapplication.ui.shared.mascot.MascotScene
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.example.myapplication.ui.shared.theme.sheetPanelShape
import com.kyant.backdrop.Backdrop
import com.phnem.vetro.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

private val orange = Color(0xFFE85002)
private val green = Color(0xFF34C759)

@Composable
internal fun AgentSheet(
    visible: Boolean,
    quota: AgentQuota?,
    ru: Boolean,
    backdrop: Backdrop,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = remember { MutableTransitionState(false) }
    motion.targetState = visible
    if (!motion.currentState && !motion.targetState) return

    val api: AgentApi = koinInject()
    val registry: ToolRegistry = koinInject()
    val scope = rememberCoroutineScope()
    val loop = remember(api, registry) { AgentLoop(api, registry, quota) }
    val strings = remember(ru) { AgentStrings(ru) }
    val state by loop.state.collectAsStateWithLifecycle()
    var draft by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    val dismiss = {
        job?.cancel()
        onDismiss()
    }
    LaunchedEffect(visible) { if (!visible) job?.cancel() }
    DisposableEffect(loop) { onDispose { job?.cancel() } }
    BackHandler(enabled = visible, onBack = dismiss)
    val swipe = rememberIosSheetSwipe(onDismiss = dismiss)
    val dark = isAppInDarkTheme()
    MotionBottomSheet(
        visibleState = motion,
        onDismiss = dismiss,
        isDark = dark,
        modifier = modifier,
        panelModifier = Modifier.fillMaxWidth().fillMaxHeight(0.88f).imePadding(),
        containerColor = Color.Transparent,
        swipe = swipe,
    ) {
        AgentChatContent(
            strings = strings,
            state = state,
            draft = draft,
            dark = dark,
            modifier = Modifier.frostedGlass(backdrop, sheetPanelShape(), FrostedMaterials.dock()),
            onDraft = { draft = it.take(AgentMode.FULL.maxChars) },
            onSend = { query ->
                if (visible && !state.running && job?.isActive != true && query.isNotBlank()) {
                    draft = ""
                    job = scope.launch { loop.send(query, if (ru) "ru" else "en", AgentMode.FULL) }
                }
            },
            onDecision = loop::decide,
            onDismiss = dismiss,
        )
    }
}

@Composable
private fun AgentChatContent(
    strings: AgentStrings,
    state: AgentChatState,
    draft: String,
    dark: Boolean,
    modifier: Modifier,
    onDraft: (String) -> Unit,
    onSend: (String) -> Unit,
    onDecision: (String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val text = if (dark) Color(0xFFF3F3F3) else Color(0xFF191919)
    val secondary = if (dark) Color(0xFFB9B9B9) else Color(0xFF555555)
    val bubble = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f)
    val list = rememberLazyListState()
    LaunchedEffect(state.turns.lastOrNull(), state.searching, state.running) {
        if (state.turns.isNotEmpty()) list.scrollToItem(state.turns.size)
    }
    Column(modifier.fillMaxWidth().fillMaxHeight().padding(horizontal = 18.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ph_sparkle_fill), null, Modifier.size(22.dp), orange)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(strings.title, style = MaterialTheme.typography.titleLarge, color = text, fontWeight = FontWeight.SemiBold)
                state.quota?.let { Text(strings.quota(it), style = MaterialTheme.typography.labelMedium, color = secondary) }
            }
            IconButton(onClick = onDismiss) {
                Icon(painterResource(R.drawable.ph_x), strings.close, Modifier.size(19.dp), text)
            }
        }
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f),
            state = list,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (state.turns.isEmpty()) item {
                MascotEmptyState(
                    scene = MascotScene.Question,
                    title = strings.empty,
                    modifier = Modifier.fillMaxWidth(),
                    illustrationSize = 132.dp,
                    titleColor = text,
                    subtitleColor = secondary,
                )
                for (example in strings.examples) {
                    TextButton(
                        onClick = { onSend(example) },
                        colors = ButtonDefaults.textButtonColors(contentColor = text),
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(example) }
                }
            }
            items(state.turns) { turn ->
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        turn.question,
                        Modifier.align(Alignment.End).background(bubble, RoundedCornerShape(18.dp)).padding(12.dp),
                        color = text,
                    )
                    for (card in turn.cards) AgentConfirmation(card, strings, text, secondary, bubble, onDecision)
                    turn.answer?.let { Text(it, color = text) }
                    turn.surface?.let(AgentSurface::parse)?.let { AgentSurfaceView(it, dark) }
                    turn.problem?.let { Text(strings.problem(it), color = secondary) }
                }
            }
            item {
                if (state.running && state.turns.lastOrNull()?.cards?.none { it.outcome == null } == true) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), color = orange, strokeWidth = 2.dp)
                        Text(if (state.searching) strings.searching else strings.thinking, color = secondary)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 14.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            TextField(
                value = draft,
                onValueChange = onDraft,
                modifier = Modifier.weight(1f),
                label = { Text(strings.prompt) },
                maxLines = 4,
                shape = RoundedCornerShape(18.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = bubble, unfocusedContainerColor = bubble,
                    focusedTextColor = text, unfocusedTextColor = text,
                    focusedLabelColor = secondary, unfocusedLabelColor = secondary,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = orange,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend(draft) }),
            )
            IconButton(onClick = { onSend(draft) }, enabled = !state.running && draft.isNotBlank()) {
                Icon(
                    painterResource(R.drawable.ph_arrow_left), strings.send, Modifier.size(22.dp).rotate(90f),
                    tint = if (!state.running && draft.isNotBlank()) orange else secondary,
                )
            }
        }
    }
}

@Composable
private fun AgentConfirmation(
    card: AgentCard,
    strings: AgentStrings,
    text: Color,
    secondary: Color,
    bubble: Color,
    onDecision: (String, Boolean) -> Unit,
) {
    val proposal = card.proposal
    val outcome = card.outcome
    if (outcome != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val confirmed = outcome == AgentActionOutcome.CONFIRMED
            Icon(painterResource(if (confirmed) R.drawable.ph_check else R.drawable.ph_x), null, Modifier.size(16.dp), if (confirmed) green else secondary)
            Text("${proposal.title} · ${strings.outcome(outcome)}", color = text, style = MaterialTheme.typography.bodySmall)
        }
        return
    }
    Box(Modifier.fillMaxWidth().background(bubble, RoundedCornerShape(18.dp))) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(proposal.title, color = text, fontWeight = FontWeight.SemiBold)
            Text(strings.change(proposal.change), color = secondary, style = MaterialTheme.typography.bodyMedium)
            val merge = proposal.change as? AgentChange.Merge
            merge?.removedTitles?.forEach { Text("• $it", color = text, style = MaterialTheme.typography.bodyMedium) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onDecision(proposal.id, true) },
                    colors = ButtonDefaults.buttonColors(containerColor = orange, contentColor = Color.Black),
                ) { Text(strings.confirm(proposal.change)) }
                OutlinedButton(onClick = { onDecision(proposal.id, false) }) { Text(strings.reject, color = text) }
            }
        }
    }
}
