package com.example.myapplication.ui.home.stats

import com.example.myapplication.ui.design.step
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.design.spacedBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.rounded.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.models.Anime
import com.example.myapplication.data.models.UiStrings
import com.example.myapplication.data.repository.GenreRepository
import com.example.myapplication.domain.stats.StatsCardExplanationState
import com.example.myapplication.domain.stats.StatsCardKind
import com.example.myapplication.domain.stats.StatsInsightsStrings
import com.example.myapplication.domain.stats.buildBarChartData
import com.example.myapplication.domain.stats.buildDonutChartData
import com.example.myapplication.domain.stats.statsInsightsStrings
import com.example.myapplication.network.AppLanguage
import org.koin.compose.koinInject
import java.util.Locale
import kotlin.math.roundToInt

// ==========================================
// StatsCardsColumn — три основные карточки статистики: оценки по жанрам (столбцы), частые жанры
// (кольцо) и обзор коллекции (плитки). Тап по элементу показывает пояснение, тап по карточке
// переворачивает её: на обороте описание, расшифровка подписей и комментарий ИИ.
// ==========================================

@Composable
fun StatsCardsColumn(
    animeList: List<Anime>,
    strings: UiStrings,
    appLanguage: AppLanguage,
    explanations: Map<StatsCardKind, StatsCardExplanationState>,
    footerPhrase: String,
    modifier: Modifier = Modifier,
) {
    val insightStrings = remember(appLanguage) { statsInsightsStrings(appLanguage) }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = spacedBy(12.dp)) {
        StatsCardKind.entries.forEach { kind ->
            val comment: @Composable () -> Unit = {
                StatsAiComment(
                    state = explanations[kind] ?: StatsCardExplanationState.Loading,
                    strings = strings,
                    footerPhrase = if (kind == StatsCardKind.OVERVIEW) footerPhrase else "",
                )
            }
            when (kind) {
                StatsCardKind.RATING_BY_GENRE ->
                    RatingByGenreCard(animeList, strings, insightStrings, appLanguage, comment)
                StatsCardKind.GENRE_FREQUENCY ->
                    GenreFrequencyCard(animeList, strings, insightStrings, appLanguage, comment)
                StatsCardKind.OVERVIEW -> OverviewCard(animeList, strings, insightStrings, comment)
            }
        }
    }
}

@Composable
private fun RatingByGenreCard(
    animeList: List<Anime>,
    strings: UiStrings,
    insightStrings: StatsInsightsStrings,
    appLanguage: AppLanguage,
    comment: @Composable () -> Unit,
) {
    val genreRepository: GenreRepository = koinInject()
    val entries = remember(animeList) { buildBarChartData(animeList) }
    val names = entries.map { genreRepository.getLabel(it.tagId, appLanguage) }
    val labels = abbreviateGenres(names)
    // Чёрным выделяется только нажатый элемент, повторное нажатие снимает выбор.
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    StatsFlipTile(
        backTitle = strings.statsCardRatingTitle,
        description = insightStrings.ratingDesc,
        legend = labels.zip(names),
        comment = { comment() },
    ) {
        StatsCardHeader(strings.statsCardRatingTitle)
        Spacer(Modifier.height(46.dp.step()))
        if (entries.isEmpty()) {
            NoChartData(strings)
        } else {
            StatsColumns(
                items = entries.mapIndexed { i, entry ->
                    StatsColumnItem(
                        label = labels[i],
                        fraction = (entry.averageRating / 10.0).toFloat(),
                        tip = "${names[i]} · ${oneDecimal(entry.averageRating)}",
                    )
                },
                selected = selected,
                onToggle = { selected = if (selected == it) null else it },
            )
        }
    }
}

