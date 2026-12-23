package com.example.myapplication.ui.details

import androidx.compose.ui.res.painterResource
import com.phnem.vetro.R
import com.example.myapplication.ui.shared.mininotif.MiniNotif
import com.example.myapplication.ui.shared.mininotif.MiniNotifKind
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.myapplication.domain.enrichment.title.NextRelease
import com.example.myapplication.network.enrichment.EnrichmentSource
import com.example.myapplication.domain.enrichment.title.countdownText
import com.example.myapplication.domain.enrichment.title.runCountdown
import com.example.myapplication.domain.enrichment.weblinks.ResolvedWebLink
import com.example.myapplication.network.AppLanguage
import com.example.myapplication.network.enrichment.ArtworkImage
import com.example.myapplication.ui.shared.components.WebLinkChipStack
import com.example.myapplication.network.enrichment.VideoClip
import com.example.myapplication.ui.shared.theme.BrandOrange
import com.example.myapplication.ui.redesign.softSurface
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.SnProFamily
import java.time.Duration
import kotlinx.coroutines.delay

/**
 * Название тайтла: прозрачный логотип, если он есть и загрузился, иначе текст. Пока логотип
 * грузится или если не загрузился — стоит текст, поэтому шапка не прыгает и не пустеет.
 */
@Composable
internal fun DetailsTitle(
    displayTitle: String,
    logo: ArtworkImage?,
    textStyle: TextStyle,
    color: Color,
    /** Подпись тоста «скопировано» (до Android 13 — там система своего не показывает). */
    copiedLabel: String = "Название скопировано",
) {
    var logoReady by remember(logo?.url) { mutableStateOf(false) }
    val logoAlpha by animateFloatAsState(if (logoReady) 1f else 0f, MotionTokens.standard(), label = "detailsLogoAlpha")
    val context = LocalContext.current
    val view = androidx.compose.ui.platform.LocalView.current
    // Удержание названия (и текста, и логотипа) копирует его — чтобы искать тайтл где-то ещё.
    Box(
        Modifier.pointerInput(displayTitle) {
            detectTapGestures(onLongPress = {
                val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                clipboard?.setPrimaryClip(android.content.ClipData.newPlainText(displayTitle, displayTitle))
                com.example.myapplication.utils.performHaptic(view, com.example.myapplication.utils.Haptic.Light)
                if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) {
                    MiniNotif.show(context, copiedLabel, MiniNotifKind.Success)
                }
            })
        },
    ) {
        if (!logoReady) {
            Text(text = displayTitle, style = textStyle, color = color, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        if (logo != null) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(logo.url).crossfade(false).build(),
                contentDescription = displayTitle,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                onSuccess = { logoReady = true },
                onError = { logoReady = false },
                modifier = Modifier
                    .fillMaxWidth(0.82f)
                    .height(LogoHeight)
                    .graphicsLayer { alpha = logoAlpha },
            )
        }
    }
}

/** Подложка блока Details (описание, «где смотреть»): мягкая плашка с тонкой рамкой, как в референсе. */
@Composable
internal fun Modifier.detailsCard(): Modifier {
    if (com.example.myapplication.ui.shared.LocalNewDesign.current) {
        return softSurface(com.example.myapplication.ui.shared.theme.isAppInDarkTheme())
    }
    val onBg = MaterialTheme.colorScheme.onBackground
    val shape = RoundedCornerShape(28.dp)
    return this
        .clip(shape)
        .background(onBg.copy(alpha = CARD_FILL_ALPHA))
        .border(1.dp, onBg.copy(alpha = 0.09f), shape)
}

private const val CARD_FILL_ALPHA = 0.06f

/**
 * Один блок «Следующий эпизод через:» + стопка сайтов, где смотреть. Слева таймер (если есть расписание),
 * справа иконки источников с подписью. Тикает раз в секунду по часам устройства; время вышло — таймер
 * уходит, а источники остаются; нет ни того, ни другого — блока нет. Отрицательных значений нет,
 * [onElapsed] просит перечитать расписание ровно один раз.
 */
