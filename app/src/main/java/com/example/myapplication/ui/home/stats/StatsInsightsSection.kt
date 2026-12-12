package com.example.myapplication.ui.home.stats

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.data.models.Anime
import com.example.myapplication.data.repository.GenreRepository
import com.example.myapplication.domain.stats.ActivityEvent
import com.example.myapplication.domain.stats.ActivityFilter
import com.example.myapplication.domain.stats.CollectionInsights
import com.example.myapplication.domain.stats.CollectionInsightsLoader
import com.example.myapplication.domain.stats.GenreQuality
import com.example.myapplication.domain.stats.HeatmapCell
import com.example.myapplication.domain.stats.InsightsData
import com.example.myapplication.domain.stats.ProfileShift
import com.example.myapplication.domain.stats.ReturnsSummary
import com.example.myapplication.domain.stats.StatsInsightsStrings
import com.example.myapplication.domain.stats.statsInsightsStrings
import com.example.myapplication.media.intelligence.SourceIntelligence
import com.example.myapplication.media.intelligence.SourceStanding
import com.example.myapplication.network.AppLanguage
import com.example.myapplication.ui.shared.components.RollingNumberText
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.OverlayThemeTokens
import com.example.myapplication.utils.runSuspendCatching
import org.koin.compose.koinInject
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

// ==========================================
// StatsInsightsSection — блок под основными карточками статистики: активность по дням,
// по месяцам, возвраты, досмотр по жанрам, профиль последних 90 дней и источники.
// Выбор внутри карточек хранится здесь, чтобы переживать переворот.
// ==========================================

@Composable
fun StatsInsightsSection(
    animeList: List<Anime>,
    appLanguage: AppLanguage,
    modifier: Modifier = Modifier,
) {
    if (animeList.isEmpty()) return
    val loader: CollectionInsightsLoader = koinInject()
    val genreRepository: GenreRepository = koinInject()
    val strings = remember(appLanguage) { statsInsightsStrings(appLanguage) }
    val locale = remember(appLanguage) {
        if (appLanguage == AppLanguage.RU) Locale.forLanguageTag("ru") else Locale.ENGLISH
    }
    val data: InsightsData? by produceState<InsightsData?>(initialValue = null, animeList) {
        value = runSuspendCatching { loader.load(animeList) }.getOrNull()
    }
    val insights = data ?: return
    fun genreName(tagId: String) = genreRepository.getLabel(tagId, appLanguage)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = strings.sectionTitle,
            style = OverlayThemeTokens.SectionLabel,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = OverlayThemeTokens.LabelMutedAlpha),
        )
        ActivityCard(insights.events, strings, locale)
        MonthlyCard(insights.events, strings, locale)
        ReturnsCard(insights.returns, strings)
        GenreQualityCard(insights.genreQuality, strings, ::genreName)
        ProfileCard(insights.profile, strings, ::genreName)
        SourceStandingsCard(strings, appLanguage)
    }
}

@Composable
private fun MutedText(text: String) {
    Text(text = text, style = statsText(12.sp, color = StatsColors.OnCardMuted).copy(lineHeight = 17.sp))
}

private fun percent(share: Float): String = "${(share * 100f).roundToInt()}%"

private fun oneDecimal(value: Double): String = String.format(Locale.getDefault(), "%.1f", value)

// --- Активность по дням ---------------------------------------------------------------------

@Composable
private fun ActivityCard(events: List<ActivityEvent>, strings: StatsInsightsStrings, locale: Locale) {
    var filter by rememberSaveable { mutableStateOf(ActivityFilter.ALL) }
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }
    val heatmap = remember(events, filter) { CollectionInsights.heatmap(events, filter, today, zone) }
    // Самый активный день выделен сразу.
    var selected by rememberSaveable(filter) { mutableStateOf(heatmap.bestDay?.date) }
    val shortDate = remember(locale) { DateTimeFormatter.ofPattern("d MMM", locale) }

    StatsFlipTile(backTitle = strings.activityTitle, description = strings.activityDesc) {
        StatsCardHeader(strings.activityTitle)
        Spacer(Modifier.height(12.dp))
        FilterChips(filter, strings) { filter = it }
        Spacer(Modifier.height(14.dp))
        if (heatmap.isEmpty) {
            MutedText(strings.activityEmpty)
        } else {
            val cell: HeatmapCell? = heatmap.weeks.firstNotNullOfOrNull { week ->
                week.firstOrNull { it.date == selected }
            }
            StatsHeatmap(
                heatmap = heatmap,
                selected = cell,
                onToggle = { selected = if (selected == it.date) null else it.date },
                tip = { "${it.date.format(shortDate)} · ${it.units}" },
            )
            Spacer(Modifier.height(10.dp))
            HeatmapScale(strings)
            Spacer(Modifier.height(8.dp))
            val summary = buildList {
                add(strings.activeDays(heatmap.activeDays))
                heatmap.bestDay?.let { add(strings.bestDay(it.date.format(shortDate), it.units)) }
                heatmap.peakWeekday?.let {
                    add(strings.peakWeekday(it.getDisplayName(TextStyle.FULL_STANDALONE, locale)))
                }
            }
            MutedText(summary.joinToString(" · "))
        }
    }
}

