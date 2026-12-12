package com.example.myapplication.ui.details

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.phnem.vetro.R
import androidx.annotation.DrawableRes
import com.example.myapplication.ui.shared.LocalModernUi
import com.example.myapplication.ui.shared.glassControl
import com.example.myapplication.ui.shared.theme.BrandOrangeBright
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.utils.Haptic
import com.example.myapplication.utils.performHaptic
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

private val PanelShape = RoundedCornerShape(22.dp)
internal val DetailsMenuPanelPadding = 6.dp

/**
 * Пузырь «⋯» в углу Details: то, что нужно, когда алгоритм ошибся или тайтл досмотрен вне
 * приложения. Три действия: отметить просмотренным, сменить обложку и признать источник неверным
 * (предлагает варианты тайтла, так уходит чужой «Psyren»). Два последних открывают шторку выбора,
 * см. [DetailsPickerSheet]. У манги меню нет: оно работает с каталогами аниме.
 *
 * Панель рисуется внутри экрана, а не в `DropdownMenu`/`Popup`: Popup — отдельное окно, и
 * `layerBackdrop` экрана оттуда не прочитать, меню получалось сплошным, а не стеклянным. Скрим и
 * панель — соседи кнопки, а не предки бэкдропа, поэтому запись слоя они не ломают.
 */
@Composable
internal fun BoxScope.DetailsOverflowMenu(
    backdrop: Backdrop,
    isDark: Boolean,
    ru: Boolean,
    onMarkWatched: () -> Unit,
    onChangeCover: () -> Unit,
    onWrongSource: () -> Unit,
    isSecret: Boolean,
    onToggleSecret: () -> Unit,
    /** false у манги: каталоги аниме ей не нужны, в меню остаётся только секретная папка. */
    showCatalogActions: Boolean = true,
    /** Смена обложки и «Источник неверен» ищут по каталогам аниме: фильму и сериалу они портили бы привязку. */
    showAnimeCatalogActions: Boolean = showCatalogActions,
) {
    val items = buildList {
        if (showCatalogActions) {
            add(DetailsMenuItem(R.drawable.ph_check_circle, if (ru) "Просмотрено" else "Mark as watched", haptic = Haptic.Success, onClick = onMarkWatched))
            add(DetailsMenuItem(R.drawable.ph_image, if (ru) "Сменить обложку" else "Change cover", onClick = onChangeCover))
            add(DetailsMenuItem(R.drawable.ph_link_break, if (ru) "Источник неверен" else "Wrong source", accent = true, onClick = onWrongSource))
        }
        add(
            DetailsMenuItem(
                icon = if (isSecret) R.drawable.ph_lock_simple_open else R.drawable.ph_lock_simple,
                label = when {
                    isSecret && ru -> "Вернуть в ленту"
                    isSecret -> "Move back to collection"
                    ru -> "В секретную папку"
                    else -> "Move to secret folder"
                },
                haptic = Haptic.Light,
                onClick = onToggleSecret,
            ),
        )
    }
    DetailsOverflowMenu(backdrop, isDark, ru, items)
}

/** Пункт меню «⋯»: [accent] красит его в акцентный цвет (опасное или «исправить»), [haptic] — отклик. */
internal data class DetailsMenuItem(
    @DrawableRes val icon: Int,
    val label: String,
    val accent: Boolean = false,
    val haptic: Haptic? = null,
    val onClick: () -> Unit,
)

/** То же меню с произвольным набором пунктов: им пользуются и страница тайтла, и страница книги. */
@Composable
internal fun BoxScope.DetailsOverflowMenu(
    backdrop: Backdrop,
    isDark: Boolean,
    ru: Boolean,
    items: List<DetailsMenuItem>,
) {
    val view = LocalView.current
    var expanded by remember { mutableStateOf(false) }
    val progress by animateFloatAsState(
        targetValue = if (expanded) 1f else 0f,
        animationSpec = if (expanded) MotionTokens.menuPop() else MotionTokens.sheetDismissForced(),
        label = "detailsOverflow",
    )
    val textColor = detailsMenuTextColor()

    BackHandler(enabled = expanded) { expanded = false }

    // Невидимый скрим ловит тап вне меню; слой над контентом, под кнопкой и панелью.
    if (expanded) {
        Box(
            Modifier
                .fillMaxSize()
                .zIndex(3f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { expanded = false },
        )
    }

    DetailsGlassBackButton(
        backdrop = backdrop,
        isDark = isDark,
        onClick = {
            performHaptic(view, Haptic.Light)
            expanded = !expanded
        },
        icon = Icons.Rounded.MoreHoriz,
        contentDescription = if (ru) "Ещё" else "More",
        modifier = Modifier
            .align(Alignment.TopEnd)
            .statusBarsPadding()
            .padding(top = 12.dp, end = 16.dp)
            .zIndex(4f),
    )

    if (progress > 0.001f) {
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                // Под кнопкой: 12 отступ + 48 высота + 8 зазор.
                .padding(top = 12.dp + 48.dp + 8.dp, end = 16.dp)
                .zIndex(4f)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(1f, 0f)
                    val s = 0.82f + 0.18f * progress
                    scaleX = s
                    scaleY = s
                    alpha = progress.coerceIn(0f, 1f)
                }
                .widthIn(min = 232.dp)
                .detailsMenuPanel(backdrop, isDark),
        ) {
            items.forEach { item ->
                DetailsMenuRow(
                    icon = item.icon,
                    label = item.label,
                    tint = if (item.accent) BrandOrangeBright else textColor,
                    onClick = {
                        expanded = false
                        item.haptic?.let { performHaptic(view, it) }
                        item.onClick()
                    },
                )
            }
        }
    }
}

/** Стеклянная панель меню Details: общая для «⋯» и выбора качества, чтобы они не разъехались. */
@Composable
internal fun Modifier.detailsMenuPanel(backdrop: Backdrop, isDark: Boolean): Modifier {
    val tint = if (isDark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.18f)
    val border = Color.White.copy(alpha = if (isDark) 0.22f else 0.28f)
    return clip(PanelShape)
        .glassControl(backdrop, PanelShape) {
            drawBackdrop(
                backdrop = backdrop,
                shape = { PanelShape },
                effects = {
                    vibrancy()
                    blur(24f.dp.toPx())
                    lens(8f.dp.toPx(), 24f.dp.toPx())
                },
                onDrawSurface = { drawRect(tint) },
            ).border(0.5.dp, border, PanelShape)
        }
        .padding(vertical = DetailsMenuPanelPadding)
}

@Composable
internal fun detailsMenuTextColor(): Color =
    if (LocalModernUi.current) MaterialTheme.colorScheme.onSurface else Color.White

/** Строка меню: контурная иконка 24dp, 16dp до подписи; [trailing] — отметка выбранного справа. */
@Composable
internal fun DetailsMenuRow(
    @DrawableRes icon: Int,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, color = tint, style = MaterialTheme.typography.bodyLarge)
        if (trailing != null) {
            Spacer(Modifier.weight(1f))
            trailing()
        }
    }
}
