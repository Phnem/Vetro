package com.example.myapplication.ui.details

import com.example.myapplication.ui.design.step
import com.example.myapplication.ui.design.OnBrand
import com.example.myapplication.ui.design.touchOnly
import com.example.myapplication.ui.design.BrandGreen
import com.example.myapplication.ui.design.BrandOrange
import com.example.myapplication.ui.design.Icon
import com.example.myapplication.ui.design.RoundedCornerShape
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.orNext
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.design.spacedBy
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.StarHalf
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.myapplication.reviews.Review
import com.example.myapplication.reviews.ReviewSummary
import com.example.myapplication.ui.shared.components.IosSwitch
import com.example.myapplication.ui.shared.components.MotionBottomSheet
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.utils.Haptic
import com.example.myapplication.utils.performHaptic
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.floor

/** Что показывает секция отзывов: пока отзывов нет, её нет вовсе. */
sealed interface ReviewsUiState {
    data object Hidden : ReviewsUiState

    data class Shown(
        val summary: ReviewSummary,
        val items: List<Review>,
        val next: String?,
        val loadingMore: Boolean = false,
    ) : ReviewsUiState
}

/** Среднюю оценку и столбики показываем, когда оценок хотя бы столько: одна «10» ещё ничего не говорит о тайтле. */
private const val MIN_RATED_FOR_AVERAGE = 3

/**
 * Секция «Отзывы» в конце страницы Details: сводка (средняя оценка, число отзывов, столбики по звёздам) и анонимные отзывы других
 * пользователей. Тексты на другом языке уже переведены сервером на язык приложения; спойлеры размыты до нажатия.
 */
@Composable
internal fun ReviewsSection(
    state: ReviewsUiState,
    ru: Boolean,
    isDark: Boolean,
    onLoadMore: () -> Unit,
) {
    AnimatedVisibility(
        visible = state is ReviewsUiState.Shown,
        enter = expandVertically(MotionTokens.springObject()) + fadeIn(MotionTokens.springObject()),
        exit = shrinkVertically(MotionTokens.springSurface()) + fadeOut(MotionTokens.springSurface()),
    ) {
        // Во время выхода состояние уже Hidden, а секция ещё должна показывать последнее содержимое.
        val last = remember { mutableStateOf<ReviewsUiState.Shown?>(null) }
        (state as? ReviewsUiState.Shown)?.let { last.value = it }
        last.value?.let { ReviewsBody(it, ru, isDark, onLoadMore) }
    }
}

