package com.example.myapplication.ui.settings

import com.example.myapplication.ui.design.OnBrand
import com.example.myapplication.ui.design.touchOnly
import com.example.myapplication.ui.design.BrandOrange
import com.example.myapplication.ui.design.Icon
import com.example.myapplication.ui.design.RoundedCornerShape
import com.example.myapplication.ui.design.StatusSuccess
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.design.spacedBy
import com.example.myapplication.network.AppLanguage
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.myapplication.ui.shared.theme.isAppInDarkTheme
import com.example.myapplication.ui.shared.components.IosIconWell
import com.example.myapplication.ui.shared.components.IosSwitch
import com.example.myapplication.ui.shared.theme.IosDesign
import com.example.myapplication.ui.shared.theme.OverlayThemeTokens
import com.example.myapplication.ui.shared.theme.SnProFamily
import com.example.myapplication.utils.getCollectionEnrichmentStrings
import kotlinx.coroutines.delay


/**
 * Шторка «Обогащение коллекции» убрана из настроек: обогащение идёт само (фон раз в 6 часов и при
 * добавлении тайтла). Остался только незакрываемый диалог порога перегрузки.
 *
 * Незакрываемый диалог порога перегрузки: «Отмена» гасит фон, «Начать» превращается в зелёную
 * пилюлю с галочкой и плавно запускает полное обогащение.
 */
@Composable
fun FullEnrichmentPromptDialog(
    gapCount: Int,
    viewModel: SettingsViewModel,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = getCollectionEnrichmentStrings(uiState.language)
    val sheetInDark = isAppInDarkTheme()
    var confirming by remember { mutableStateOf(false) }

    LaunchedEffect(confirming) {
        if (confirming) {
            delay(650)
            viewModel.confirmFullEnrichmentPrompt()
        }
    }

    Dialog(
        onDismissRequest = { /* незакрываемый */ },
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(if (sheetInDark) OverlayThemeTokens.TileBackgroundDark else Color.White)
                .padding(24.dp),
            verticalArrangement = spacedBy(16.dp),
        ) {
            Text(
                text = strings.overflowTitle,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontSize = 20.sp),
                fontFamily = SnProFamily,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = strings.overflowMessageTemplate.format(gapCount),
                fontFamily = SnProFamily,
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            AnimatedContent(
                targetState = confirming,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(220)) },
                label = "promptConfirm",
            ) { isConfirming ->
                if (isConfirming) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(StatusSuccess)
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = spacedBy(12.dp),
                    ) {
                        PromptButton(
                            text = strings.overflowCancel,
                            fill = false,
                            modifier = Modifier.weight(1f),
                            onClick = { viewModel.cancelFullEnrichmentPrompt() },
                        )
                        PromptButton(
                            text = strings.overflowStart,
                            fill = true,
                            modifier = Modifier.weight(1f),
                            onClick = { confirming = true },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PromptButton(
    text: String,
    fill: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val sheetInDark = isAppInDarkTheme()
    val bg = if (fill) BrandOrange else {
        if (sheetInDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f)
    }
    val fg = if (fill) OnBrand else MaterialTheme.colorScheme.onSurface
    Box(
        modifier = modifier
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = touchOnly,
                onClick = onClick,
            )
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontFamily = SnProFamily,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            textAlign = TextAlign.Center,
        )
    }
}
