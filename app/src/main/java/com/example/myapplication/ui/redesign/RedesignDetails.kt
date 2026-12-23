package com.example.myapplication.ui.redesign

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.myapplication.data.models.Anime
import com.example.myapplication.data.models.MediaType
import com.example.myapplication.data.models.RatingScale
import com.example.myapplication.data.models.WatchStatus
import com.example.myapplication.domain.enrichment.title.TitleEnrichment
import com.example.myapplication.domain.enrichment.weblinks.ResolvedWebLink
import com.example.myapplication.domain.seasons.SeasonInfo
import com.example.myapplication.domain.seasons.displayLabel
import com.example.myapplication.media.progress.TitleTracking
import com.example.myapplication.network.AppLanguage
import com.example.myapplication.ui.details.CardCommentSection
import com.example.myapplication.ui.details.DetailFact
import com.example.myapplication.ui.details.DetailsTitle
import com.example.myapplication.ui.details.DetailsUiState
import com.example.myapplication.ui.details.ReviewsSection
import com.example.myapplication.ui.details.ReviewsUiState
import com.example.myapplication.ui.details.TrailerPlayButton
import com.example.myapplication.ui.details.UnlinkedTitleNotice
import com.example.myapplication.ui.details.WatchPanel
import com.example.myapplication.ui.details.buildDetailFacts
import com.example.myapplication.ui.details.rememberPosterAccent
import com.example.myapplication.ui.details.watchDatesLabel
import com.example.myapplication.ui.shared.components.BellButton
import com.example.myapplication.ui.shared.components.BellButtonVariant
import com.example.myapplication.ui.shared.components.RollingNumberText
import com.example.myapplication.ui.shared.components.accent
import com.example.myapplication.ui.shared.components.icon
import com.example.myapplication.ui.shared.frostedGlass
import com.example.myapplication.ui.shared.FrostedMaterials
import com.example.myapplication.ui.shared.theme.IosScroll
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.ui.shared.theme.iosOverscrollFactory
import com.example.myapplication.ui.shared.theme.rememberReducedMotion
import com.kyant.backdrop.Backdrop
import com.phnem.vetro.R
import java.io.File

/** Факты-оценки: показываются плитками с крупным числом, остальные — строками одной группы. */
private val ScoreKeys = setOf("rating", "imdb", "rt", "metacritic")

