package com.example.myapplication.localplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.ui.shared.components.GrabberHandle
import com.example.myapplication.ui.shared.components.MotionBottomSheet
import com.example.myapplication.ui.shared.components.rememberIosSheetSwipe
import com.example.myapplication.ui.shared.theme.BrandOrangeBright
import com.example.myapplication.ui.shared.theme.IosScroll
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.SheetStyle
import com.example.myapplication.ui.shared.theme.SnProFamily

/**
 * Панель «Субтитры» в том же виде, что панель озвучки ([PlayerAudioSheet]): тёмная шторка, шапка с
 * «Закрыть», плоские скруглённые строки с оранжевой точкой у выбранной.
 *
 * Меню многоуровневое: открытый раздел остаётся сверху строкой-родителем ([parents]), остальные
 * строки уезжают, а под родителем появляются дочерние ([options]). Нажатие на родителя и системная
 * «Назад» поднимают меню на уровень выше; на корне «Назад» закрывает шторку. Строки с одним id
 * остаются одной строкой между уровнями — поэтому родитель именно «едет» вверх.
 */
@Composable
internal fun PlayerSubtitleSheet(
    state: MutableTransitionState<Boolean>,
    parents: List<SubtitleOption>,
    options: List<SubtitleOption>,
    ru: Boolean,
    onSelect: (SubtitleOption) -> Unit,
    onDismiss: () -> Unit,
) {
    BackHandler { parents.lastOrNull()?.let(onSelect) ?: onDismiss() }
    val swipe = rememberIosSheetSwipe(onDismiss)
    val listState = rememberLazyListState()
    val rows = remember(parents, options) {
        (parents.map { it to true } + options.map { it to false }).distinctBy { it.first.id }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val limit = (maxHeight - statusTop - SheetStyle.FloatBottom - 24.dp).coerceAtLeast(160.dp)
        MotionBottomSheet(
            visibleState = state,
            onDismiss = onDismiss,
            isDark = true,
            containerColor = Color(0xFF17130F),
            scrimModifier = Modifier.pointerInput(Unit) { consumeEverything() },
            // Высота шторки плавно подстраивается под число строк: на странице языков их десятки.
            panelModifier = Modifier
                .animateContentSize(MotionTokens.standard())
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .heightIn(max = limit),
            swipe = swipe,
        ) {
            GrabberHandle(isDark = true, modifier = swipe.handleModifier)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 6.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (ru) "Субтитры" else "Subtitles", color = Color.White, fontFamily = SnProFamily,
                    fontWeight = FontWeight.Bold, fontSize = 22.sp, modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier.defaultMinSize(minHeight = 40.dp).clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                        .clickable(role = Role.Button, onClick = onDismiss)
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (ru) "Закрыть" else "Close", color = Color.White, fontFamily = SnProFamily,
                        fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
                    )
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f, fill = false),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                flingBehavior = IosScroll.flingBehavior(),
            ) {
                items(rows, key = { it.first.id }) { (option, isParent) ->
                    SubtitleRow(
                        option = option,
                        isParent = isParent,
                        ru = ru,
                        onSelect = onSelect,
                        modifier = Modifier.animateItem(
                            fadeInSpec = MotionTokens.tweenStandard(),
                            placementSpec = MotionTokens.seasonExpansion(),
                            fadeOutSpec = MotionTokens.tweenFast(),
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun SubtitleRow(
    option: SubtitleOption,
    isParent: Boolean,
    ru: Boolean,
    onSelect: (SubtitleOption) -> Unit,
    modifier: Modifier,
) {
    val isInfo = !isParent && option.action == "info"
    if (isInfo) {
        Text(
            option.label, color = Color.White.copy(alpha = 0.6f), fontFamily = SnProFamily, fontSize = 13.sp,
            modifier = modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
        )
        return
    }
    val isSection = !isParent && option.action?.startsWith("page:") == true
    val tint = if (isParent || option.isSelected) 0.34f else 0.22f
    val base = modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = tint))
    val pack = option.pack
    val soon = pack?.kind == PackBadgeKind.SOON
    val interactive = when {
        soon -> base
        isParent || isSection || pack != null -> base.clickable(role = Role.Button) { onSelect(option) }
        else -> base.selectable(selected = option.isSelected, role = Role.RadioButton) { onSelect(option) }
    }
    Row(interactive.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (isParent) {
            Text("‹", color = BrandOrangeBright, fontFamily = SnProFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Spacer(Modifier.width(12.dp))
        }
        Text(
            option.label, color = Color.White.copy(alpha = if (soon) 0.4f else 1f), fontFamily = SnProFamily,
            fontWeight = if (isParent) FontWeight.Bold else FontWeight.SemiBold, fontSize = 15.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        if (pack != null) {
            Spacer(Modifier.width(10.dp))
            if (soon) {
                Text(
                    if (ru) "скоро" else "soon", color = Color.White.copy(alpha = 0.4f), fontFamily = SnProFamily, fontSize = 12.sp,
                )
            } else {
                PackBadgeView(pack)
            }
        } else if (option.isSelected) {
            Spacer(Modifier.width(10.dp))
            SelectionCheck()
        } else if (isSection) {
            Spacer(Modifier.width(10.dp))
            Text("›", color = Color.White.copy(alpha = 0.5f), fontFamily = SnProFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }
    }
}

/**
 * Галочка выбранной строки: оранжевая, прорисовывается при появлении. Выбранной бывает ровно одна строка уровня
 * (единый выбор), поэтому галочка на языке перевода заменяет прежнюю, а не копится рядом с ней.
 */
@Composable
private fun SelectionCheck() {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val draw by animateFloatAsState(if (shown) 1f else 0f, MotionTokens.springSnappy(), label = "selection-check")
    Canvas(Modifier.size(20.dp)) {
        val a = Offset(size.width * 0.20f, size.height * 0.54f)
        val b = Offset(size.width * 0.42f, size.height * 0.74f)
        val c = Offset(size.width * 0.80f, size.height * 0.30f)
        val stroke = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val color = BrandOrangeBright
        // Короткое плечо рисуется на первой половине прогресса, длинное — на второй.
        val p = draw.coerceIn(0f, 1f)
        val first = (p * 2f).coerceIn(0f, 1f)
        val second = (p * 2f - 1f).coerceIn(0f, 1f)
        val mid = Offset(a.x + (b.x - a.x) * first, a.y + (b.y - a.y) * first)
        drawLine(color, a, mid, stroke.width, StrokeCap.Round)
        if (second > 0f) {
            drawLine(color, b, Offset(b.x + (c.x - b.x) * second, b.y + (c.y - b.y) * second), stroke.width, StrokeCap.Round)
        }
    }
}
