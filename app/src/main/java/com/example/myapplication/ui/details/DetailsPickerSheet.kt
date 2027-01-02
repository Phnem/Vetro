package com.example.myapplication.ui.details

import com.example.myapplication.ui.design.step
import com.example.myapplication.ui.design.corner
import com.example.myapplication.ui.design.faded
import com.example.myapplication.ui.design.BrandOrangeBright
import com.example.myapplication.ui.design.Icon
import com.example.myapplication.ui.design.PaddingValues
import com.example.myapplication.ui.design.RoundedCornerShape
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.design.spacedBy
import com.example.myapplication.ui.shared.components.SpringyOutlinedField
import com.example.myapplication.ui.shared.mascot.MascotEmptyState
import com.example.myapplication.ui.shared.mascot.MascotScene
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.myapplication.data.models.WatchStatus
import com.example.myapplication.domain.enrichment.PosterCandidate
import com.example.myapplication.domain.enrichment.TitleCandidate
import com.example.myapplication.ui.shared.components.accent
import com.example.myapplication.ui.shared.components.icon
import com.example.myapplication.ui.shared.theme.IosDesign
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.SnProFamily

/** Что сейчас выбирает пользователь в шторке меню «⋯» экрана Details. */
sealed interface DetailsPickerState {
    data object None : DetailsPickerState

    data class Covers(
        val items: List<PosterCandidate> = emptyList(),
        val loading: Boolean = false,
        val saving: Boolean = false,
    ) : DetailsPickerState

    data class Sources(
        val query: String = "",
        val items: List<TitleCandidate> = emptyList(),
        val loading: Boolean = false,
        val saving: Boolean = false,
    ) : DetailsPickerState

    /** [chosen] — выбор пользователя (null = «авто»), [effective] — то, что показывается сейчас. */
    data class Status(
        val chosen: WatchStatus?,
        val effective: WatchStatus,
    ) : DetailsPickerState

    data class RatingMode(val manual: Boolean) : DetailsPickerState
    data class DateMode(val preferences: com.example.myapplication.media.progress.TitleTrackingPreferences) : DetailsPickerState
    data class WatchDates(val start: java.time.LocalDate?, val finish: java.time.LocalDate?) : DetailsPickerState
}

/** Content of the shared IosSheetScaffold owned by DetailsScreen. */
@Composable
internal fun DetailsPickerContent(
    state: DetailsPickerState,
    ru: Boolean,
    isDark: Boolean,
    onPickCover: (PosterCandidate) -> Unit,
    onPickSource: (TitleCandidate) -> Unit,
    onNoneOfThese: () -> Unit,
    onSearch: (String) -> Unit,
    onPickStatus: (WatchStatus?) -> Unit,
    onPickRatingMode: (Boolean) -> Unit,
    onPickDateMode: (Boolean) -> Unit,
    onSaveWatchDates: (java.time.LocalDate, java.time.LocalDate?) -> Unit,
    manga: Boolean = false,
    game: Boolean = false,
) {
    if (state == DetailsPickerState.None) return
    Column(
        Modifier.fillMaxWidth()
            .padding(top = com.example.myapplication.ui.shared.components.GrabberReservedTop)
            .navigationBarsPadding(),
    ) {
        AnimatedContent(
            targetState = state,
            modifier = Modifier.weight(1f, fill = false),
            contentKey = { it::class },
            transitionSpec = {
                // Анимируется только смена содержимого в уже открытой шторке: «режим дат → календарь».
                // Остальные смены происходят, пока шторка закрыта или выезжает, там они мгновенные.
                if (initialState is DetailsPickerState.DateMode && targetState is DetailsPickerState.WatchDates) {
                    val enter = fadeIn(MotionTokens.easeEnter(220, MotionTokens.EaseExitMillis)) +
                        slideInVertically(MotionTokens.sheetPresent()) { it / 8 }
                    (enter togetherWith fadeOut(MotionTokens.easeExit()))
                        .using(SizeTransform { _, _ -> MotionTokens.sheetPresent() })
                } else {
                    (EnterTransition.None togetherWith ExitTransition.None)
                        .using(SizeTransform { _, _ -> snap() })
                }
            },
            label = "pickerContent",
        ) { current ->
            Column(Modifier.fillMaxWidth()) {
                when (current) {
                    is DetailsPickerState.Covers -> CoversContent(current, ru, onPickCover)
                    is DetailsPickerState.Sources -> SourcesContent(current, ru, onPickSource, onNoneOfThese, onSearch)
                    is DetailsPickerState.Status -> StatusContent(current, ru, manga, game, isDark, onPickStatus)
                    is DetailsPickerState.RatingMode -> TrackingModeContent(true, current.manual, ru, isDark, onPickRatingMode)
                    is DetailsPickerState.DateMode -> TrackingModeContent(false, current.preferences.manualDates, ru, isDark, onPickDateMode)
                    is DetailsPickerState.WatchDates -> WatchDatesContent(current, ru, isDark, onSaveWatchDates)
                    DetailsPickerState.None -> Unit
                }
            }
        }
    }
}