/**
 * Страница «Детали» нового дизайна. Набор данных и колбэков тот же, что у прежней страницы.
 *
 * Арт стоит на месте, а содержимое едет поверх него: название, пилюли и главное действие лежат на
 * мягком переходе арта в фон, без отдельного листа со скруглением. Ниже — группы: где смотреть,
 * описание, оценки, факты, сезоны, жанры, отзывы.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RedesignDetailsPage(
    anime: Anime,
    displayTitle: String,
    uiState: DetailsUiState,
    language: AppLanguage,
    isDark: Boolean,
    imgPath: String?,
    webLinks: List<ResolvedWebLink>,
    seasons: List<SeasonInfo>,
    enrichment: TitleEnrichment?,
    onReleaseElapsed: () -> Unit,
    onWatch: () -> Unit,
    onDownload: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenSeason: () -> Unit,
    onOpenStatus: () -> Unit,
    watchStatus: WatchStatus?,
    tracking: TitleTracking,
    onOpenRatingMode: () -> Unit,
    onOpenDateMode: () -> Unit,
    notificationsOn: Boolean,
    onNotificationsChange: (Boolean) -> Unit,
    cardComment: String,
    cardCommentLeaving: Boolean,
    onEditCardComment: () -> Unit,
    onAskDeleteCardComment: () -> Unit,
    onCardCommentLeft: () -> Unit,
    reviewsState: ReviewsUiState,
    onLoadMoreReviews: () -> Unit,
    onHeroUnderStatusBar: (Boolean) -> Unit,
    /** Название ушло под верхние кнопки: экран показывает вместо него компактную шапку. */
    onTitleCollapsed: (Boolean) -> Unit,
    onFindTitle: (() -> Unit)?,
) {
    val ru = language == AppLanguage.RU
    val strings = remember(ru) { RedesignStrings(ru) }
    val details = (uiState as? DetailsUiState.Success)?.details
    val screenBg = MaterialTheme.colorScheme.background
    val onBg = MaterialTheme.colorScheme.onBackground
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val manga = anime.mediaType == MediaType.MANGA
    val game = anime.mediaType == MediaType.GAME

    val posterAccent = rememberPosterAccent(imgPath)
    // Фон страницы — тон обложки, смешанный с фоном темы: текст читается на любом арте.
    val tone = remember(posterAccent, screenBg, isDark) {
        if (isDark) lerp(lerp(posterAccent, Color.Black, 0.62f), screenBg, 0.35f) else lerp(posterAccent, Color.White, 0.80f)
    }

    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val context = LocalContext.current
    val statusBarPx = WindowInsets.statusBars.getTop(density)
    val overscroll = remember(context, density) {
        iosOverscrollFactory(context, maxTopStretchPx = with(density) { HeroStretch.toPx() })
    }

    CompositionLocalProvider(LocalOverscrollFactory provides overscroll) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val viewport = maxHeight
            // На широком экране название стоит по левому краю той же колонки, что и группы ниже.
            val titleInset = ((maxWidth - Redesign.ScreenInset * 2 - ContentMaxWidth) / 2).coerceAtLeast(0.dp)
            // Доля экрана, но не выше ширины листа: на планшете и в альбоме главное действие остаётся видно.
            val heroHeight = (viewport * 0.62f).coerceIn(260.dp, 560.dp)
            var titleBlockPx by remember { mutableIntStateOf(0) }
            val heroPx = with(density) { heroHeight.toPx() }
            val barPx = statusBarPx + with(density) { 72.dp.toPx() }
            val heroUnderBar by remember(heroPx, statusBarPx) {
                derivedStateOf { heroPx * 0.72f - scroll.value > statusBarPx }
            }
            val collapsed by remember(heroPx, barPx) { derivedStateOf { heroPx - scroll.value < barPx } }
            val reportHero by rememberUpdatedState(onHeroUnderStatusBar)
            val reportCollapsed by rememberUpdatedState(onTitleCollapsed)
            LaunchedEffect(heroUnderBar) { reportHero(heroUnderBar) }
            LaunchedEffect(collapsed) { reportCollapsed(collapsed) }

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(heroHeight + HeroStretch)
                    .graphicsLayer { translationY = -scroll.value * 0.35f },
            ) {
                if (imgPath != null) {
                    AsyncImage(
                        model = remember(imgPath) { ImageRequest.Builder(context).data(File(imgPath)).crossfade(true).build() },
                        contentDescription = displayTitle,
                        contentScale = ContentScale.Crop,
                        alignment = BiasAlignment(0f, -0.5f),
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Box(Modifier.fillMaxSize().background(Redesign.inset(isDark)))
                }
                Box(
                    Modifier.fillMaxWidth().height(140.dp).background(
                        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.38f), Color.Transparent)),
                    ),
                )
            }

            Column(Modifier.fillMaxSize().verticalScroll(scroll, flingBehavior = IosScroll.flingBehavior())) {
                Box(Modifier.fillMaxWidth().heightIn(min = heroHeight)) {
                    // Трейлер — в свободной части арта, над блоком названия.
                    enrichment?.trailer?.let { trailer ->
                        val free = with(density) { (heroPx - titleBlockPx).coerceAtLeast(0f).toDp() }
                        if (free > 180.dp) {
                            Box(Modifier.fillMaxWidth().height(free + ScrimLead), contentAlignment = Alignment.Center) {
                                TrailerPlayButton(trailer = trailer, ru = ru)
                            }
                        }
                    }
                    Column(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .onSizeChanged { titleBlockPx = it.height }
                            .background(titleScrim(tone))
                            .padding(top = ScrimLead)
                            .padding(horizontal = titleInset + 20.dp),
                    ) {
                        Box(Modifier.revealOnce(0)) {
                            DetailsTitle(
                                displayTitle = displayTitle,
                                logo = enrichment?.logo,
                                copiedLabel = if (ru) "Название скопировано" else "Title copied",
                                textStyle = TextStyle(
                                    fontFamily = SnProFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 32.sp,
                                    lineHeight = 37.sp,
                                    letterSpacing = (-0.5).sp,
                                    lineBreak = LineBreak.Heading,
                                    hyphens = Hyphens.Auto,
                                ),
                                color = onBg,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        HeroPills(anime, details?.genres.orEmpty(), watchStatus, strings, ru, isDark, Modifier.revealOnce(1))
                        Spacer(Modifier.height(18.dp))
                    }
                }

                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = viewport)
                        .background(remember(tone, screenBg) { Brush.verticalGradient(0f to tone, 0.55f to screenBg, 1f to screenBg) })
                        .padding(horizontal = Redesign.ScreenInset),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(Modifier.widthIn(max = ContentMaxWidth).fillMaxWidth()) {
                        // Игру не запустить и не скачать: главная кнопка меняет статус прохождения.
                        Row(Modifier.fillMaxWidth().revealOnce(2), horizontalArrangement = Arrangement.spacedBy(Redesign.Gap)) {
                            PrimaryPill(
                                label = when {
                                    game -> strings.status
                                    manga -> strings.read
                                    else -> strings.watch
                                },
                                icon = painterResource(
                                    when {
                                        game -> R.drawable.ph_game_controller
                                        manga -> R.drawable.ph_book_open
                                        else -> R.drawable.ph_play_fill
                                    },
                                ),
                                isDark = isDark,
                                onClick = if (game) onOpenStatus else onWatch,
                                modifier = Modifier.weight(1f),
                            )
                            if (!game) {
                                CircleAction(painterResource(R.drawable.ph_download_simple), strings.download, isDark, onDownload)
                            }
                            CircleAction(
                                icon = painterResource(
                                    if (anime.isFavorite) R.drawable.ph_bookmark_simple_fill else R.drawable.ph_bookmark_simple,
                                ),
                                contentDescription = if (anime.isFavorite) strings.removeFavorite else strings.addFavorite,
                                isDark = isDark,
                                active = anime.isFavorite,
                                onClick = onToggleFavorite,
                            )
                        }

                        if (!game) {
                            TrackingRow(
                                anime, watchStatus, tracking, notificationsOn, strings, ru, isDark,
                                onOpenStatus, onOpenRatingMode, onOpenDateMode, onNotificationsChange,
                                Modifier.padding(top = 20.dp).revealOnce(3),
                            )
                        }

                        WatchPanel(
                            release = enrichment?.nextRelease,
                            links = webLinks,
                            language = language,
                            ru = ru,
                            onElapsed = onReleaseElapsed,
                        )
                        CardCommentSection(
                            comment = cardComment,
                            ru = ru,
                            leaving = cardCommentLeaving,
                            onEdit = onEditCardComment,
                            onAskDelete = onAskDeleteCardComment,
                            onLeft = onCardCommentLeft,
                        )
                        onFindTitle?.let {
                            UnlinkedTitleNotice(ru = ru, isDark = isDark, onFindTitle = it, modifier = Modifier.padding(top = 16.dp))
                        }

                        DescriptionSection(uiState, strings, isDark, muted)

                        val ratings = enrichment?.ratings
                        val facts = remember(anime, details, ru, ratings, tracking.preferences.manualRating) {
                            buildDetailFacts(
                                anime, details, ru, ratings,
                                userRatingOverride = anime.rating.takeIf { tracking.preferences.manualRating },
                            )
                        }
                        val (scores, about) = remember(facts) {
                            val (scores, about) = facts.partition { it.key in ScoreKeys }
                            // Одна своя оценка уже стоит пилюлей под названием — отдельный раздел её повторил бы.
                            val repeatsPill = anime.rating > 0f && scores.singleOrNull()?.key == "rating"
                            (if (repeatsPill) emptyList() else scores) to about
                        }
                        if (scores.isNotEmpty()) {
                            Section(strings.scores) { ScoreTiles(scores, isDark) }
                        }
                        if (seasons.isNotEmpty()) {
                            Section(strings.seasons, seasons.count { !it.isSpecial }.takeIf { it > 1 }) {
                                SeasonCarousel(seasons, strings, ru, isDark, onOpenSeason)
                            }
                        }
                        if (about.isNotEmpty()) {
                            Section(strings.about) { FactGroup(about, isDark) }
                        }
                        val genres = details?.genres?.takeIf { it.isNotEmpty() } ?: anime.tags
                        if (genres.isNotEmpty()) Section(strings.genres) { PillFlow(genres, isDark) }
                        val dubs = enrichment?.russianDubs.orEmpty()
                        if (ru && dubs.isNotEmpty()) Section("Русская озвучка") { PillFlow(dubs.take(12), isDark) }

                        Spacer(Modifier.height(Redesign.SectionGap))
                        ReviewsSection(state = reviewsState, ru = ru, isDark = isDark, onLoadMore = onLoadMoreReviews)
                        // Запас под мини-док.
                        Spacer(Modifier.height(140.dp))
                    }
                }
            }

            // Свёрнутая шапка: текст под значками статус-бара и кнопками растворяется в фоне.
            val shade = animateFloatAsState(if (collapsed) 1f else 0f, MotionTokens.tweenStandard(), label = "topShade")
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(with(density) { barPx.toDp() } + 12.dp)
                    .graphicsLayer { alpha = shade.value }
                    .background(
                        remember(screenBg) {
                            Brush.verticalGradient(0f to screenBg, 0.55f to screenBg.copy(alpha = 0.85f), 1f to screenBg.copy(alpha = 0f))
                        },
                    ),
            )
        }
    }
}

