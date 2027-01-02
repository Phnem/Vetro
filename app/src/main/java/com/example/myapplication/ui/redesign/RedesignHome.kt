package com.example.myapplication.ui.redesign

import com.example.myapplication.ui.design.step
import androidx.compose.foundation.lazy.itemsIndexed
import com.example.myapplication.ui.design.Icon
import com.example.myapplication.ui.design.PaddingValues
import com.example.myapplication.ui.design.RoundedCornerShape
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.orNext
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.design.spacedBy
import com.example.myapplication.ui.design.isNext
import com.example.myapplication.ui.design.nextColors
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.myapplication.data.local.ContentSection
import com.example.myapplication.data.local.allows
import com.example.myapplication.data.models.Anime
import com.example.myapplication.data.models.MediaType
import com.example.myapplication.ui.home.AiringCardInfo
import com.example.myapplication.ui.home.AnimeCardState
import com.example.myapplication.ui.home.CardProgressKind
import com.example.myapplication.ui.home.recommendations.RecommendationsStrings
import com.example.myapplication.ui.home.recommendations.RecommendationsUiState
import com.example.myapplication.ui.home.recommendations.overlineFor
import com.example.myapplication.data.models.UiStrings
import com.example.myapplication.data.models.typeManga
import com.example.myapplication.data.models.typeMoviesPlural
import com.example.myapplication.data.models.typeSeriesPlural
import com.example.myapplication.ui.shared.theme.IosScroll
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.phnem.vetro.R
import java.io.File

/**
 * Шапка главной: название, сводка коллекции одной строкой и пилюли типов с числом тайтлов.
 * Кнопки шапки (колокольчик, сортировка) рисует HomeScreen поверх, под них оставлено место справа.
 */
@Composable
internal fun RedesignHomeHeader(
    strings: UiStrings,
    ru: Boolean,
    counts: Map<MediaType, Int>,
    airingCount: Int,
    sections: Set<ContentSection>,
    selected: MediaType?,
    onSelect: (MediaType?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = isAppInDarkTheme()
    val local = remember(ru) { RedesignStrings(ru) }
    val total = counts.values.sum()
    val ambient = remember(isDark, nextColors) { Redesign.ambient(isDark) }
    Column(
        modifier
            .fillMaxWidth()
            .drawBehind { drawRect(ambient) }
            .statusBarsPadding()
            .padding(top = 20.dp),
    ) {
        Column(Modifier.padding(horizontal = 24.dp).revealOnce(0)) {
            Text(
                text = "Collection",
                color = MaterialTheme.colorScheme.onBackground,
                fontFamily = SnProFamily,
                fontWeight = FontWeight.Black,
                fontSize = 34.sp,
                lineHeight = 44.sp,
                letterSpacing = (-0.6).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = HeaderActionsWidth),
            )
            Text(
                text = local.collectionStatus(total, airingCount),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = SnProFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 16.sp,
                lineHeight = 21.sp,
            )
        }
        val options = remember(strings, ru, sections, counts, selected) {
            listOf(
                TypePill(null, local.all, total),
                TypePill(MediaType.ANIME, strings.typeAnime, counts[MediaType.ANIME] ?: 0),
                TypePill(MediaType.MANGA, strings.typeManga, counts[MediaType.MANGA] ?: 0),
                TypePill(MediaType.MOVIE, strings.typeMoviesPlural, counts[MediaType.MOVIE] ?: 0),
                TypePill(MediaType.SERIES, strings.typeSeriesPlural, counts[MediaType.SERIES] ?: 0),
                TypePill(MediaType.GAME, local.games, counts[MediaType.GAME] ?: 0),
            ).filter { it.type == null || it.type == selected || (sections.allows(it.type) && it.count > 0) }
        }
        // Один тип в коллекции — выбирать не из чего.
        if (options.size > 2 || selected != null) {
            CountPillRow(options, selected, isDark, onSelect, Modifier.padding(top = 16.dp).revealOnce(1))
        }
        Spacer(Modifier.height(4.dp.step()))
    }
}