@Composable
private fun GenreFrequencyCard(
    animeList: List<Anime>,
    strings: UiStrings,
    insightStrings: StatsInsightsStrings,
    appLanguage: AppLanguage,
    comment: @Composable () -> Unit,
) {
    val genreRepository: GenreRepository = koinInject()
    val data = remember(animeList) { buildDonutChartData(animeList) }
    val slices = data?.slices.orEmpty()
    val names = slices.map { genreRepository.getLabel(it.tagId, appLanguage) }
    val labels = abbreviateGenres(names)
    var selected by rememberSaveable { mutableStateOf<Int?>(null) }
    StatsFlipTile(
        backTitle = strings.statsCardFrequencyTitle,
        description = insightStrings.frequencyDesc,
        legend = labels.zip(names),
        comment = { comment() },
    ) {
        StatsCardHeader(strings.statsCardFrequencyTitle)
        Spacer(Modifier.height(44.dp.step()))
        if (data == null) {
            NoChartData(strings)
        } else {
            StatsRing(
                items = slices.mapIndexed { i, slice ->
                    val detail = insightStrings.donutLegendDetail(
                        slice.count,
                        data.totalTitles,
                        (slice.collectionShare * 100f).roundToInt(),
                    )
                    StatsRingItem(label = labels[i], share = slice.share, tip = "${names[i]} · $detail")
                },
                selected = selected,
                onToggle = { selected = if (selected == it) null else it },
                centerValue = data.totalTitles.toString(),
                centerCaption = insightStrings.donutCenterCaption,
            )
        }
    }
}

/** За какой срок считать обзор: по дате добавления тайтла. */
private enum class OverviewPeriod(val days: Int?) {
    ALL(null),
    YEAR(365),
    MONTH(30),
}

@Composable
private fun OverviewCard(
    animeList: List<Anime>,
    strings: UiStrings,
    insightStrings: StatsInsightsStrings,
    comment: @Composable () -> Unit,
) {
    var period by rememberSaveable { mutableStateOf(OverviewPeriod.ALL) }
    val titles = remember(animeList, period) {
        val days = period.days
        if (days == null) {
            animeList
        } else {
            val since = System.currentTimeMillis() - days * 86_400_000L
            animeList.filter { it.dateAdded >= since }
        }
    }
    // Проход по всей коллекции — один раз на её изменение, а не на каждую рекомпозицию карточки.
    val rating = remember(titles) {
        oneDecimal(if (titles.isNotEmpty()) titles.map { it.rating.toDouble() }.average() else 0.0)
    }
    val episodes = remember(titles) { titles.sumOf { it.episodes } }
    val favorites = remember(titles) { titles.count { it.isFavorite } }

    var selected by rememberSaveable { mutableStateOf<Int?>(null) }

    StatsFlipTile(
        backTitle = strings.statsCardOverviewTitle,
        description = insightStrings.overviewDesc,
        comment = { comment() },
    ) {
        StatsCardHeader(strings.statsCardOverviewTitle) {
            StatsPeriodPill(
                options = OverviewPeriod.entries,
                selected = period,
                label = {
                    when (it) {
                        OverviewPeriod.ALL -> insightStrings.periodAll
                        OverviewPeriod.YEAR -> insightStrings.periodYear
                        OverviewPeriod.MONTH -> insightStrings.periodMonth
                    }
                },
                onSelect = { period = it },
            )
        }
        Spacer(Modifier.height(16.dp))
        StatsRows(
            rows = listOf(
                StatsRow(strings.statsTotal, titles.size.toString(), insightStrings.totalHint, Icons.Default.Visibility),
                StatsRow(strings.avgRating, rating, insightStrings.ratingHint, Icons.Rounded.Star),
                StatsRow(strings.episodesWatched, episodes.toString(), insightStrings.episodesHint, Icons.Default.Layers),
                StatsRow(strings.favorites, favorites.toString(), insightStrings.favoritesHint, Icons.Default.Favorite),
            ),
            selected = selected,
            onTap = { selected = if (selected == it) null else it },
        )
    }
}

private fun oneDecimal(value: Double): String = String.format(Locale.getDefault(), "%.1f", value)

@Composable
private fun NoChartData(strings: UiStrings) {
    Box(modifier = Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
        Text(
            text = strings.statsNoGenreData,
            style = statsText(13.sp, color = StatsColors.OnCardMuted),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(16.dp),
        )
    }
}
