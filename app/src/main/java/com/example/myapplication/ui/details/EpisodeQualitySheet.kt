package com.example.myapplication.ui.details

import com.example.myapplication.ui.design.Icon
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.kyant.backdrop.Backdrop
import com.phnem.vetro.R
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val QualityMenuWidth = 232.dp

/** Высота строки [DetailsMenuRow]: 24dp иконка + по 14dp сверху и снизу. */
private val QualityRowHeight = 52.dp

/**
 * Меню качества поверх экрана Details. Живёт здесь, а не на странице серий: страница целиком лежит
 * под `layerBackdrop`, и стекло внутри неё читало бы само себя. Состояние VM подписано тут же,
 * чтобы его изменения не перерисовывали весь экран.
 */
@Composable
internal fun BoxScope.EpisodeQualityOverlay(
    viewModel: EpisodeMenuViewModel,
    anchor: () -> Rect?,
    backdrop: Backdrop,
    isDark: Boolean,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Фильмы и сериалы сначала выбирают источник своей шторкой на странице серий.
    val picker = state.qualityPicker?.takeIf { it.sources.isEmpty() } ?: return
    EpisodeQualityMenu(
        state = picker,
        selectedQuality = state.selectedQuality,
        anchor = anchor(),
        backdrop = backdrop,
        isDark = isDark,
        onSelect = viewModel::selectQuality,
        onDismiss = viewModel::dismissQualityPicker,
    )
}

@Composable
private fun BoxScope.EpisodeQualityMenu(
    state: EpisodeQualityPickerState,
    selectedQuality: Int?,
    anchor: Rect?,
    backdrop: Backdrop,
    isDark: Boolean,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val density = LocalDensity.current
    var shown by remember(state) { mutableStateOf(false) }
    var pendingSelection by remember(state) { mutableStateOf<Int?>(null) }
    var closeRequested by remember(state) { mutableStateOf(false) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var area by remember { mutableStateOf(IntSize.Zero) }

    fun close(selection: Int? = null) {
        if (closeRequested) return
        pendingSelection = selection
        closeRequested = true
        shown = false
    }

    LaunchedEffect(state) { shown = true }
    LaunchedEffect(closeRequested) {
        if (!closeRequested) return@LaunchedEffect
        delay(200)
        pendingSelection?.let(onSelect) ?: onDismiss()
    }
    BackHandler { close() }

    val progress by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = if (shown) MotionTokens.menuPop() else MotionTokens.sheetDismissForced(),
        label = "episodeQuality",
    )
    val textColor = detailsMenuTextColor()

    Box(
        Modifier
            .fillMaxSize()
            .zIndex(8f)
            .onGloballyPositioned {
                origin = it.positionInWindow()
                area = it.size
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) { close() },
    ) {
        if (area == IntSize.Zero) return@Box

        val width = with(density) { QualityMenuWidth.toPx() }
        val height = with(density) {
            (QualityRowHeight * state.options.size + DetailsMenuPanelPadding * 2).toPx()
        }
        val margin = with(density) { 12.dp.toPx() }
        val gap = with(density) { 8.dp.toPx() }
        // Якорь приходит в координатах окна. Шапка с чипом могла уехать за край списка: тогда
        // меню встаёт у середины экрана.
        val chip = anchor?.translate(-origin.x, -origin.y)?.takeIf { it.bottom > 0f && it.top < area.height }
        val anchorCenterX = chip?.center?.x ?: (area.width / 2f)
        val anchorTop = chip?.top ?: (area.height * 0.35f)
        val anchorBottom = chip?.bottom ?: (area.height * 0.35f)
        val x = (anchorCenterX - width / 2f).coerceIn(margin, (area.width - width - margin).coerceAtLeast(margin))
        val below = anchorBottom + gap + height + margin <= area.height
        val y = if (below) anchorBottom + gap else (anchorTop - gap - height).coerceAtLeast(margin)
        val pivot = TransformOrigin(((anchorCenterX - x) / width).coerceIn(0f, 1f), if (below) 0f else 1f)

        Column(
            modifier = Modifier
                .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .graphicsLayer {
                    transformOrigin = pivot
                    val s = 0.82f + 0.18f * progress
                    scaleX = s
                    scaleY = s
                    alpha = progress.coerceIn(0f, 1f)
                }
                .width(QualityMenuWidth)
                .detailsMenuPanel(backdrop, isDark),
        ) {
            state.options.forEach { option ->
                val selected = selectedQuality == option.resolution
                DetailsMenuRow(
                    icon = R.drawable.ph_high_definition,
                    label = option.label,
                    tint = textColor,
                    onClick = { close(option.resolution) },
                    modifier = Modifier.fillMaxWidth(),
                    trailing = if (!selected) null else {
                        {
                            Icon(
                                painterResource(R.drawable.ph_check),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    },
                )
            }
        }
    }
}
