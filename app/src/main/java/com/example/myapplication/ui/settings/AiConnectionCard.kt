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
import androidx.compose.material3.MaterialTheme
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
import com.example.myapplication.data.ai.byok.ByokRoute
import com.example.myapplication.ui.shared.components.IosListGroup
import com.example.myapplication.ui.shared.theme.BrandOrange
import com.example.myapplication.ui.shared.theme.IosDesign
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.ui.shared.theme.SquircleShape
import com.example.myapplication.ui.shared.theme.iosRowHighlight

/**
 * Что показывает карточка: провайдер первого подключения, его модель и сколько подключений ещё есть. Нет подключений — [None].
 * Порядок как у [com.example.myapplication.data.ai.byok.ByokConnector.allRoutes]: первым идёт то, на чём работают агент и перевод.
 */
data class AiConnectionSummary(val provider: String?, val model: String?, val more: Int) {
    val connected: Boolean get() = provider != null

    companion object {
        val None = AiConnectionSummary(provider = null, model = null, more = 0)

        fun of(routes: List<ByokRoute>): AiConnectionSummary {
            val first = routes.firstOrNull() ?: return None
            return AiConnectionSummary(
                provider = first.label.trim().ifBlank { first.profileId },
                model = first.model.trim().takeIf { it.isNotEmpty() },
                more = routes.size - 1,
            )
        }
    }
}

class AiCardStrings(private val ru: Boolean) {
    val label get() = text("ИИ-подключение", "AI connection")
    val none get() = text("Нет", "None")
    val connect get() = text("Подключить", "Connect")
    val change get() = text("Сменить", "Change")

    /** Одна строка под именем: что это даёт, пока подключения нет; модель и число других подключений, когда оно есть. */
    fun subtitle(summary: AiConnectionSummary): String {
        if (!summary.connected) {
            return text("Свой ключ включает ИИ-агента, перевод и генерацию субтитров", "Your own key powers the AI agent, subtitle translation and generation")
        }
        val model = summary.model?.let { text("Модель $it", "Model $it") } ?: text("Агент и перевод субтитров на вашем ключе", "The agent and subtitle translation run on your key")
        return if (summary.more > 0) model + text(" · ещё ${summary.more}", " · ${summary.more} more") else model
    }

    private fun text(ruText: String, enText: String) = if (ru) ruText else enText
}

/**
 * Карточка сверху настроек: «ИИ-подключение», имя провайдера (или «Нет») и одна строка о том, что это даёт. Справа «Подключить»,
 * пока ключа нет, и «Сменить», когда он есть. Нажатие на любое место карточки открывает мастер AI Connect. Высота — две строки списка,
 * ширина — вся группа. [summary] == null — подключения ещё читаются.
 */
@Composable
fun AiConnectionCard(
    strings: AiCardStrings,
    summary: AiConnectionSummary?,
    isDark: Boolean,
    onClick: () -> Unit,
) {
    val shown = summary ?: AiConnectionSummary.None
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
                        text = strings.label.uppercase(),
                        color = secondary,
                        fontFamily = SnProFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        letterSpacing = 0.6.sp,
                    )
                    Text(
                        text = if (summary == null) "…" else shown.provider ?: strings.none,
                        color = primary,
                        fontFamily = SnProFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 28.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = strings.subtitle(shown),
                        color = secondary,
                        fontFamily = SnProFamily,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!shown.connected) {
                    CardButton(text = strings.connect, filled = true)
                } else {
                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(SquircleShape(14.dp))
                                .background(IosDesign.iconTile(isDark)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(com.phnem.vetro.R.drawable.ic_ai_sparkle),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        CardButton(text = strings.change, filled = false)
                    }
                }
            }
        }),
    )
}

/** Кнопка-капсула справа: залитая оранжевая («Подключить») или контурная («Сменить»). Нажатие принимает вся карточка. */
@Composable
private fun CardButton(text: String, filled: Boolean) {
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
