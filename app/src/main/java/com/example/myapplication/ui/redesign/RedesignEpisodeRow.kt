package com.example.myapplication.ui.redesign

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.models.RatingScale
import com.example.myapplication.ui.shared.loading.BubbleClusterLoader
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.ui.shared.theme.StatusSuccess
import com.example.myapplication.ui.shared.theme.getRatingColor
import com.phnem.vetro.R

/** Форма миниатюры серии; по ней же клипается картинка, которую рисует экран. */
internal val EpisodeThumbRadius = 14.dp

/**
 * Серия в новом дизайне: крупный кадр 16:9, прогресс прямо на нём, справа номер, название и одна
 * строка состояния. Жесты, выделение и кнопка загрузки остаются у вызывающего: сюда приходят
 * готовый [modifier] и слоты [artwork] и [trailing].
 */
@Composable
internal fun RedesignEpisodeRow(
    number: Int,
    title: String?,
    watched: Boolean,
    positionMs: Long,
    durationMs: Long,
    fraction: Float,
    streaming: Boolean,
    rating: Float?,
    selected: Boolean,
    ru: Boolean,
    isDark: Boolean,
    modifier: Modifier,
    artwork: @Composable (Modifier) -> Unit,
    trailing: @Composable () -> Unit,
) {
    val strings = remember(ru) { RedesignStrings(ru) }
    val shape = RoundedCornerShape(20.dp)
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val episode = if (ru) "Серия $number" else "Episode $number"
    val started = positionMs > 0L && !watched
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isDark) Color.White.copy(alpha = 0.055f) else Color.White.copy(alpha = 0.80f))
            .then(if (selected) Modifier.border(2.dp, StatusSuccess, shape) else Modifier)
            .then(modifier)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val thumb = RoundedCornerShape(EpisodeThumbRadius)
        Box(Modifier.size(width = 124.dp, height = 70.dp).clip(thumb)) {
            artwork(Modifier.fillMaxSize())
            if (watched) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)))
            if (started) {
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(28.dp).background(ProgressScrim),
                )
                SoftProgress(
                    fraction = fraction,
                    isDark = true,
                    color = MaterialTheme.colorScheme.primary,
                    height = 4.dp,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp, vertical = 7.dp),
                )
            }
            if (watched) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(20.dp)
                        .background(StatusSuccess, CircleShape)
                        .semantics { contentDescription = if (ru) "Просмотрено" else "Watched" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ph_check), contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                }
            }
            if (streaming) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                    BubbleClusterLoader(modifier = Modifier.size(28.dp), color = Color.White)
                }
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            // Есть своё название — номер уходит в мелкую строку; нет — номер и есть заголовок.
            Text(
                text = title ?: episode,
                color = if (watched) ink.copy(alpha = 0.62f) else ink,
                fontFamily = SnProFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 19.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val state = when {
                watched -> if (ru) "Просмотрено" else "Watched"
                started && durationMs > positionMs -> strings.minutesLeft(((durationMs - positionMs) / 60_000L).coerceAtLeast(1L))
                else -> null
            }
            val line = listOfNotNull(episode.takeIf { title != null }, state).joinToString(" · ")
            if (line.isNotEmpty() || rating != null) {
                Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (rating != null) {
                        Text(
                            text = "★ ${RatingScale.format(rating)}",
                            color = getRatingColor(rating),
                            fontFamily = SnProFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                    }
                    Text(
                        text = line,
                        color = muted,
                        fontFamily = SnProFamily,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        trailing()
    }
}

private val ProgressScrim = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)))