@Composable
private fun ReviewsBody(state: ReviewsUiState.Shown, ru: Boolean, isDark: Boolean, onLoadMore: () -> Unit) {
    val onBg = MaterialTheme.colorScheme.onBackground
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(24.dp))
        SectionHeader(text = if (ru) "Отзывы" else "Reviews", color = onBg)
        Spacer(Modifier.height(12.dp.step()))
        SummaryCard(state.summary, ru, muted, onBg)
        state.items.forEach { review ->
            Spacer(Modifier.height(12.dp.step()))
            ReviewCard(review, ru, isDark, onBg, muted)
        }
        if (state.next != null) {
            Spacer(Modifier.height(16.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (state.loadingMore) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 2.dp)
                } else {
                    Text(
                        text = if (ru) "Показать ещё" else "Show more",
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = SnProFamily, fontWeight = FontWeight.SemiBold),
                        color = onBg,
                        modifier = Modifier
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = touchOnly, onClick = onLoadMore)
                            .clip(CircleShape)
                            .background(if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f))
                            .border(1.dp, onBg.copy(alpha = 0.09f), CircleShape)
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryCard(summary: ReviewSummary, ru: Boolean, muted: Color, onBg: Color) {
    val locale = if (ru) Locale("ru") else Locale.ENGLISH
    val average = summary.average?.takeIf { summary.rated >= MIN_RATED_FOR_AVERAGE }
    Row(
        Modifier.fillMaxWidth().detailsCard().padding(horizontal = 22.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            if (average != null) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = String.format(locale, "%.1f", average),
                        fontFamily = SnProFamily,
                        fontSize = 40.sp,
                        fontWeight = FontWeight.Bold,
                        color = onBg,
                    )
                    Text(
                        text = " / 10",
                        fontFamily = SnProFamily,
                        fontSize = 15.sp,
                        color = muted,
                        modifier = Modifier.padding(bottom = 7.dp),
                    )
                }
                StarRow(valueOutOf10 = average.toFloat(), size = 18)
                Spacer(Modifier.height(6.dp.step()))
            }
            Text(
                text = countLabel(summary.count, ru),
                fontFamily = SnProFamily,
                fontSize = 14.sp,
                color = muted,
            )
        }
        if (average != null) {
            // Пары баллов сворачиваются в пять звёзд: десять строк на экране телефона — это уже таблица.
            val stars = List(5) { summary.histogram.getOrElse(it * 2) { 0 } + summary.histogram.getOrElse(it * 2 + 1) { 0 } }
            val peak = (stars.maxOrNull() ?: 0).coerceAtLeast(1)
            Column(Modifier.width(132.dp), verticalArrangement = spacedBy(5.dp)) {
                for (star in 5 downTo 1) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("$star", fontFamily = SnProFamily, fontSize = 12.sp, color = muted, modifier = Modifier.width(14.dp))
                        Box(
                            Modifier.weight(1f).height(6.dp).clip(CircleShape).background(onBg.copy(alpha = 0.10f)),
                        ) {
                            Box(
                                Modifier
                                    .fillMaxWidth(stars[star - 1] / peak.toFloat())
                                    .height(6.dp)
                                    .clip(CircleShape)
                                    .background(BrandOrange),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewCard(review: Review, ru: Boolean, isDark: Boolean, onBg: Color, muted: Color) {
    val locale = if (ru) Locale("ru") else Locale.ENGLISH
    var showOriginal by rememberSaveable(review.id) { mutableStateOf(false) }
    var revealed by rememberSaveable(review.id) { mutableStateOf(false) }
    val hidden = review.spoiler && !revealed
    val shownText = if (showOriginal && review.original != null) review.original else review.text
    val canBlur = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    Column(Modifier.fillMaxWidth().detailsCard().padding(horizontal = 20.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Автор анонимен: цвет кружка зависит от номера отзыва, чтобы карточки не сливались, но ничего не говорит об авторе.
            val tint = listOf(BrandOrange, BrandGreen, muted)[(review.id % 3).toInt()]
            Box(Modifier.size(34.dp).clip(CircleShape).background(tint.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Person, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(10.dp.step()))
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (ru) "Зритель" else "Viewer",
                    fontFamily = SnProFamily,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = onBg,
                )
                if (review.at > 0) {
                    Text(
                        text = DateFormat.getDateInstance(DateFormat.MEDIUM, locale).format(Date(review.at)),
                        fontFamily = SnProFamily,
                        fontSize = 12.sp,
                        color = muted,
                    )
                }
            }
            review.rating?.let { stored ->
                Column(horizontalAlignment = Alignment.End) {
                    StarRow(valueOutOf10 = stored / 10f, size = 15)
                    Text(
                        text = String.format(locale, "%.1f", stored / 10f),
                        fontFamily = SnProFamily,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = muted,
                    )
                }
            }
        }
        review.watched?.takeIf { it > 0 }?.let { watched ->
            Spacer(Modifier.height(10.dp.step()))
            Text(
                text = if (ru) "Просмотрено ${episodesLabel(watched)}" else "Watched $watched ${if (watched == 1) "episode" else "episodes"}",
                fontFamily = SnProFamily,
                fontSize = 12.sp,
                color = muted,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(onBg.copy(alpha = 0.07f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.height(12.dp.step()))
        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .then(if (hidden) Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = touchOnly) { revealed = true } else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = shownText,
                fontFamily = SnProFamily,
                fontSize = 15.sp,
                lineHeight = 21.sp,
                // До 31-й версии Android blur не работает: текст закрашивается плашкой, а не просто остаётся читаемым.
                color = if (hidden && !canBlur) Color.Transparent else onBg,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (hidden && canBlur) Modifier.blur(9.dp) else Modifier)
                    .then(if (hidden && !canBlur) Modifier.background(onBg.copy(alpha = 0.14f)) else Modifier),
            )
            if (hidden) {
                Text(
                    text = if (ru) "Спойлер · нажмите, чтобы показать" else "Spoiler · tap to show",
                    fontFamily = SnProFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = (if (isDark) Color.White else Color.Black).orNext(isDark) { ink },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (isDark) Color.Black.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.75f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        if (review.translated && review.original != null && !hidden) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (showOriginal) {
                        if (ru) "Оригинал" else "Original"
                    } else {
                        if (ru) "Переведено ИИ" else "Translated by AI"
                    },
                    fontFamily = SnProFamily,
                    fontSize = 12.sp,
                    color = muted,
                )
                Spacer(Modifier.width(10.dp.step()))
                Text(
                    text = if (showOriginal) {
                        if (ru) "Показать перевод" else "Show translation"
                    } else {
                        if (ru) "Показать оригинал" else "Show original"
                    },
                    fontFamily = SnProFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = BrandOrange,
                    modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = touchOnly) { showOriginal = !showOriginal },
                )
            }
        }
    }
}

/** Пять звёзд для оценки по десятибалльной шкале: два балла — одна звезда, нечётный балл — половинка. */
@Composable
private fun StarRow(valueOutOf10: Float, size: Int) {
    val stars = valueOutOf10.coerceIn(0f, 10f) / 2f
    Row {
        for (i in 0 until 5) {
            val filled = stars - i
            val icon = when {
                filled >= 0.75f -> Icons.Rounded.Star
                filled >= 0.25f -> Icons.Rounded.StarHalf
                else -> Icons.Rounded.StarBorder
            }
            Icon(icon, contentDescription = null, tint = BrandOrange, modifier = Modifier.size(size.dp))
        }
    }
}

private fun countLabel(n: Int, ru: Boolean): String =
    if (ru) "$n ${pluralRu(n, "отзыв", "отзыва", "отзывов")}" else "$n ${if (n == 1) "review" else "reviews"}"

private fun episodesLabel(n: Int): String = "$n ${pluralRu(n, "серию", "серии", "серий")}"

internal fun pluralRu(n: Int, one: String, few: String, many: String): String {
    val mod100 = n % 100
    val mod10 = n % 10
    return when {
        mod100 in 11..14 -> many
        mod10 == 1 -> one
        mod10 in 2..4 -> few
        else -> many
    }
}

/**
 * Шторка согласия: «поделиться отзывом с сообществом». Показывается после сохранения комментария у вошедшего в аккаунт пользователя.
 * «Да» отправляет комментарий и оценку анонимно, «Нет» оставляет их только на устройстве.
 */
@Composable
internal fun ShareReviewSheet(
    visible: Boolean,
    comment: String,
    ru: Boolean,
    isDark: Boolean,
    onShare: (spoiler: Boolean) -> Unit,
    onDecline: () -> Unit,
) {
    val state = remember { MutableTransitionState(false) }
    LaunchedEffect(visible) { state.targetState = visible }
    if (!state.currentState && !state.targetState) return
    val view = LocalView.current
    var spoiler by remember { mutableStateOf(false) }

    MotionBottomSheet(visibleState = state, onDismiss = onDecline, isDark = isDark, panelModifier = Modifier.fillMaxWidth()) {
        Column(
            Modifier
                .padding(horizontal = 20.dp)
                .padding(top = 28.dp)
                .navigationBarsPadding()
                .padding(bottom = 20.dp),
        ) {
            Text(
                if (ru) "Поделиться отзывом с сообществом?" else "Share your review with the community?",
                fontFamily = SnProFamily,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(6.dp.step()))
            Text(
                if (ru) {
                    "«$comment»\nВаш комментарий и оценка станут видны другим пользователям. Отзыв анонимный: ни имени, ни почты никто не увидит. " +
                        "Текст проверяет ИИ-модератор, а другим он покажется переведённым на их язык. Откажетесь — отзыв останется только на этом устройстве."
                } else {
                    "“$comment”\nYour comment and rating will be visible to other users. The review is anonymous: nobody sees your name or e-mail. " +
                        "An AI moderator checks the text, and others will see it translated into their language. Decline and it stays on this device only."
                },
                fontFamily = SnProFamily,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp.step()))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (ru) "В отзыве есть спойлеры" else "The review has spoilers",
                    fontFamily = SnProFamily,
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                IosSwitch(checked = spoiler, onCheckedChange = { spoiler = it })
            }
            Spacer(Modifier.height(20.dp.step()))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (ru) "Нет" else "No",
                    fontFamily = SnProFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                        .clickable(onClick = onDecline)
                        .padding(vertical = 12.dp),
                )
                Text(
                    if (ru) "Да, поделиться" else "Yes, share",
                    fontFamily = SnProFamily,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = OnBrand,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(BrandOrange)
                        .clickable {
                            performHaptic(view, Haptic.Success)
                            onShare(spoiler)
                        }
                        .padding(vertical = 12.dp),
                )
            }
        }
    }
}