@Composable
private fun SheetTitle(title: String, subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(
            title,
            fontFamily = SnProFamily,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.size(4.dp.step()))
        Text(
            subtitle,
            fontFamily = SnProFamily,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun SavingVeil() {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) { CircularProgressIndicator(color = BrandOrangeBright, strokeWidth = 2.5.dp) }
}

// ——— Обложки ———

@Composable
private fun CoversGrid(state: DetailsPickerState.Covers, onPick: (PosterCandidate) -> Unit) {
    Box {
        LazyVerticalGrid(
            flingBehavior = com.example.myapplication.ui.shared.theme.IosScroll.flingBehavior(),
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = spacedBy(10.dp),
            verticalArrangement = spacedBy(12.dp),
        ) {
            items(state.items, key = { it.url }) { poster ->
                Column(
                    Modifier.clickable(enabled = !state.saving) { onPick(poster) },
                    verticalArrangement = spacedBy(4.dp),
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current).data(poster.url).crossfade(true).build(),
                        contentDescription = poster.caption,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                    Text(
                        poster.source,
                        fontFamily = SnProFamily,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = BrandOrangeBright,
                    )
                    Text(
                        poster.caption.orEmpty(),
                        fontFamily = SnProFamily,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (state.saving) SavingVeil()
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.CoversContent(
    state: DetailsPickerState.Covers,
    ru: Boolean,
    onPick: (PosterCandidate) -> Unit,
) {
    SheetTitle(
        title = if (ru) "Сменить обложку" else "Change cover",
        subtitle = if (ru) {
            "Обложки этого тайтла из других каталогов. Под каждой — как тайтл назван там."
        } else {
            "Covers for this title from other catalogues, captioned with the name used there."
        },
    )
    when {
        state.loading -> Centered { CircularProgressIndicator(color = BrandOrangeBright, strokeWidth = 2.5.dp) }
        state.items.isEmpty() -> Centered {
            MascotEmptyState(
                scene = MascotScene.Search,
                title = if (ru) "Обложки не найдены" else "No covers found",
                illustrationSize = 150.dp,
                titleColor = MaterialTheme.colorScheme.onSurface,
                subtitleColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        else -> Box(Modifier.weight(1f, fill = false)) { CoversGrid(state, onPick) }
    }
}

// ——— Статус просмотра ———

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.StatusContent(
    state: DetailsPickerState.Status,
    ru: Boolean,
    manga: Boolean,
    game: Boolean,
    isDark: Boolean,
    onPick: (WatchStatus?) -> Unit,
) {
    SheetTitle(
        title = if (manga) {
            if (ru) "Статус чтения" else "Reading status"
        } else {
            if (ru) "Статус просмотра" else "Watch status"
        },
        subtitle = if (ru) {
            "Виден в Details и работает в фильтре сортировки. Без выбора статус определяется по прогрессу."
        } else {
            "Shown in Details and used by the sort filter. Without a choice it follows your progress."
        },
    )
    val neutral = MaterialTheme.colorScheme.onSurfaceVariant
    LazyColumn(
        flingBehavior = com.example.myapplication.ui.shared.theme.IosScroll.flingBehavior(),
        modifier = Modifier.weight(1f, fill = false),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = spacedBy(8.dp),
    ) {
        items(WatchStatus.entries, key = { it.name }) { status ->
            StatusRow(
                status = status,
                ru = ru,
                manga = manga,
                game = game,
                isDark = isDark,
                selected = state.effective == status,
                accent = status.accent(neutral),
                onClick = { onPick(status) },
            )
        }
        if (state.chosen != null) {
            item(key = "reset") {
                Text(
                    text = if (ru) "Сбросить к автоматическому" else "Reset to automatic",
                    fontFamily = SnProFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = BrandOrangeBright,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onPick(null) }
                        .padding(vertical = 14.dp, horizontal = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun StatusRow(
    status: WatchStatus,
    ru: Boolean,
    manga: Boolean,
    game: Boolean,
    isDark: Boolean,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    val bg = if (selected) accent.copy(alpha = if (isDark) 0.20f else 0.13f) else IosDesign.elevatedCard(isDark)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp.corner(next = 8.dp)))
                .background(if (isDark) Color.Black.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.75f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = status.icon(),
                contentDescription = null,
                tint = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(14.dp.step()))
        Column(Modifier.weight(1f)) {
            Text(
                text = status.label(ru, manga, game),
                fontFamily = SnProFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = status.hint(ru, manga, game),
                fontFamily = SnProFamily,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface.faded(0.5f),
            )
        }
        Spacer(Modifier.width(10.dp.step()))
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(CircleShape)
                .then(
                    if (selected) Modifier.background(accent)
                    else Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f), CircleShape),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
    }
}

// ——— Источник ———

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.SourcesContent(
    state: DetailsPickerState.Sources,
    ru: Boolean,
    onPick: (TitleCandidate) -> Unit,
    onNone: () -> Unit,
    onSearch: (String) -> Unit,
) {
    SheetTitle(
        title = if (ru) "Какой это тайтл?" else "Which title is this?",
        subtitle = if (ru) {
            "Выберите верное название: оно запишется в карточку, и по нему подключатся каталоги. " +
                "Можно искать своим запросом или по id."
        } else {
            "Pick the right title: it is saved to the card and catalogues connect through it. " +
                "You can search with your own query or an id."
        },
    )
    var query by remember(state.query) { mutableStateOf(state.query) }
    SpringyOutlinedField(
        value = query,
        onValueChange = { query = it },
        singleLine = true,
        placeholder = { Text(if (ru) "Название или id" else "Title or id") },
        trailingIcon = {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                modifier = Modifier.size(22.dp).clickable { onSearch(query) },
            )
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    )

    Box(Modifier.weight(1f, fill = false)) {
        if (state.loading) {
            Centered { CircularProgressIndicator(color = BrandOrangeBright, strokeWidth = 2.5.dp) }
        } else {
            LazyColumn(
                flingBehavior = com.example.myapplication.ui.shared.theme.IosScroll.flingBehavior(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = spacedBy(8.dp),
            ) {
                items(state.items, key = { it.key }) { candidate ->
                    CandidateRow(candidate, enabled = !state.saving, onClick = { onPick(candidate) })
                }
                if (state.items.isEmpty()) {
                    item {
                        MascotEmptyState(
                            scene = MascotScene.Search,
                            title = if (ru) "Ничего не нашлось" else "Nothing found",
                            subtitle = if (ru) {
                                "Уточните запрос или выберите «Ни один из них»."
                            } else {
                                "Refine the query or choose \"None of these\"."
                            },
                            illustrationSize = 150.dp,
                            titleColor = MaterialTheme.colorScheme.onSurface,
                            subtitleColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        )
                    }
                }
                item {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(enabled = !state.saving, onClick = onNone)
                            .padding(horizontal = 14.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null, tint = BrandOrangeBright, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp.step()))
                        Column {
                            Text(
                                if (ru) "Ни один из них" else "None of these",
                                color = BrandOrangeBright,
                                fontFamily = SnProFamily,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                if (ru) "Снять привязку и пометить тайтл как ошибку" else "Clear the link and flag the title",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = SnProFamily,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
        if (state.saving) SavingVeil()
    }
}

@Composable
private fun CandidateRow(candidate: TitleCandidate, enabled: Boolean, onClick: () -> Unit) {
    val meta = listOfNotNull(
        candidate.format?.uppercase(),
        candidate.episodes.takeIf { it > 0 }?.let { "$it ep." },
        candidate.year?.toString(),
        candidate.sources.joinToString(", ").takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(candidate.posterUrl).crossfade(true).build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(width = 46.dp, height = 66.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.width(12.dp.step()))
        Column(Modifier.weight(1f), verticalArrangement = spacedBy(2.dp)) {
            Text(
                candidate.titleEn,
                fontFamily = SnProFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface,
            )
            candidate.titleRu?.let {
                Text(
                    it,
                    fontFamily = SnProFamily,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (meta.isNotBlank()) {
                Text(
                    meta,
                    fontFamily = SnProFamily,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                )
            }
        }
    }
}
