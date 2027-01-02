package com.example.myapplication.ui.home

import com.example.myapplication.ui.design.DesignSwitch
import com.example.myapplication.ui.design.Chosen
import com.example.myapplication.ui.design.orNext
import com.example.myapplication.ui.design.BrandOrange
import com.example.myapplication.ui.design.Icon
import com.example.myapplication.ui.design.PaddingValues
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.design.spacedBy
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.SimpGlassCard
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.kyant.backdrop.Backdrop

/** Одна плашка выбора раздела поиска. [soon] — раздел есть, но выключен: плашка видна, приглушена и не нажимается. */
internal data class SearchTypeChip(
    val key: String,
    val icon: Int,
    val label: String,
    val selected: Boolean,
    val soon: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Прокручиваемый вбок ряд плашек с иконками, как фильтры в Google Maps. Ряд идёт от края до края экрана, а не
 * обрезается полями: содержимое начинается с общего отступа, но уезжает под край при прокрутке.
 */
@Composable
internal fun SearchTypeChips(
    chips: List<SearchTypeChip>,
    backdrop: Backdrop,
    edge: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .layout { measurable, constraints ->
                // Родитель даёт ширину внутри полей экрана; ряд расширяем на поля с обеих сторон.
                val extra = edge.roundToPx()
                val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = constraints.maxWidth + extra * 2))
                layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
            },
        contentPadding = PaddingValues(horizontal = edge),
        horizontalArrangement = spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(chips, key = { it.key }) { chip -> SearchTypeChipView(chip, backdrop) }
    }
}

@Composable
private fun SearchTypeChipView(chip: SearchTypeChip, backdrop: Backdrop) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    val fill by animateColorAsState(
        if (chip.selected) Chosen else Chosen.copy(alpha = 0f),
        MotionTokens.menuPop(),
        label = "searchChipFill",
    )
    val content by animateColorAsState(
        if (chip.selected) Color.Black.orNext(DesignSwitch.dark) { ink } else onSurface.copy(alpha = 0.85f),
        MotionTokens.menuPop(),
        label = "searchChipContent",
    )
    Box(
        Modifier
            .height(40.dp)
            .alpha(if (chip.soon) 0.5f else 1f)
            .clip(CircleShape)
            .clickable(enabled = !chip.soon, role = Role.Tab, onClick = chip.onClick),
    ) {
        SimpGlassCard(backdrop = backdrop, shape = CircleShape, modifier = Modifier.matchParentSize()) {}
        Box(Modifier.matchParentSize().background(fill, CircleShape))
        Row(
            Modifier.padding(horizontal = 16.dp).height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = spacedBy(8.dp),
        ) {
            Icon(painterResource(chip.icon), contentDescription = null, modifier = Modifier.size(18.dp), tint = content)
            Text(
                text = chip.label,
                color = content,
                fontSize = 14.sp,
                fontWeight = if (chip.selected) FontWeight.Bold else FontWeight.Medium,
                fontFamily = SnProFamily,
                maxLines = 1,
            )
        }
    }
}