/** На сколько арт длиннее своей зоны: столько же его можно оттянуть вниз. */
private val HeroStretch = 72.dp
/** Шире этого группы не растягиваются. */
private val ContentMaxWidth = 720.dp
/** Разбег затемнения над названием. */
private val ScrimLead = 110.dp

@Composable
private fun titleScrim(tone: Color): Brush = remember(tone) {
    Brush.verticalGradient(
        0f to tone.copy(alpha = 0f),
        0.22f to tone.copy(alpha = 0.40f),
        0.42f to tone.copy(alpha = 0.80f),
        0.66f to tone.copy(alpha = 0.96f),
        1f to tone,
    )
}

@Composable
private fun Section(title: String, count: Int? = null, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = Redesign.SectionGap)) {
        SoftSectionTitle(title, Modifier.padding(horizontal = 6.dp), count)
        Spacer(Modifier.height(12.dp))
        content()
    }
}

/** Главное о тайтле одной строкой: оценка, тип, год, жанр. */
@Composable
private fun HeroPills(
    anime: Anime,
    genres: List<String>,
    watchStatus: WatchStatus?,
    strings: RedesignStrings,
    ru: Boolean,
    isDark: Boolean,
    modifier: Modifier,
) {
    val scroll = rememberScrollState()
    Row(
        modifier
            .bleedHorizontally(20.dp)
            .nestedScroll(rememberRowSwipeGuard(scroll))
            .horizontalScroll(scroll)
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (anime.rating > 0f) {
            SoftPill(
                text = "★ ${RatingScale.format(anime.rating)}",
                isDark = isDark,
                fill = MaterialTheme.colorScheme.primary,
                content = Color.White,
            )
        }
        // У игры ряда настроек нет, её статус виден только здесь.
        if (anime.mediaType == MediaType.GAME && watchStatus != null) {
            SoftPill(watchStatus.label(ru, manga = false, game = true), isDark, icon = rememberVectorPainter(watchStatus.icon()))
        }
        SoftPill(
            text = when (anime.mediaType) {
                MediaType.ANIME -> if (ru) "Аниме" else "Anime"
                MediaType.MANGA -> if (ru) "Манга" else "Manga"
                MediaType.MOVIE -> if (ru) "Фильм" else "Movie"
                MediaType.SERIES -> if (ru) "Сериал" else "Series"
                MediaType.GAME -> if (ru) "Игра" else "Game"
            },
            isDark = isDark,
            icon = anime.mediaType.painter(),
        )
        anime.releaseYear?.takeIf { it > 0 }?.let { SoftPill(it.toString(), isDark) }
        if (anime.episodes > 0 && anime.mediaType != MediaType.MANGA && anime.mediaType != MediaType.GAME) {
            SoftPill(strings.episodes(anime.episodes), isDark)
        }
        genres.firstOrNull()?.let { SoftPill(it, isDark) }
    }
}