/** Место под колокольчик и сортировку в правом верхнем углу шапки. */
private val HeaderActionsWidth = 88.dp

private data class TypePill(val type: MediaType?, val label: String, val count: Int)

@Composable
private fun CountPillRow(
    options: List<TypePill>,
    selected: MediaType?,
    isDark: Boolean,
    onSelect: (MediaType?) -> Unit,
    modifier: Modifier,
) {
    val scroll = rememberScrollState()
    Row(
        modifier
            .fillMaxWidth()
            .nestedScroll(rememberRowSwipeGuard(scroll))
            .horizontalScroll(scroll)
            .padding(horizontal = Redesign.ScreenInset)
            .selectableGroup(),
        horizontalArrangement = spacedBy(8.dp),
    ) {
        options.forEach { option ->
            val active = option.type == selected
            val fill by animateColorAsState(
                targetValue = when {
                    active -> (if (isDark) Color.White else Color.Black).orNext(isDark) { this.active }
                    else -> Redesign.inset(isDark)
                },
                animationSpec = MotionTokens.tweenFast(),
                label = "typePillFill",
            )
            val content by animateColorAsState(
                targetValue = when {
                    active -> (if (isDark) Color.Black else Color.White).orNext(isDark) { ink }
                    else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f).orNext(isDark) { inkSoft }
                },
                animationSpec = MotionTokens.tweenFast(),
                label = "typePillContent",
            )
            Row(
                modifier = Modifier
                    .heightIn(min = Redesign.PillHeight)
                    // Повторный тап по выбранному типу возвращает всю коллекцию.
                    .tactile(pressedScale = 0.94f) { onSelect(if (active) null else option.type) }
                    .semantics { this.selected = active }
                    .clip(CircleShape)
                    .background(fill)
                    .padding(horizontal = 15.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = option.label,
                    color = content,
                    fontFamily = SnProFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    maxLines = 1,
                )
                Text(
                    text = option.count.toString(),
                    color = content.copy(alpha = content.alpha * 0.55f).orNext(isDark) { inkSoft },
                    fontFamily = SnProFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
    }
}

/** Сколько тайтлов помещается в ленту «Продолжить». */
internal const val CONTINUE_LIMIT = 10

/** Начатый тайтл и личный прогресс в нём (карточка списка может показывать выход сезона, а не просмотр). */
@Immutable
internal data class ContinueEntry(val anime: Anime, val progress: AiringCardInfo)

/**
 * Лента «Продолжить»: начатое, но не досмотренное. Переход в Details с неё обычный, без морфа:
 * ключ shared-element занят карточкой того же тайтла в списке, второй узел с ним недопустим.
 */
@Composable
internal fun ContinueStrip(
    items: List<ContinueEntry>,
    ru: Boolean,
    cardState: @Composable (Anime) -> AnimeCardState,
    onOpen: (Anime) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = isAppInDarkTheme()
    val strings = remember(ru) { RedesignStrings(ru) }
    val state = rememberLazyListState()
    Column(modifier.fillMaxWidth().padding(top = 6.dp)) {
        SoftSectionTitle(strings.continueTitle, Modifier.padding(horizontal = 20.dp), count = items.size)
        Spacer(Modifier.height(12.dp.step()))
        LazyRow(
            state = state,
            flingBehavior = IosScroll.flingBehavior(),
            contentPadding = PaddingValues(horizontal = Redesign.ScreenInset),
            horizontalArrangement = spacedBy(Redesign.Gap),
            modifier = Modifier
                .fillMaxWidth()
                .nestedScroll(rememberRowSwipeGuard { state.canScrollForward || state.canScrollBackward })
                .testTag("redesign_continue_strip"),
        ) {
            itemsIndexed(items, key = { _, it -> it.anime.id }, contentType = { _, _ -> "continue" }) { index, entry ->
                ContinueCard(cardState(entry.anime), entry.progress, strings, isDark, index == 0, Modifier.animateItem()) { onOpen(entry.anime) }
            }
        }
    }
}

@Composable
private fun ContinueCard(
    state: AnimeCardState,
    progress: AiringCardInfo,
    strings: RedesignStrings,
    isDark: Boolean,
    /** Последнее начатое: его кнопка — главное действие главной, единственное место цвета Main 100 на экране. */
    lead: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val total = progress.shownTotal()
    val label = strings.progress(
        progress.seasonNumber, progress.airedEpisodes, total, progress.kind == CardProgressKind.READING,
    )
    Column(
        modifier
            .width(224.dp)
            .tactile(onClick = onClick)
            .softSurface(isDark)
            .padding(Redesign.CardPadding),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(116.dp)
                .clip(Redesign.InnerShape)
                .background(Redesign.inset(isDark)),
        ) {
            state.imagePath?.let { path ->
                val context = LocalContext.current
                AsyncImage(
                    model = remember(path) { ImageRequest.Builder(context).data(File(path)).crossfade(true).build() },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = androidx.compose.ui.BiasAlignment(0f, -0.35f),
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .size(if (isNext) 40.dp else 34.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f).orNext(isDark) { if (lead) action else Color.Black.copy(alpha = 0.55f) }),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(
                        if (state.mediaType == MediaType.MANGA) R.drawable.ph_book_open else R.drawable.ph_play_fill,
                    ),
                    contentDescription = null,
                    tint = Color.White.orNext(isDark) { if (lead) onAction else Color.White },
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Text(
            text = state.title,
            color = MaterialTheme.colorScheme.onSurface,
            fontFamily = SnProFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp),
        )
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontFamily = SnProFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        if (total != null) {
            SoftProgress(
                fraction = progress.airedEpisodes.toFloat() / total,
                isDark = isDark,
                color = MaterialTheme.colorScheme.primary,
                height = 4.dp,
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
            )
        }
    }
}

/** Рекомендации: мягкая карточка со стопкой обложек вместо чёрного баннера. */
@Composable
internal fun RedesignDiscoveryCard(
    state: RecommendationsUiState.Ready,
    strings: RecommendationsStrings,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = isAppInDarkTheme()
    val covers = state.items.take(3)
    val subtitle = remember(state, strings) { overlineFor(state, strings).lowercase().replaceFirstChar { it.uppercase() } }
    Row(
        modifier
            .fillMaxWidth()
            .tactile(pressedScale = 0.975f, onClick = onClick)
            .softSurface(isDark)
            .heightIn(min = 96.dp)
            .padding(start = 18.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = strings.title,
                color = MaterialTheme.colorScheme.onSurface,
                fontFamily = SnProFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                lineHeight = 22.sp,
            )
            Text(
                text = subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = SnProFamily,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
        CoverFan(covers.map { it.coverUrl }, isDark)
    }
}

/** Веер из трёх обложек: первая сверху и прямо, задние повёрнуты и сдвинуты. */
@Composable
private fun CoverFan(urls: List<String?>, isDark: Boolean) {
    val step: Dp = 22.dp
    val shape = RoundedCornerShape(10.dp)
    val context = LocalContext.current
    Box(Modifier.size(width = 48.dp + step * 2, height = 72.dp)) {
        urls.indices.reversed().forEach { i ->
            AsyncImage(
                model = remember(urls[i]) { ImageRequest.Builder(context).data(urls[i]).crossfade(true).build() },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = step * i)
                    .graphicsLayer {
                        rotationZ = i * 7f
                        val scale = 1f - i * 0.08f
                        scaleX = scale
                        scaleY = scale
                    }
                    .size(width = 48.dp, height = 70.dp)
                    .clip(shape)
                    .background(if (isDark) Color(0xFF2B2927) else Color(0xFFE4E4E4)),
            )
        }
    }
}
