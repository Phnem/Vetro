package com.example.myapplication.ui.settings

import com.example.myapplication.ui.design.step
import com.example.myapplication.ui.design.DesignSwitch
import com.example.myapplication.ui.design.BrandOrange
import com.example.myapplication.ui.design.BrandOrangeBright
import com.example.myapplication.ui.design.BrandSand
import com.example.myapplication.ui.design.Icon
import com.example.myapplication.ui.design.RoundedCornerShape
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.orNext
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.shared.theme.LightPalette
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.ui.shared.fluidClickable
import com.example.myapplication.ui.shared.theme.SnProFamily

/*
 * Общие детали карточки ИИ-подключения и мастера AI Connect: поверхности, значок в плитке и кнопка-капсула.
 */

/** Поверхности и тексты BYOK в двух темах. */
internal class ByokColors(private val dark: Boolean) {
    private fun ink(alpha: Float) = (if (dark) Color.White else Color.Black).orNext(dark) { ink }.copy(alpha = alpha)

    /** Светлая тема нового дизайна: серые подложки заменяет песочный. */
    private val warm get() = !dark && LightPalette.warm
    private fun sand(alpha: Float) = BrandSand.copy(alpha = alpha)

    /** Карточка настроек поверх тёплого градиента — полупрозрачная. */
    val glass get() = (if (dark) ink(0.055f) else Color.White.copy(alpha = 0.82f)).orNext(dark) { pane }

    /** Карточка и строка внутри шторки. */
    val surface get() = (if (dark) Color(0xFF171717) else Color.White).orNext(dark) { panel }
    val field get() = (if (dark) Color(0xFF252525) else if (LightPalette.warm) sand(0.32f) else Color(0xFFF0F0F0)).orNext(dark) { idle }
    val group get() = (if (warm) sand(0.30f) else ink(0.04f)).orNext(dark) { idle }
    val tile get() = (if (dark) Color.Black.copy(alpha = 0.35f) else if (LightPalette.warm) sand(0.42f) else Color.Black.copy(alpha = 0.05f)).orNext(dark) { idle }
    val border get() = (if (warm) sand(0.55f) else ink(if (dark) 0.09f else 0.07f)).orNext(dark) { hairline }
    val borderStrong get() = (if (warm) sand(0.70f) else ink(if (dark) 0.12f else 0.10f)).orNext(dark) { hairline }
    val quiet get() = (if (warm) sand(0.42f) else ink(if (dark) 0.08f else 0.05f)).orNext(dark) { idle }
    val text get() = (if (dark) Color(0xFFF9F9F9) else Color(0xFF141211)).orNext(dark) { ink }
    val soft get() = (if (dark) Color(0xFFB8B8B8) else Color(0xFF4A4A4A)).orNext(dark) { inkSoft }
    val muted get() = (if (dark) Color(0xFFA7A7A7) else Color(0xFF6B6B6B)).orNext(dark) { inkSoft }
}

/** Фон главной кнопки: брендовый акцент, притемнённый до контраста с белым текстом. */
internal val ByokCta: Color get() = lerp(BrandOrange, Color.Black, 0.2f).orNext(DesignSwitch.dark) { action }

internal val ByokSuccess = Color(0xFF34C759)

/** Ключ из буфера обмена: одна строка разумной длины без пробелов. Прочий текст в поле ключа не подставляется. */
internal fun clipboardKey(raw: CharSequence?): String? =
    raw?.toString()?.trim()?.takeIf { it.length in 8..512 && it.none(Char::isWhitespace) }

/** Значок в скруглённой плитке. [accent] — оранжевая плитка с кантом, иначе нейтральная. */
@Composable
internal fun ByokIconTile(
    icon: ImageVector,
    colors: ByokColors,
    size: Dp = 32.dp,
    accent: Boolean = false,
    tint: Color = if (accent) BrandOrangeBright else colors.soft,
) {
    val shape = RoundedCornerShape(size * 0.29f)
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(if (accent) BrandOrange.copy(alpha = 0.15f) else colors.tile)
            .then(if (accent) Modifier.border(1.dp, BrandOrange.copy(alpha = 0.25f), shape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.54f))
    }
}

/** Кнопка-капсула с нажатием «вдавливанием»: залитая или тихая с кантом [border]. */
@Composable
internal fun ByokCapsule(
    text: String,
    onClick: () -> Unit,
    background: Color,
    foreground: Color,
    modifier: Modifier = Modifier,
    border: Color? = null,
    height: Dp = 44.dp,
    fontSize: TextUnit = 14.sp,
    horizontalPadding: Dp = 16.dp,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    iconTint: Color = foreground,
) {
    Row(
        modifier = modifier
            .fluidClickable(scaleDown = 0.96f, enabled = enabled, onClick = onClick)
            .height(height)
            .clip(CircleShape)
            .background(background)
            .then(if (border != null) Modifier.border(BorderStroke(1.dp, border), CircleShape) else Modifier)
            .padding(horizontal = horizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp.step()))
        }
        Text(
            text = text,
            color = foreground,
            fontFamily = SnProFamily,
            fontWeight = FontWeight.Bold,
            fontSize = fontSize,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
