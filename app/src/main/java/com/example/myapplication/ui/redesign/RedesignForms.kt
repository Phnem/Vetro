package com.example.myapplication.ui.redesign

import androidx.compose.ui.graphics.lerp
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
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
import com.example.myapplication.ui.shared.theme.BrandOrange
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.ui.shared.theme.StatusSuccess
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.phnem.vetro.R

/** Раздел формы или фильтра: мягкая карточка с заголовком и текущим значением справа. */
@Composable
fun FormCard(
    title: String?,
    modifier: Modifier = Modifier,
    value: String? = null,
    content: @Composable () -> Unit,
) {
    val isDark = isAppInDarkTheme()
    Column(
        modifier.fillMaxWidth().softSurface(isDark).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (title != null) FormCardHeader(title, value, isDark)
        content()
    }
}

@Composable
fun FormCardHeader(title: String, value: String?, isDark: Boolean, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onSurface,
            fontFamily = SnProFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (value != null) SoftPill(value, isDark)
    }
}

/** Подписи разделов в строках набраны капсом; здесь они обычным регистром. */
fun String.sentenceCase(): String = lowercase().replaceFirstChar { it.uppercase() }

/** Пилюля выбора: заливка акцентом вместо кольца с галочкой, ширина по тексту. */
@Composable
fun ChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = BrandOrange,
    contentPadding: PaddingValues = PaddingValues(horizontal = 15.dp, vertical = 9.dp),
) {
    val isDark = isAppInDarkTheme()
    // Полупрозрачный акцент (у «не начато» он нейтральный) на заливке дал бы серое по серому.
    val solid = accent.copy(alpha = 1f)
    val fill by animateColorAsState(
        if (selected) solid else Redesign.inset(isDark), MotionTokens.tweenFast(), label = "choiceFill",
    )
    val content by animateColorAsState(
        when {
            !selected -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
            solid.luminance() > 0.35f -> Color.Black
            else -> Color.White
        },
        MotionTokens.tweenFast(),
        label = "choiceContent",
    )
    Box(
        modifier
            .heightIn(min = 40.dp)
            .tactile(pressedScale = 0.94f, onClick = onClick)
            .semantics { this.selected = selected }
            .clip(CircleShape)
            .background(fill)
            .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = content,
            fontFamily = SnProFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Форма тайтла: обложка и название рядом, остальные поля — отдельными карточками.
 * Сами поля приходят из AddEditScreen: их логика у старого и нового вида общая.
 */
@Composable
internal fun RedesignFormBody(
    titleLabel: String,
    episodesLabel: String,
    formatLabel: String,
    ratingLabel: String,
    commentLabel: String,
    row: @Composable (index: Int, content: @Composable () -> Unit) -> Unit,
    cover: @Composable () -> Unit,
    title: @Composable () -> Unit,
    variation: @Composable () -> Unit,
    episodes: @Composable () -> Unit,
    quickSelect: @Composable () -> Unit,
    format: @Composable () -> Unit,
    rating: @Composable () -> Unit,
    comment: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Redesign.Gap + 2.dp)) {
        row(1) {
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(Modifier.width(FormCoverWidth)) { cover() }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FormCardHeader(titleLabel, null, isAppInDarkTheme(), Modifier.padding(top = 6.dp))
                    title()
                    variation()
                }
            }
        }
        row(4) { FormCard(episodesLabel) { episodes(); quickSelect() } }
        row(8) { FormCard(formatLabel, content = format) }
        row(10) { FormCard(ratingLabel, content = rating) }
        row(12) { FormCard(commentLabel, content = comment) }
    }
}

private val FormCoverWidth: Dp = 138.dp

/** Сохранение: пилюля с подписью вместо круглой кнопки с одной галочкой. */
@Composable
internal fun SavePill(label: String, ready: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    // Пока сохранять нечего, пилюля приглушена, но непрозрачна: под ней прокручивается форма.
    val rest = lerp(MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.onSurface, 0.16f)
    val fill by animateColorAsState(if (ready) BrandOrange else rest, MotionTokens.springSurface(), label = "saveFill")
    val content by animateColorAsState(
        if (ready) Color.White else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), MotionTokens.springSurface(), label = "saveContent",
    )
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .tactile(onClick = onClick)
            .background(fill, CircleShape)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
    ) {
        Icon(painterResource(R.drawable.ph_check), contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
        Text(label, color = content, fontFamily = SnProFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp)
    }
}

/** Результат поиска: обложка, название, факты пилюлями и круглая кнопка добавления. */
@Composable
internal fun RedesignSearchResultCard(
    title: String,
    posterUrl: String?,
    typeLabel: String,
    rating: String?,
    genres: List<String>,
    details: String,
    isDark: Boolean,
    isAdded: Boolean,
    isLoading: Boolean,
    addLabel: String,
    addedLabel: String,
    onAdd: () -> Unit,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.tactile(pressedScale = 0.98f, onClick = onClick) else Modifier)
            .softSurface(isDark)
            .padding(Redesign.CardPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(width = 86.dp, height = 122.dp).clip(Redesign.InnerShape).background(Redesign.inset(isDark)),
            contentAlignment = Alignment.Center,
        ) {
            Text(title.take(1).uppercase(), color = muted.copy(alpha = 0.5f), fontFamily = SnProFamily, fontWeight = FontWeight.Black, fontSize = 26.sp)
            if (posterUrl != null) {
                val context = LocalContext.current
                AsyncImage(
                    model = remember(posterUrl) { ImageRequest.Builder(context).data(posterUrl).size(260, 368).crossfade(true).build() },
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                title,
                color = MaterialTheme.colorScheme.onSurface,
                fontFamily = SnProFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                lineHeight = 20.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (typeLabel.isNotEmpty()) SoftPill(typeLabel, isDark, Modifier.weight(1f, fill = false))
                if (rating != null) SoftPill(rating, isDark, icon = painterResource(R.drawable.ph_star_fill))
            }
            if (genres.isNotEmpty()) {
                Text(
                    genres.joinToString(", "),
                    color = muted, fontFamily = SnProFamily, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (details.isNotBlank()) {
                Text(
                    details,
                    color = muted, fontFamily = SnProFamily, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        AddCircle(isAdded, isLoading, if (isAdded) addedLabel else addLabel, isDark, onAdd)
    }
}

@Composable
private fun AddCircle(isAdded: Boolean, isLoading: Boolean, label: String, isDark: Boolean, onAdd: () -> Unit) {
    val fill by animateColorAsState(
        if (isAdded) Redesign.inset(isDark) else BrandOrange, MotionTokens.springSurface(), label = "addFill",
    )
    Box(
        Modifier
            .size(46.dp)
            .tactile(pressedScale = 0.88f, enabled = !isAdded && !isLoading, onClick = onAdd)
            .semantics { contentDescription = label }
            .background(fill, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        when {
            isLoading -> androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
            isAdded -> Icon(painterResource(R.drawable.ph_check), null, tint = StatusSuccess, modifier = Modifier.size(21.dp))
            else -> Icon(painterResource(R.drawable.ph_plus), null, tint = Color.White, modifier = Modifier.size(21.dp))
        }
    }
}