@Composable
internal fun WatchPanel(
    release: NextRelease?,
    links: List<ResolvedWebLink>,
    language: AppLanguage,
    ru: Boolean,
    onElapsed: () -> Unit,
) {
    var remaining by remember(release?.at) {
        mutableStateOf(release?.let { Duration.ofMillis(it.at.toEpochMilli() - System.currentTimeMillis()) })
    }
    val elapsed by rememberUpdatedState(onElapsed)
    LaunchedEffect(release?.at) {
        val at = release?.at ?: return@LaunchedEffect
        runCountdown(at, System::currentTimeMillis, { delay(it) }) { remaining = it }
        remaining = null
        elapsed()
    }
    val value = remaining?.let { countdownText(it, ru) }
    val hasLinks = links.isNotEmpty()
    if (value == null && !hasLinks) return

    val onBg = MaterialTheme.colorScheme.onBackground
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    // Кольцо вокруг иконок сливается с плашкой: её цвет — полупрозрачный поверх фона экрана.
    val ring = onBg.copy(alpha = CARD_FILL_ALPHA).compositeOver(MaterialTheme.colorScheme.background)
    val sitesLabel = if (ru) "Где смотреть" else "Where to watch"

    Row(
        modifier = Modifier
            .padding(top = 16.dp)
            .fillMaxWidth()
            .detailsCard()
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (value != null && release != null) {
            // Эфир оригинала вместо трека языка — подписываем, чтобы «через 2 дня» не приняли за озвучку.
            val label = when {
                !release.original -> if (ru) "Следующий эпизод через:" else "Next episode in:"
                release.source == EnrichmentSource.ANILIST -> if (ru) "Следующий эпизод в Японии через:" else "Next episode airs in Japan in:"
                else -> if (ru) "Следующий эпизод в оригинале через:" else "Next episode (original airing) in:"
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(end = if (hasLinks) 12.dp else 0.dp)
                    .semantics(mergeDescendants = true) { contentDescription = "$label $value" },
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(BrandOrange))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = SnProFamily),
                        color = muted,
                    )
                }
                Spacer(Modifier.height(4.dp))
                CountdownValue(remaining = remaining, ru = ru, color = onBg)
            }
        } else {
            // Расписания нет — слева просто название блока, иконки справа.
            Text(
                text = sitesLabel,
                modifier = Modifier.weight(1f).padding(end = 12.dp),
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = SnProFamily, fontWeight = FontWeight.Bold),
                color = onBg,
            )
        }
        if (hasLinks) {
            Column(horizontalAlignment = Alignment.End) {
                WebLinkChipStack(
                    links = links,
                    language = language,
                    chipSize = 34.dp,
                    maxVisible = 4,
                    ringColor = ring,
                )
                if (value != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = sitesLabel,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = SnProFamily),
                        color = muted.copy(alpha = 0.8f),
                    )
                }
            }
        }
    }
}

/**
 * Число таймера в одну строку. Полный вид («13 ч 36 мин 40 сек») берётся, пока он помещается в доступную
 * ширину; иначе строка не переносится, а переходит в компактный («13ч 36м 40с»). Ширина меряется по
 * реальному тексту, поэтому решение верно и для длинных «дн», и для узких экранов, и для крупного шрифта.
 */
@Composable
private fun CountdownValue(remaining: Duration?, ru: Boolean, color: Color) {
    val measurer = rememberTextMeasurer()
    // Цифры одной ширины — строка не дрожит каждую секунду.
    val style = MaterialTheme.typography.titleLarge.copy(
        fontFamily = SnProFamily,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum",
    )
    BoxWithConstraints {
        val full = remaining?.let { countdownText(it, ru) } ?: return@BoxWithConstraints
        val fits = measurer.measure(full, style, maxLines = 1, softWrap = false).size.width <= constraints.maxWidth
        val text = if (fits) full else countdownText(remaining, ru, compact = true) ?: full
        Text(text = text, style = style, color = color, maxLines = 1, softWrap = false)
    }
}

/**
 * Открыть ролик в приложении YouTube. Обычная https-ссылка на многих прошивках уходит в браузер
 * (и тот открывает десктопную версию), поэтому сначала — схема приложения и явный пакет, затем
 * мобильный сайт.
 */
internal fun openYouTubeVideo(context: android.content.Context, videoId: String) {
    val attempts = listOf(
        Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:$videoId")),
        Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=$videoId"))
            .setPackage("com.google.android.youtube"),
        Intent(Intent.ACTION_VIEW, Uri.parse("https://m.youtube.com/watch?v=$videoId")),
    )
    for (intent in attempts) {
        val started = runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(false)
        if (started) return
    }
}

/** Play поверх обложки: есть трейлер — нажатие открывает его в YouTube. */
@Composable
internal fun TrailerPlayButton(trailer: VideoClip, ru: Boolean) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .size(68.dp)
            .clip(CircleShape)
            // Тёмная подложка, а не стекло: арт лежит в слое layerBackdrop, читать его отсюда нельзя.
            .background(Color.Black.copy(alpha = 0.42f))
            .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                openYouTubeVideo(context, trailer.key)
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ph_play_fill),
            contentDescription = if (ru) "Трейлер" else "Trailer",
            tint = Color.White,
            modifier = Modifier.size(28.dp),
        )
    }
}

private val LogoHeight = 64.dp
