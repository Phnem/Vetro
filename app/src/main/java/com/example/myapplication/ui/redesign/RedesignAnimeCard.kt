package com.example.myapplication.ui.redesign

import com.example.myapplication.ui.design.faded
import com.example.myapplication.ui.design.OnBrand
import com.example.myapplication.ui.design.Icon
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.design.spacedBy
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.myapplication.data.models.MediaType
import com.example.myapplication.data.models.RatingScale
import com.example.myapplication.network.AppLanguage
import com.example.myapplication.ui.home.AiringCardInfo
import com.example.myapplication.ui.home.AnimeCardState
import com.example.myapplication.ui.home.CardProgressKind
import com.example.myapplication.ui.home.NewEpisodeDot
import com.example.myapplication.ui.home.courEstimatedTotal
import com.example.myapplication.ui.home.ratingChipTap
import com.example.myapplication.ui.shared.components.RollingNumberText
import com.example.myapplication.ui.shared.components.WebLinkChipStack
import com.example.myapplication.ui.shared.theme.OverlayThemeTokens
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.ui.shared.theme.getRatingColor
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.phnem.vetro.R
import java.io.File

private val PosterWidth = 96.dp
private val PosterHeight = 138.dp

@Composable
internal fun MediaType.painter(): Painter = painterResource(
    when (this) {
        MediaType.ANIME -> R.drawable.ph_monitor_play
        MediaType.MANGA -> R.drawable.ph_book_open
        MediaType.MOVIE -> R.drawable.ph_film_slate
        MediaType.SERIES -> R.drawable.ph_television_simple
        MediaType.GAME -> R.drawable.ph_game_controller
    },
)

/**
 * Карточка коллекции нового дизайна: обложка-миниатюра на мягкой поверхности, справа название,
 * пилюли и прогресс. Те же колбэки и модификаторы перехода, что у прежних карточек, поэтому морф
 * в Details, меню удержания и окно оценки работают одинаково. Высота растёт с крупным шрифтом.
 */
@Composable
internal fun RedesignAnimeCardBody(
    state: AnimeCardState,
    modifier: Modifier,
    posterModifier: Modifier,
    onClick: (() -> Unit)?,
    onLongClick: (() -> Unit)?,
    onEditClick: (() -> Unit)?,
    onRatingClick: ((Rect) -> Unit)?,
) {
    val isDark = isAppInDarkTheme()
    val ru = state.language == AppLanguage.RU
    val strings = remember(ru) { RedesignStrings(ru) }
    val ink = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.tactile(pressedScale = 0.975f, onLongClick = onLongClick, onClick = onClick)
                } else Modifier,
            )
            .softSurface(isDark)
            .padding(Redesign.CardPadding),
    ) {
        Box(Modifier.size(PosterWidth, PosterHeight)) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .then(posterModifier)
                    .clip(Redesign.InnerShape)
                    .background(Redesign.inset(isDark)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = state.title.take(1).uppercase(),
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = SnProFamily,
                    color = ink.copy(alpha = 0.22f),
                )
                state.imagePath?.let { path -> Cover(path, state.title) }
            }
            if (state.hasNewEpisode) {
                NewEpisodeDot(state.language, Modifier.align(Alignment.TopStart).padding(7.dp))
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = PosterHeight)
                .padding(start = 14.dp, top = 4.dp, end = 4.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = state.title,
                    color = ink,
                    fontFamily = SnProFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    lineHeight = 22.sp,
                    letterSpacing = (-0.2).sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (state.isFavorite) {
                    Icon(
                        painter = painterResource(R.drawable.ph_star_fill),
                        contentDescription = if (ru) "Избранное" else "Favorite",
                        tint = OverlayThemeTokens.FavoriteGold,
                        modifier = Modifier.padding(start = 8.dp, top = 2.dp).size(18.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.rating > 0f) {
                    Box(
                        Modifier
                            .clip(CircleShape)
                            .background(Redesign.inset(isDark))
                            .ratingChipTap(onRatingClick, onLongClick),
                    ) {
                        RollingNumberText(
                            text = "★ ${RatingScale.format(state.rating)}",
                            color = getRatingColor(state.rating),
                            fontFamily = SnProFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            lineHeight = 15.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
                Box(Modifier.weight(1f)) { SoftPill(state.mediaTypeLabel, isDark, icon = state.mediaType.painter()) }
                WebLinkChipStack(
                    links = state.webLinks,
                    language = state.language,
                    chipSize = 24.dp,
                    maxVisible = 2,
                    ringColor = if (isDark) Color(0xFF262422) else Color.White,
                )
            }

            if (state.genres.isNotEmpty()) {
                Text(
                    text = state.genres.joinToString(" · "),
                    color = muted,
                    fontFamily = SnProFamily,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 7.dp),
                )
            }

            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                val progress = state.airing
                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                    if (progress != null) {
                        CardProgress(progress, strings, isDark)
                    } else {
                        RollingNumberText(
                            text = state.episodesLabel,
                            color = ink.copy(alpha = 0.72f),
                            fontFamily = SnProFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                // Зона нажатия 44dp, видимый круг меньше: рядом с миниатюрой он не спорит с обложкой.
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .then(
                            if (onEditClick != null) {
                                Modifier.tactile(pressedScale = 0.88f, onLongClick = onLongClick, onClick = onEditClick)
                            } else Modifier,
                        )
                        .semantics { contentDescription = strings.edit },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(Redesign.inset(isDark)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.Edit, contentDescription = null, tint = ink.copy(alpha = 0.8f), modifier = Modifier.size(17.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CardProgress(progress: AiringCardInfo, strings: RedesignStrings, isDark: Boolean) {
    val reading = progress.kind == CardProgressKind.READING
    val total = progress.shownTotal()
    val own = progress.kind != CardProgressKind.AIRING
    Row(verticalAlignment = Alignment.CenterVertically) {
        RollingNumberText(
            text = strings.progress(progress.seasonNumber, progress.airedEpisodes, total, reading),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
            fontFamily = SnProFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            lineHeight = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (progress.newItems > 0) {
            SoftPill(
                text = "+${progress.newItems}",
                isDark = isDark,
                fill = MaterialTheme.colorScheme.primary,
                content = OnBrand,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
    if (total != null) {
        // Свой прогресс — фирменный оранжевый, выход сезона — нейтральный: два разных «сколько».
        SoftProgress(
            fraction = progress.airedEpisodes.toFloat() / total,
            isDark = isDark,
            color = if (own) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.faded(0.55f),
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** Знаменатель полосы: у манги не выдумывается, у сезона без анонса оценивается по курам. */
internal fun AiringCardInfo.shownTotal(): Int? =
    totalEpisodes?.takeIf { it > 0 }
        ?: courEstimatedTotal(airedEpisodes).takeIf { kind != CardProgressKind.READING }

@Composable
private fun Cover(path: String, title: String) {
    val context = LocalContext.current
    val request = remember(path) { ImageRequest.Builder(context).data(File(path)).crossfade(true).build() }
    AsyncImage(
        model = request,
        contentDescription = title,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
    )
}
