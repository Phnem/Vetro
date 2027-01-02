package com.example.myapplication.ui.settings

import com.example.myapplication.ui.design.OnBrand
import com.example.myapplication.ui.design.BrandOrangeBright
import com.example.myapplication.ui.design.RoundedCornerShape
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.design.spacedBy
import com.example.myapplication.ui.shared.LocalNewDesign
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Key
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.ai.byok.ByokRoute
import com.example.myapplication.ui.shared.fluidClickable
import com.example.myapplication.ui.shared.theme.IosDesign
import com.example.myapplication.ui.shared.theme.SnProFamily

/**
 * Что показывает карточка: провайдер первого подключения, отрывок его ключа и сколько подключений ещё есть. Нет подключений — [None].
 * Порядок как у [com.example.myapplication.data.ai.byok.ByokConnector.allRoutes]: первым идёт то, на чём работают агент и перевод.
 */
data class AiConnectionSummary(val provider: String?, val model: String?, val more: Int, val maskedKey: String? = null) {
    val connected: Boolean get() = provider != null

    companion object {
        val None = AiConnectionSummary(provider = null, model = null, more = 0)

        fun of(routes: List<ByokRoute>): AiConnectionSummary {
            val first = routes.firstOrNull() ?: return None
            return AiConnectionSummary(
                provider = first.label.trim().ifBlank { first.profileId },
                model = first.model.trim().takeIf { it.isNotEmpty() },
                more = routes.size - 1,
                maskedKey = mask(first.apiKey),
            )
        }

        /** Начало и хвост ключа, чтобы отличить один от другого. Короткие и пустые (локальный сервер) не показываются. */
        fun mask(key: String): String? {
            val value = key.trim()
            return if (value.length < 14) null else value.take(4) + "•••" + value.takeLast(4)
        }
    }
}

class AiCardStrings(private val ru: Boolean) {
    val label get() = text("ИИ-подключение", "AI connection")
    val connect get() = text("Подключить", "Connect")
    val configure get() = text("Настроить ключ", "Manage key")
    val paste get() = text("Из буфера", "Paste key")
    val clipboardEmpty get() = text("В буфере нет ключа", "No key in the clipboard")

    fun active(provider: String) = text("Активен • $provider", "Active • $provider")

    /** Что даёт ключ, пока его нет; кто подключён и каким ключом, когда он есть. */
    fun description(summary: AiConnectionSummary): String {
        val provider = summary.provider
            ?: return text("Свой ключ открывает ИИ-агента, перевод и генерацию субтитров.", "Your own key unlocks the AI agent, subtitle translation and generation.")
        val key = summary.maskedKey?.let { " ($it)" }.orEmpty()
        val more = if (summary.more > 0) text(" Ещё подключений: ${summary.more}.", " ${summary.more} more connected.") else ""
        return text("Подключён $provider$key. Доступны агент, перевод и субтитры.", "$provider$key is connected. Agent, translation and subtitles are on.") + more
    }

    private fun text(ruText: String, enText: String) = if (ru) ruText else enText
}

/**
 * Карточка сверху настроек: значок ключа, «ИИ-подключение» и строка о том, что это даёт. Без ключа — «Подключить» и
 * «Из буфера» (вставить скопированный ключ сразу в мастер), с ключом — плашка провайдера и «Настроить ключ».
 * [summary] == null — подключения ещё читаются.
 */
@Composable
fun AiConnectionCard(
    strings: AiCardStrings,
    summary: AiConnectionSummary?,
    isDark: Boolean,
    onClick: () -> Unit,
    onPasteFromClipboard: () -> Unit,
) {
    val shown = summary ?: AiConnectionSummary.None
    val newDesign = LocalNewDesign.current
    val colors = ByokColors(isDark)
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = Modifier
            .padding(horizontal = IosDesign.ListHorizontalInset)
            .fillMaxWidth()
            .clip(shape)
            .background(colors.glass)
            .border(1.dp, colors.border, shape)
            .padding(16.dp),
        verticalArrangement = spacedBy(14.dp),
    ) {
        Row(horizontalArrangement = spacedBy(12.dp)) {
            ByokIconTile(Icons.Outlined.Key, colors, size = 40.dp, accent = true)
            Column(modifier = Modifier.weight(1f), verticalArrangement = spacedBy(4.dp)) {
                Text(
                    text = strings.label,
                    color = colors.text,
                    fontFamily = SnProFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                )
                Text(
                    text = if (summary == null) "…" else strings.description(shown),
                    color = colors.soft,
                    fontFamily = SnProFamily,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
                // Рядом с заголовком плашка сжимала текст в узкую колонку, поэтому в новом дизайне она под ним.
                if (newDesign) shown.provider?.let { ActiveBadge(strings.active(it), isDark, Modifier.padding(top = 4.dp)) }
            }
            if (!newDesign) shown.provider?.let { ActiveBadge(strings.active(it), isDark, Modifier.widthIn(max = 132.dp)) }
        }
        Row(horizontalArrangement = spacedBy(8.dp)) {
            if (shown.connected) {
                ByokCapsule(
                    text = strings.configure,
                    onClick = onClick,
                    background = colors.quiet,
                    foreground = colors.text,
                    border = colors.borderStrong,
                    modifier = Modifier.weight(1f),
                )
            } else {
                ByokCapsule(
                    text = strings.connect,
                    onClick = onClick,
                    background = ByokCta,
                    foreground = OnBrand,
                    modifier = Modifier.weight(1f),
                )
                ByokCapsule(
                    text = strings.paste,
                    onClick = onPasteFromClipboard,
                    background = colors.quiet,
                    foreground = colors.text,
                    border = colors.borderStrong,
                    icon = Icons.Outlined.ContentPaste,
                    iconTint = BrandOrangeBright,
                    horizontalPadding = 14.dp,
                )
            }
        }
    }
}

@Composable
private fun ActiveBadge(text: String, isDark: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(ByokSuccess.copy(alpha = 0.14f))
            .border(1.dp, ByokSuccess.copy(alpha = 0.3f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = spacedBy(6.dp),
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(ByokSuccess))
        Text(
            text = text,
            color = if (isDark) Color(0xFF6EE798) else Color(0xFF1B7A35),
            fontFamily = SnProFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
