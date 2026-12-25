package com.example.myapplication.ui.redesign

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.models.AppTheme
import com.example.myapplication.ui.shared.components.IosSelectionOption
import com.example.myapplication.ui.shared.theme.BrandOrange
import com.example.myapplication.ui.shared.theme.BrandSand
import com.example.myapplication.ui.shared.theme.DarkBackground
import com.example.myapplication.ui.shared.theme.LightPalette
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.phnem.vetro.R

/*
 * Общий язык шторок нового дизайна: крупный заголовок слева, круглые «назад» и «закрыть», ниже —
 * отдельные карточки с плиткой-значком. Выбор отмечается цветом плитки и галочкой, а не заливкой
 * всей карточки.
 */

/** Шапка шторки. [onBack] появляется у вложенной страницы, [onClose] закрывает шторку. */
@Composable
fun SheetHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    closeLabel: String = "",
    onClose: (() -> Unit)? = null,
    backLabel: String = "",
    onBack: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val isDark = isAppInDarkTheme()
    Row(
        modifier.fillMaxWidth().padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (onBack != null) {
            CircleAction(painterResource(R.drawable.ph_arrow_left), backLabel, isDark, onBack, size = HeaderAction)
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                fontFamily = SnProFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                lineHeight = 29.sp,
                letterSpacing = (-0.3).sp,
                modifier = Modifier.semantics { heading() },
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = SnProFamily,
                    fontSize = 14.sp,
                    lineHeight = 19.sp,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
        trailing?.invoke()
        if (onClose != null) {
            CircleAction(painterResource(R.drawable.ph_x), closeLabel, isDark, onClose, size = HeaderAction)
        }
    }
}

private val HeaderAction = 44.dp

/** Плитка под значок карточки. [selected] наливает её фирменным оранжевым. */
@Composable
fun SheetIconTile(icon: Painter, selected: Boolean = false) {
    val isDark = isAppInDarkTheme()
    val fill by animateColorAsState(
        if (selected) BrandOrange else Redesign.inset(isDark),
        MotionTokens.springSurface(),
        label = "sheetTileFill",
    )
    val tint by animateColorAsState(
        if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
        MotionTokens.springSurface(),
        label = "sheetTileTint",
    )
    Box(Modifier.size(46.dp).clip(Redesign.InnerShape).background(fill), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(23.dp))
    }
}

@Composable
fun SheetChevron() {
    Icon(
        painterResource(R.drawable.ph_caret_right),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
        modifier = Modifier.size(18.dp),
    )
}

/** Карточка-строка шторки: плитка, название, пояснение, статус и хвост. */
@Composable
fun SheetRowCard(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    status: String? = null,
    statusColor: Color = MaterialTheme.colorScheme.primary,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    summaryLines: Int = Int.MAX_VALUE,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.tactile(pressedScale = 0.98f, onClick = onClick) else Modifier)
            .softSurface(isAppInDarkTheme())
            .heightIn(min = 72.dp)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                color = MaterialTheme.colorScheme.onSurface,
                fontFamily = SnProFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                lineHeight = 20.sp,
            )
            if (summary != null) {
                Text(
                    summary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = SnProFamily,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    maxLines = summaryLines,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
            if (status != null) {
                Text(status, color = statusColor, fontFamily = SnProFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
        }
        trailing?.invoke()
    }
}

/** Отметка выбора: пустое кольцо или оранжевый круг с галочкой, выросший из центра. */
@Composable
private fun ChoiceMark(selected: Boolean, isDark: Boolean) {
    val amount = animateFloatAsState(if (selected) 1f else 0f, MotionTokens.press(), label = "choiceMark")
    Box(
        Modifier.size(24.dp).border(1.5.dp, Redesign.track(isDark), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = amount.value
                    scaleY = amount.value
                    alpha = amount.value.coerceIn(0f, 1f)
                }
                .background(BrandOrange, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(painterResource(R.drawable.ph_check), contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun ChoiceCard(
    title: String,
    summary: String?,
    selected: Boolean,
    isDark: Boolean,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
) {
    SheetRowCard(
        title = title,
        summary = summary,
        onClick = onClick,
        modifier = Modifier.semantics { this.selected = selected },
        leading = leading,
        trailing = { ChoiceMark(selected, isDark) },
    )
}

/** Лист выбора нового дизайна; набор параметров тот же, что у `IosSelectionSheet`. */
@Composable
internal fun RedesignSelectionSheet(
    title: String,
    options: List<IosSelectionOption>,
    selectedIndex: Int,
    isDark: Boolean,
    modifier: Modifier,
    doneLabel: String?,
    onSelect: (Int) -> Unit,
    onDone: (() -> Unit)?,
) {
    SheetBody(modifier) {
        SheetHeader(title)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(Redesign.Gap)) {
            options.forEachIndexed { index, option ->
                ChoiceCard(option.title, option.subtitle, index == selectedIndex, isDark, { onSelect(index) }) {
                    val icon = option.iconRes?.let { painterResource(it) } ?: option.icon?.let { rememberVectorPainter(it) }
                    if (icon != null) SheetIconTile(icon, index == selectedIndex)
                }
            }
        }
        if (doneLabel != null && onDone != null) SheetPrimaryButton(doneLabel, onDone)
    }
}

/** Главная кнопка внизу шторки. */
@Composable
fun SheetPrimaryButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = Redesign.ActionSize)
            .tactile(onClick = onClick)
            .background(BrandOrange, CircleShape)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Color.White, fontFamily = SnProFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp)
    }
}