@Composable
private fun FilterChips(selected: ActivityFilter, strings: StatsInsightsStrings, onSelect: (ActivityFilter) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ActivityFilter.entries.forEach { f ->
            val label = when (f) {
                ActivityFilter.ALL -> strings.filterAll
                ActivityFilter.WATCH -> strings.filterWatch
                ActivityFilter.READ -> strings.filterRead
                ActivityFilter.LISTEN -> strings.filterListen
            }
            val active = f == selected
            val background by animateColorAsState(
                targetValue = if (active) StatsColors.Ink else StatsColors.Chip,
                animationSpec = MotionTokens.easeEnter(),
                label = "statsFilter",
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(background)
                    .statsTap { onSelect(f) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    style = statsText(
                        12.sp,
                        FontWeight.SemiBold,
                        if (active) StatsColors.OnCard else StatsColors.InkOnLight,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun HeatmapScale(strings: StatsInsightsStrings) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(strings.legendLess, style = statsText(10.sp, color = StatsColors.OnCardMuted))
        for (level in 0..4) {
            Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(heatColor(level)))
        }
        Text(strings.legendMore, style = statsText(10.sp, color = StatsColors.OnCardMuted))
    }
}

// --- По месяцам -----------------------------------------------------------------------------

private enum class MonthlyPeriod { HALF_YEAR, YEAR, ALL }

@Composable
private fun MonthlyCard(events: List<ActivityEvent>, strings: StatsInsightsStrings, locale: Locale) {
    var period by rememberSaveable { mutableStateOf(MonthlyPeriod.YEAR) }
    val zone = remember { ZoneId.systemDefault() }
    val today = remember { LocalDate.now(zone) }
    val months = remember(events, period) {
        val count = when (period) {
            MonthlyPeriod.HALF_YEAR -> 6
            MonthlyPeriod.YEAR -> 12
            MonthlyPeriod.ALL -> {
                val first = events.minOfOrNull { it.atMs }
                if (first == null) {
                    12
                } else {
                    val from = YearMonth.from(Instant.ofEpochMilli(first).atZone(zone))
                    (ChronoUnit.MONTHS.between(from, YearMonth.from(today)).toInt() + 1).coerceIn(6, 120)
                }
            }
        }
        CollectionInsights.monthly(events, ActivityFilter.ALL, today, zone, monthCount = count)
    }
    val peak = months.indices.maxByOrNull { months[it].units }?.takeIf { months[it].units > 0 }
    // Пиковый месяц выделен сразу.
    var selected by rememberSaveable(period) { mutableStateOf(peak) }

    StatsFlipTile(backTitle = strings.monthlyTitle, description = strings.monthlyDesc) {
        StatsCardHeader(strings.monthlyTitle) {
            StatsPeriodPill(
                options = MonthlyPeriod.entries,
                selected = period,
                label = {
                    when (it) {
                        MonthlyPeriod.HALF_YEAR -> strings.periodHalfYear
                        MonthlyPeriod.YEAR -> strings.periodYear
                        MonthlyPeriod.ALL -> strings.periodAll
                    }
                },
                onSelect = { period = it },
            )
        }
        Spacer(Modifier.height(34.dp))
        if (peak == null) {
            MutedText(strings.monthlyEmpty)
        } else {
            fun monthName(month: YearMonth) = month.month.getDisplayName(TextStyle.FULL_STANDALONE, locale)
            StatsMonthLine(
                buckets = months,
                locale = locale,
                selected = selected,
                onToggle = { selected = if (selected == it) null else it },
                tip = {
                    if (it == months[peak]) strings.peakTip(it.units) else "${monthName(it.month)} · ${it.units}"
                },
            )
            Spacer(Modifier.height(8.dp))
            val peakMonth = months[peak].month
            val name = if (months.size > 12) "${monthName(peakMonth)} ${peakMonth.year}" else monthName(peakMonth)
            MutedText(strings.monthlyBest(name, months[peak].units))
        }
    }
}

// --- Возвраты -------------------------------------------------------------------------------

private class ReturnTile(val value: Int, val label: String, val detail: String, val hint: String)

private val ReturnTileHeight = 112.dp

@Composable
private fun ReturnsCard(returns: ReturnsSummary, strings: StatsInsightsStrings) {
    val tiles = listOf(
        ReturnTile(
            returns.rewatchTitles,
            strings.rewatch,
            strings.unitEpisodes(returns.rewatchEpisodes),
            strings.rewatchHint(returns.rewatchTitles, returns.rewatchEpisodes),
        ),
        ReturnTile(
            returns.rereadTitles,
            strings.reread,
            strings.unitChapters(returns.rereadChapters),
            strings.rereadHint(returns.rereadTitles, returns.rereadChapters),
        ),
        ReturnTile(
            returns.relistenBooks,
            strings.relisten,
            strings.unitBooks(returns.relistenBooks),
            strings.relistenHint(returns.relistenBooks),
        ),
    )
    // Самый частый вид возврата выделен сразу; пояснение — после нажатия.
    var selected by rememberSaveable { mutableStateOf(tiles.indices.maxBy { tiles[it].value }) }
    var hinted by rememberSaveable { mutableStateOf(false) }

    StatsFlipTile(backTitle = strings.returnsTitle, description = strings.returnsDesc) {
        StatsCardHeader(strings.returnsTitle)
        Spacer(Modifier.height(16.dp))
        val reveal = LocalStatsReveal.current
        val density = LocalDensity.current
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val gap = 8.dp
            val width = (maxWidth - gap * (tiles.size - 1)) / tiles.size
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                tiles.forEachIndexed { i, tile ->
                    val active = i == selected
                    val background by animateColorAsState(
                        targetValue = if (active) StatsColors.Ink else StatsColors.Tile,
                        animationSpec = MotionTokens.easeEnter(),
                        label = "statsReturn",
                    )
                    val content = if (active) StatsColors.OnCard else StatsColors.InkOnLight
                    Column(
                        modifier = Modifier
                            .statsRevealFade { (reveal() * 1.5f - i * 0.2f).coerceIn(0f, 1f) }
                            .weight(1f)
                            .height(ReturnTileHeight)
                            .clip(RoundedCornerShape(20.dp))
                            .background(background)
                            .statsTap {
                                hinted = !(hinted && selected == i)
                                selected = i
                            }
                            .padding(horizontal = 4.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        RollingNumberText(
                            text = tile.value.toString(),
                            style = statsText(28.sp, FontWeight.Bold, content),
                            color = content,
                            maxLines = 1,
                        )
                        Text(
                            text = tile.label,
                            style = statsText(11.sp, FontWeight.SemiBold, content),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = tile.detail,
                            style = statsText(11.sp, color = content.copy(alpha = 0.75f)),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                    }
                }
            }
            val tip = tiles.getOrNull(selected)?.takeIf { hinted }?.let {
                with(density) {
                    StatsTip(it.hint, Offset(((width + gap) * selected + width / 2).toPx(), 6.dp.toPx()))
                }
            }
            StatsTooltipLayer(tip)
        }
        Spacer(Modifier.height(10.dp))
        MutedText(strings.returnsCaption)
    }
}

// --- Жанры: досмотр / бросание / возвраты ---------------------------------------------------

@Composable
private fun GenreQualityCard(
    genres: List<GenreQuality>,
    strings: StatsInsightsStrings,
    genreName: (String) -> String,
) {
    val names = genres.map { genreName(it.tagId) }
    val labels = abbreviateGenres(names)
    var selected by rememberSaveable {
        mutableStateOf(genres.indices.maxByOrNull { genres[it].completionRate })
    }
    StatsFlipTile(
        backTitle = strings.genreQualityTitle,
        description = strings.genreQualityDesc,
        legend = labels.zip(names),
    ) {
        StatsCardHeader(strings.genreQualityTitle)
        if (genres.isEmpty()) {
            Spacer(Modifier.height(12.dp))
            MutedText(strings.genreQualityEmpty)
        } else {
            Spacer(Modifier.height(60.dp))
            StatsColumns(
                items = genres.mapIndexed { i, g ->
                    StatsColumnItem(
                        label = labels[i],
                        fraction = g.completionRate,
                        tip = strings.genreTip(names[i], percent(g.completionRate), percent(g.dropRate), g.returned),
                    )
                },
                selected = selected,
                onToggle = { selected = if (selected == it) null else it },
            )
            Spacer(Modifier.height(10.dp))
            MutedText(strings.genreQualityNote)
        }
    }
}

// --- Профиль: последние 90 дней против всей коллекции ---------------------------------------

@Composable
private fun ProfileCard(profile: ProfileShift, strings: StatsInsightsStrings, genreName: (String) -> String) {
    val genres = if (profile.hasRecent) profile.genres else emptyList()
    val names = genres.map { genreName(it.tagId) }
    val labels = abbreviateGenres(names)
    var selected by rememberSaveable {
        mutableStateOf(genres.indices.maxByOrNull { genres[it].recentShare })
    }
    // Доли малы, поэтому шкала растянута до самой большой из них.
    val scale = genres.maxOfOrNull { maxOf(it.recentShare, it.overallShare) }?.coerceAtLeast(0.01f) ?: 1f

    StatsFlipTile(
        backTitle = strings.profileTitle,
        description = strings.profileDesc,
        legend = labels.zip(names),
    ) {
        StatsCardHeader(strings.profileTitle)
        if (genres.isEmpty()) {
            Spacer(Modifier.height(12.dp))
            MutedText(strings.profileNotEnough)
        } else {
            Spacer(Modifier.height(56.dp))
            StatsColumns(
                items = genres.mapIndexed { i, g ->
                    StatsColumnItem(
                        label = labels[i],
                        fraction = g.recentShare / scale,
                        marker = g.overallShare / scale,
                        tip = strings.profileTip(names[i], percent(g.recentShare), percent(g.overallShare)),
                    )
                },
                selected = selected,
                onToggle = { selected = if (selected == it) null else it },
            )
            Spacer(Modifier.height(10.dp))
            MutedText(strings.profileNote)
            MutedText(strings.profileSummary(profile.recentTitles, profile.totalTitles))
            val recent = profile.recentAvgRating
            val overall = profile.overallAvgRating
            if (recent != null && overall != null) {
                MutedText(strings.profileRating(oneDecimal(recent.toDouble()), oneDecimal(overall.toDouble())))
            }
        }
    }
}

// --- Source Intelligence: как источники ведут себя именно на этом устройстве -------------------

@Composable
private fun SourceStandingsCard(strings: StatsInsightsStrings, appLanguage: AppLanguage) {
    val intelligence: SourceIntelligence = koinInject()
    val standings: List<SourceStanding> by produceState(emptyList<SourceStanding>(), appLanguage) {
        value = runSuspendCatching { intelligence.leaderboard() }.getOrDefault(emptyList())
            .filter { it.language == appLanguage && it.stats.evidence > 0 }
    }
    var selected by rememberSaveable { mutableStateOf(0) }
    var hinted by rememberSaveable { mutableStateOf(false) }

    StatsFlipTile(backTitle = strings.sourcesTitle, description = strings.sourcesDesc) {
        StatsCardHeader(strings.sourcesTitle)
        Spacer(Modifier.height(16.dp))
        if (standings.isEmpty()) {
            MutedText(strings.sourcesEmpty)
        } else {
            StatsRows(
                rows = standings.take(6).map { s ->
                    val detail = strings.sourcesDetail(
                        s.score.resolveSuccessRate?.let { (it * 100).roundToInt() },
                        s.stats.startupMs.takeIf { it > 0 }?.let { String.format(Locale.US, "%.1f", it / 1000.0) },
                        s.stats.heightPx.takeIf { it > 0 },
                    )
                    StatsRow(
                        label = s.provider,
                        value = s.score.value.toString(),
                        hint = listOf(strings.scoreTip(s.score.value), detail)
                            .filter { it.isNotEmpty() }
                            .joinToString("\n"),
                    )
                },
                selected = selected,
                hinted = hinted,
                onTap = {
                    hinted = !(hinted && selected == it)
                    selected = it
                },
            )
            Spacer(Modifier.height(10.dp))
            MutedText(strings.sourcesNote)
        }
    }
}