/** Круглые настройки тайтла с текущим значением под каждой: статус, рейтинг, даты, уведомления. */
@Composable
private fun TrackingRow(
    anime: Anime,
    watchStatus: WatchStatus?,
    tracking: TitleTracking,
    notificationsOn: Boolean,
    strings: RedesignStrings,
    ru: Boolean,
    isDark: Boolean,
    onOpenStatus: () -> Unit,
    onOpenRatingMode: () -> Unit,
    onOpenDateMode: () -> Unit,
    onNotificationsChange: (Boolean) -> Unit,
    modifier: Modifier,
) {
    val manga = anime.mediaType == MediaType.MANGA
    val ink = MaterialTheme.colorScheme.onSurface
    Row(
        modifier.fillMaxWidth().softSurface(isDark).padding(horizontal = 6.dp, vertical = 14.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (watchStatus != null) {
            val accent = watchStatus.accent(neutral = ink)
            val label = watchStatus.label(ru, manga, false)
            LabeledAction(label, "${strings.status}: $label", onOpenStatus) {
                TrackingCircle(rememberVectorPainter(watchStatus.icon()), accent, isDark)
            }
        }
        if (!manga) {
            // В режиме «Авто» под кружком название настройки: два одинаковых «Авто» рядом не различить.
            val rating = RatingScale.format(anime.rating).takeIf { tracking.preferences.manualRating }
            LabeledAction(rating ?: strings.rating, "${strings.rating}: ${rating ?: strings.auto}", onOpenRatingMode) {
                TrackingCircle(painterResource(R.drawable.ph_star), ink, isDark)
            }
            val dates = watchDatesLabel(tracking.preferences).takeIf { it != "Auto" }
            LabeledAction(dates ?: strings.dates, "${strings.dates}: ${dates ?: strings.auto}", onOpenDateMode) {
                TrackingCircle(painterResource(R.drawable.ph_calendar_blank), ink, isDark)
            }
        }
        LabeledAction(strings.alerts, strings.alerts, onClick = null) {
            BellButton(
                subscribed = notificationsOn,
                onSubscribedChange = onNotificationsChange,
                label = strings.alertsOff,
                subscribedLabel = strings.alertsOn,
                modifier = Modifier.size(TrackingCircleSize),
                variant = BellButtonVariant.Icon,
            )
        }
    }
}

private val TrackingCircleSize = 46.dp

@Composable
private fun TrackingCircle(icon: androidx.compose.ui.graphics.painter.Painter, tint: Color, isDark: Boolean) {
    Box(
        Modifier.size(TrackingCircleSize).clip(CircleShape).background(Redesign.inset(isDark)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
    }
}

@Composable
private fun DescriptionSection(uiState: DetailsUiState, strings: RedesignStrings, isDark: Boolean, muted: Color) {
    val text = (uiState as? DetailsUiState.Success)?.details?.description?.takeIf { it.isNotBlank() && it != "null" }
    if (uiState is DetailsUiState.Success && text == null) return
    var expanded by remember { mutableStateOf(false) }
    var overflows by remember(text) { mutableStateOf(false) }
    val ink = MaterialTheme.colorScheme.onBackground
    val expandable = overflows || expanded
    Section(strings.description) {
        Column(
            Modifier
                .fillMaxWidth()
                .then(if (expandable) Modifier.tactile(pressedScale = 0.985f) { expanded = !expanded } else Modifier)
                .softSurface(isDark)
                .animateContentSize(MotionTokens.standard())
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            when {
                text != null -> Text(
                    text = text,
                    color = ink.copy(alpha = 0.78f),
                    style = TextStyle(
                        fontFamily = SnProFamily,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        lineBreak = LineBreak.Paragraph,
                        hyphens = Hyphens.Auto,
                    ),
                    maxLines = if (expanded) Int.MAX_VALUE else 4,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { if (!expanded) overflows = it.hasVisualOverflow },
                )
                uiState is DetailsUiState.Error -> Notice(strings.loadFailed, muted)
                uiState is DetailsUiState.MissingEnglishTitle -> Notice(strings.noDescription, muted)
                else -> TextSkeleton(isDark)
            }
            if (expandable && text != null) {
                val turn = animateFloatAsState(if (expanded) 180f else 0f, MotionTokens.standard(), label = "descriptionTurn")
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (expanded) strings.less else strings.more,
                        color = ink,
                        fontFamily = SnProFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                    )
                    Icon(
                        Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = ink,
                        modifier = Modifier.padding(start = 4.dp).size(18.dp).graphicsLayer { rotationZ = turn.value },
                    )
                }
            }
        }
    }
}

