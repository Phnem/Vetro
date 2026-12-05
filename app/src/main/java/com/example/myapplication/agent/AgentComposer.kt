package com.example.myapplication.agent

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.phnem.vetro.R

private val orange = Color(0xFFE85002)

/** Подпись чипа вложения. Картинка и файл без имени получают общую подпись, чтобы чип не был пустым. */
internal fun AgentAttachment.label(strings: AgentStrings): String = when (this) {
    is AgentAttachment.Title -> title
    is AgentAttachment.File -> name ?: strings.attachFile
    is AgentAttachment.Image -> strings.attachImage
}

/**
 * Поле ввода быстрого и полного режимов: как у комментариев, но с вложениями и счётчиком знаков.
 * Меню «Прикрепить» открывает владелец (см. [AgentAttachController]): кнопке нужны только её координаты.
 * [thinking] показывает переключатель рассуждения; быстрый режим передаёт null — там рассуждения нет.
 */
@Composable
internal fun AgentComposer(
    draft: String,
    maxChars: Int,
    attachments: List<AgentAttachment>,
    running: Boolean,
    strings: AgentStrings,
    dark: Boolean,
    onDraft: (String) -> Unit,
    onRemoveAttachment: (Int) -> Unit,
    onAttach: (Rect) -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    thinking: Boolean? = null,
    onThinking: (Boolean) -> Unit = {},
    maxLines: Int = 4,
    focusRequester: FocusRequester? = null,
) {
    val text = if (dark) Color(0xFFF3F3F3) else Color(0xFF191919)
    val secondary = if (dark) Color(0xFFB9B9B9) else Color(0xFF555555)
    val bubble = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f)
    val canSend = !running && (draft.isNotBlank() || attachments.isNotEmpty())
    val attachBounds = remember { arrayOfNulls<Rect>(1) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (attachments.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                attachments.forEachIndexed { index, attachment ->
                    Row(
                        Modifier.clip(CircleShape).background(bubble).padding(start = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painterResource(
                                when (attachment) {
                                    is AgentAttachment.Title -> R.drawable.ph_film_slate_fill
                                    is AgentAttachment.Image -> R.drawable.ph_image
                                    is AgentAttachment.File -> R.drawable.ph_folder_plus
                                },
                            ),
                            null, Modifier.size(16.dp), secondary,
                        )
                        Text(
                            attachment.label(strings).take(28),
                            Modifier.padding(horizontal = 8.dp),
                            color = text, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                        )
                        IconButton(onClick = { onRemoveAttachment(index) }, Modifier.size(32.dp)) {
                            Icon(painterResource(R.drawable.ph_x), strings.removeAttachment, Modifier.size(14.dp), secondary)
                        }
                    }
                }
            }
        }
        if (thinking != null) {
            Row(
                Modifier.clip(CircleShape).clickable { onThinking(!thinking) }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(painterResource(R.drawable.ph_sparkle_fill), null, Modifier.size(16.dp), if (thinking) orange else secondary)
                Column {
                    Text(strings.deepThinking, color = if (thinking) text else secondary, style = MaterialTheme.typography.labelLarge)
                    if (thinking) Text(strings.deepThinkingCost, color = secondary, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.weight(1f)) {
                TextField(
                    value = draft,
                    onValueChange = { onDraft(it.take(maxChars)) },
                    modifier = Modifier.fillMaxWidth().then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
                    placeholder = { Text(strings.prompt) },
                    maxLines = maxLines,
                    shape = RoundedCornerShape(20.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = bubble, unfocusedContainerColor = bubble,
                        focusedTextColor = text, unfocusedTextColor = text,
                        focusedPlaceholderColor = secondary, unfocusedPlaceholderColor = secondary,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        cursorColor = orange,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
                )
                if (draft.length > maxChars * 0.8f) {
                    Text(
                        strings.counter(draft.length, maxChars),
                        Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 4.dp),
                        color = if (draft.length >= maxChars) orange else secondary,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            IconButton(
                onClick = { attachBounds[0]?.let(onAttach) },
                Modifier.onGloballyPositioned { attachBounds[0] = it.boundsInRoot() },
                enabled = !running,
            ) {
                Icon(painterResource(R.drawable.ph_plus), strings.attach, Modifier.size(22.dp), if (running) secondary.copy(alpha = 0.5f) else text)
            }
            IconButton(onClick = onSend, enabled = canSend) {
                Icon(
                    painterResource(R.drawable.ph_arrow_left), strings.send, Modifier.size(22.dp).rotate(90f),
                    tint = if (canSend) orange else secondary,
                )
            }
        }
    }
}