@Composable
private fun SheetBody(modifier: Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) { content() }
}

/** Язык: вместо одинаковых глобусов — сам код языка. */
@Composable
internal fun LanguageSheet(title: String, language: com.example.myapplication.network.AppLanguage, isDark: Boolean, onSelect: (com.example.myapplication.network.AppLanguage) -> Unit) {
    SheetBody(Modifier) {
        SheetHeader(title)
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(Redesign.Gap)) {
            listOf(
                Triple("EN", "English", com.example.myapplication.network.AppLanguage.EN),
                Triple("RU", "Русский", com.example.myapplication.network.AppLanguage.RU),
                Triple("AR", "العربية", com.example.myapplication.network.AppLanguage.AR),
            ).forEach { (code, name, lang) ->
                val selected = language == lang
                ChoiceCard(name, null, selected, isDark, { onSelect(lang) }) {
                    val fill by animateColorAsState(
                        if (selected) BrandOrange else Redesign.inset(isDark), MotionTokens.springSurface(), label = "langFill",
                    )
                    Box(Modifier.size(46.dp).clip(Redesign.InnerShape).background(fill), contentAlignment = Alignment.Center) {
                        Text(
                            code,
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                            fontFamily = SnProFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                    }
                }
            }
        }
    }
}

/** Тема: три уменьшенных экрана рядом, выбор виден до нажатия. */
@Composable
internal fun ThemeSheet(
    title: String,
    /** Светлая, тёмная, системная. */
    labels: List<String>,
    selected: AppTheme,
    isDark: Boolean,
    onSelect: (AppTheme) -> Unit,
) {
    SheetBody(Modifier) {
        SheetHeader(title)
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(Redesign.Gap)) {
            listOf(AppTheme.LIGHT, AppTheme.DARK, AppTheme.SYSTEM).forEachIndexed { index, theme ->
                val active = theme == selected
                val ring by animateColorAsState(
                    if (active) BrandOrange else BrandOrange.copy(alpha = 0f), MotionTokens.springSurface(), label = "themeRing",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .tactile { onSelect(theme) }
                        .semantics { this.selected = active }
                        .softSurface(isDark)
                        .border(2.dp, ring, Redesign.CardShape)
                        .padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(124.dp)
                            .clip(Redesign.InnerShape)
                            .border(1.dp, Redesign.track(isDark), Redesign.InnerShape)
                            .drawBehind {
                                if (theme != AppTheme.DARK) miniScreen(LightPalette.Background, Color.White, BrandSand)
                                if (theme == AppTheme.DARK) miniScreen(DarkBackground, Color(0xFF2A2726), Color(0xFF4A4542))
                                if (theme == AppTheme.SYSTEM) {
                                    clipRect(left = size.width / 2) {
                                        this@drawBehind.miniScreen(DarkBackground, Color(0xFF2A2726), Color(0xFF4A4542))
                                    }
                                }
                            },
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        labels[index],
                        color = MaterialTheme.colorScheme.onSurface,
                        fontFamily = SnProFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    ChoiceMark(active, isDark)
                }
            }
        }
    }
}

/** Набросок главной: заголовок, выбранная пилюля и две карточки. */
private fun DrawScope.miniScreen(background: Color, card: Color, line: Color) {
    drawRect(background)
    val pad = size.width * 0.11f
    val inner = size.width - pad * 2
    fun bar(y: Float, w: Float, h: Float, color: Color, x: Float = pad, r: Float = h / 2) =
        drawRoundRect(color, Offset(x, size.height * y), Size(w, h), CornerRadius(r))
    val thin = size.height * 0.05f
    bar(0.10f, inner * 0.6f, thin * 1.3f, line)
    bar(0.22f, inner * 0.34f, thin * 1.7f, BrandOrange)
    bar(0.22f, inner * 0.28f, thin * 1.7f, line, x = pad + inner * 0.4f)
    listOf(0.38f, 0.68f).forEach { y ->
        bar(y, inner, size.height * 0.25f, card, r = pad * 0.7f)
        bar(y + 0.045f, inner * 0.22f, size.height * 0.16f, line, x = pad * 1.5f, r = pad * 0.4f)
        bar(y + 0.07f, inner * 0.48f, thin, line, x = pad * 1.5f + inner * 0.29f)
    }
}

@Composable
internal fun RedesignContactSheet(title: String, subtitle: String, isDark: Boolean, onOpen: (String) -> Unit, modifier: Modifier) {
    SheetBody(modifier) {
        SheetHeader(title, subtitle = subtitle)
        Column(verticalArrangement = Arrangement.spacedBy(Redesign.Gap)) {
            listOf(
                Triple(R.drawable.tg, "Telegram", "t.me/Vetro_chat"),
                Triple(R.drawable.ic_github, "GitHub", "github.com/Phnem/Vetro"),
            ).forEach { (logo, name, address) ->
                SheetRowCard(
                    title = name,
                    summary = address,
                    onClick = { onOpen("https://$address") },
                    leading = {
                        Box(
                            Modifier.size(46.dp).clip(RoundedCornerShape(Redesign.RadiusInner)).background(Redesign.inset(isDark)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                painterResource(logo),
                                contentDescription = null,
                                modifier = Modifier.size(27.dp),
                                colorFilter = if (logo == R.drawable.ic_github) {
                                    ColorFilter.tint(MaterialTheme.colorScheme.onSurface)
                                } else {
                                    null
                                },
                            )
                        }
                    },
                    trailing = { SheetChevron() },
                )
            }
        }
        Spacer(Modifier.width(0.dp))
    }
}