@Composable
private fun Notice(text: String, color: Color) {
    Text(text = text, color = color, fontFamily = SnProFamily, fontSize = 14.sp, lineHeight = 20.sp)
}

/** Оценки плитками: число крупно, источник мелко. На широком экране — в один ряд. */
@Composable
private fun ScoreTiles(scores: List<DetailFact>, isDark: Boolean) {
    BoxWithConstraints {
        val columns = when {
            scores.size == 1 -> 1
            maxWidth >= 560.dp -> scores.size
            else -> 2
        }
        Column(verticalArrangement = Arrangement.spacedBy(Redesign.Gap)) {
            scores.chunked(columns).forEach { row ->
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Redesign.Gap)) {
                    row.forEach { fact -> ScoreTile(fact, isDark, Modifier.weight(1f).fillMaxHeight()) }
                }
            }
        }
    }
}

@Composable
private fun ScoreTile(fact: DetailFact, isDark: Boolean, modifier: Modifier) {
    val own = fact.key == "rating"
    Column(modifier.softSurface(isDark).padding(horizontal = 18.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = fact.icon,
                contentDescription = null,
                tint = if (own) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = fact.label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontFamily = SnProFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        Text(
            text = fact.value,
            color = MaterialTheme.colorScheme.onSurface,
            fontFamily = SnProFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            letterSpacing = (-0.4).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

/** Остальные факты — строки одной группы «подпись слева, значение справа». */
@Composable
private fun FactGroup(facts: List<DetailFact>, isDark: Boolean) {
    Column(Modifier.fillMaxWidth().softSurface(isDark).padding(horizontal = 18.dp, vertical = 4.dp)) {
        facts.forEachIndexed { index, fact ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .topDivider(index > 0, isDark, startInset = 30.dp)
                    .heightIn(min = 48.dp)
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = fact.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = fact.label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = SnProFamily,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(start = 12.dp, end = 16.dp),
                )
                Text(
                    text = fact.value,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontFamily = SnProFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun SeasonCarousel(
    seasons: List<SeasonInfo>,
    strings: RedesignStrings,
    ru: Boolean,
    isDark: Boolean,
    onOpen: () -> Unit,
) {
    val scroll = rememberScrollState()
    Row(
        Modifier
            .bleedHorizontally(Redesign.ScreenInset)
            .nestedScroll(rememberRowSwipeGuard(scroll))
            .horizontalScroll(scroll)
            .padding(horizontal = Redesign.ScreenInset),
        horizontalArrangement = Arrangement.spacedBy(Redesign.Gap),
    ) {
        seasons.forEach { season ->
            Row(
                Modifier
                    .tactile(onClick = onOpen)
                    .softSurface(isDark)
                    .padding(start = 10.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (season.ongoing) MaterialTheme.colorScheme.primary else Redesign.inset(isDark)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.ph_play_fill),
                        contentDescription = null,
                        tint = if (season.ongoing) Color.White else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Column(Modifier.padding(start = 12.dp)) {
                    Text(
                        text = season.displayLabel(ru),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontFamily = SnProFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                    )
                    RollingNumberText(
                        text = strings.episodes(season.episodes),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = SnProFamily,
                        fontSize = 13.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PillFlow(items: List<String>, isDark: Boolean) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.forEach { item ->
            Text(
                text = item,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f),
                fontFamily = SnProFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Redesign.inset(isDark))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }
    }
}

/**
 * Компактная шапка: миниатюра обложки, название и статус. Встаёт между «назад» и «⋯», когда крупное
 * название уехало вверх. Вырастает из середины и уходит быстрее, чем пришла.
 */
@Composable
internal fun CollapsedTitleBar(
    visible: Boolean,
    title: String,
    subtitle: String?,
    imgPath: String?,
    backdrop: Backdrop,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val reduced = rememberReducedMotion()
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(MotionTokens.easeEnter()) +
            if (reduced) fadeIn(MotionTokens.easeEnter()) else scaleIn(MotionTokens.springSurface(), initialScale = 0.90f),
        exit = fadeOut(MotionTokens.easeExit()) +
            if (reduced) fadeOut(MotionTokens.easeExit()) else scaleOut(MotionTokens.springExit(), targetScale = 0.94f),
        modifier = modifier,
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(CircleShape)
                .frostedGlass(backdrop = backdrop, shape = CircleShape, material = FrostedMaterials.dock())
                .padding(start = 6.dp, end = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (imgPath != null) {
                val context = LocalContext.current
                AsyncImage(
                    model = remember(imgPath) { ImageRequest.Builder(context).data(File(imgPath)).build() },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(36.dp).clip(CircleShape).background(Redesign.inset(isDark)),
                )
            } else {
                Spacer(Modifier.width(8.dp))
            }
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontFamily = SnProFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    lineHeight = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        fontFamily = SnProFamily,
                        fontSize = 12.sp,
                        lineHeight = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
