package com.example.myapplication.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.media.subtitles.cloud.CloudStatus
import com.example.myapplication.subscription.SubscriptionStrings
import com.example.myapplication.ui.shared.components.IosListGroup
import com.example.myapplication.ui.shared.theme.BrandOrange
import com.example.myapplication.ui.shared.theme.IosDesign
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.ui.shared.theme.SquircleShape
import com.example.myapplication.ui.shared.theme.iosRowHighlight

/**
 * Карточка подписки сверху настроек: «Текущий план», его имя и одна строка о том, что он даёт. На Free справа кнопка «Улучшить»,
 * у Pro и Ultra — значок и «Продлить». Нажатие на любое место карточки ведёт туда же, куда вела прежняя строка: на страницу покупки
 * на сайте. Высота — две строки списка, ширина — вся группа.
 *
 * Покупка живёт на сайте (tools/books-billing), а не в Google Play: приложению нужен лишь статус прав.
 */
@Composable
fun SubscriptionCard(
    strings: SubscriptionStrings,
    status: CloudStatus?,
    tokenFailed: Boolean,
    isDark: Boolean,
    onClick: () -> Unit,
) {
    val entitled = status as? CloudStatus.Entitled
    val shape = remember { SquircleShape(IosDesign.RadiusMd) }
    val secondary = (if (isDark) Color.White else Color.Black).copy(alpha = 0.55f)
    val primary = if (isDark) Color.White else Color.Black
    IosListGroup(
        isDark = isDark,
        rows = listOf({
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 112.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = iosRowHighlight(isDark, shape),
                        onClick = onClick,
                    )
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = strings.cardLabel.uppercase(),
                        color = secondary,
                        fontFamily = SnProFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        letterSpacing = 0.6.sp,
                    )
                    Text(
                        text = strings.planTitle(status),
                        color = primary,
                        fontFamily = SnProFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 28.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = strings.subtitle(status, tokenFailed),
                        color = secondary,
                        fontFamily = SnProFamily,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (entitled == null) {
                    PlanButton(text = strings.upgrade, filled = true)
                } else {
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(SquircleShape(14.dp))
                                .background(BrandOrange.copy(alpha = if (isDark) 0.18f else 0.12f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(com.phnem.vetro.R.drawable.ph_star_fill),
                                contentDescription = null,
                                tint = BrandOrange,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        PlanButton(text = strings.renew, filled = false)
                    }
                }
            }
        }),
    )
}

/** Кнопка-капсула справа: залитая оранжевая («Улучшить») или контурная («Продлить»). Нажатие принимает вся карточка. */
@Composable
private fun PlanButton(text: String, filled: Boolean) {
    Box(
        modifier = Modifier
            .height(36.dp)
            .clip(CircleShape)
            .then(if (filled) Modifier.background(BrandOrange) else Modifier.border(1.dp, BrandOrange, CircleShape))
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = if (filled) Color.White else BrandOrange,
            fontFamily = SnProFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            maxLines = 1,
        )
    }
}
