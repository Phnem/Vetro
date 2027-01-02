package com.example.myapplication.agent

import com.example.myapplication.ui.design.BrandOrange
import com.example.myapplication.ui.design.Icon
import com.example.myapplication.ui.design.RoundedCornerShape
import com.example.myapplication.ui.design.Text
import com.example.myapplication.ui.design.padding
import com.example.myapplication.ui.design.spacedBy
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.shared.theme.MotionTokens
import com.phnem.vetro.R

/** Подпись чипа вложения. Картинка и файл без имени получают общую подпись, чтобы чип не был пустым. */
internal fun AgentAttachment.label(strings: AgentStrings): String = when (this) {
    is AgentAttachment.Title -> title
    is AgentAttachment.File -> name ?: strings.attachFile
    is AgentAttachment.Image -> strings.attachImage
}

/**
 * Поле ввода быстрого и полного чатов. Одна сплошная карточка: сверху чипы вложений, ниже текст на всю ширину, внизу
 * ряд кнопок («+» с меню, рассуждение, отправка). Текст не делит строку с кнопками, поэтому его видно при любом числе вложений.
 * Меню «Прикрепить» живёт в [attach] и раскрывается у кнопки «+».
 * [thinking] показывает переключатель рассуждения; быстрый режим передаёт null — там рассуждения нет.
 */
@Composable
internal fun AgentComposer(
    palette: AgentPalette,
    draft: String,
    maxChars: Int,
    attachments: List<AgentAttachment>,
    running: Boolean,
    strings: AgentStrings,
    attach: AgentAttachController,
    onDraft: (String) -> Unit,
    onRemoveAttachment: (Int) -> Unit,
    onSend: () -> Unit,
    modifier: Modifier = Modifier,
    thinking: Boolean? = null,
    onThinking: (Boolean) -> Unit = {},
    maxLines: Int = 6,
    focusRequester: FocusRequester? = null,
) {
    val canSend = !running && (draft.isNotBlank() || attachments.isNotEmpty())
    val sendScale = animateFloatAsState(if (canSend) 1f else 0.9f, MotionTokens.menuPop(), label = "agentSend")
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(palette.surface).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = spacedBy(6.dp),
    ) {
        if (attachments.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = spacedBy(8.dp)) {
                attachments.forEachIndexed { index, attachment ->
                    AgentChip(
                        icon = attachment.iconRes(),
                        label = attachment.label(strings),
                        palette = palette,
                        onRemove = { onRemoveAttachment(index) },
                        removeDescription = strings.removeAttachment,
                    )
                }
            }
        }
        BasicTextField(
            value = draft,
            onValueChange = { onDraft(it.take(maxChars)) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 28.dp, max = 160.dp)
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .padding(horizontal = 2.dp, vertical = 4.dp),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.text),
            cursorBrush = SolidColor(BrandOrange),
            maxLines = maxLines,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (draft.isEmpty()) Text(strings.prompt, color = palette.secondary, style = MaterialTheme.typography.bodyLarge)
                    inner()
                }
            },
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = spacedBy(8.dp)) {
            Box {
                AgentRoundButton(
                    icon = R.drawable.ph_plus,
                    description = strings.attach,
                    palette = palette,
                    onClick = attach::open,
                    enabled = !running,
                    size = 38.dp,
                    iconSize = 18.dp,
                    container = palette.raised,
                )
                attach.Menu(palette)
            }
            if (thinking != null) {
                Row(
                    Modifier.clip(CircleShape).background(if (thinking) BrandOrange.copy(alpha = 0.16f) else palette.raised)
                        .agentPressable { onThinking(!thinking) }.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = spacedBy(6.dp),
                ) {
                    AgentSparkle(active = thinking, size = 15.dp)
                    Text(
                        strings.deepThinking, color = if (thinking) palette.text else palette.secondary,
                        style = MaterialTheme.typography.labelLarge, maxLines = 1,
                    )
                }
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                if (draft.length > maxChars * 0.8f) {
                    Text(
                        strings.counter(draft.length, maxChars), color = if (draft.length >= maxChars) BrandOrange else palette.secondary,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            Box(
                Modifier.scale(sendScale.value).size(40.dp).clip(CircleShape)
                    .background(if (canSend) palette.strong else palette.raised)
                    .agentPressable(enabled = canSend, onClick = onSend),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ph_arrow_left), strings.send, Modifier.size(20.dp).rotate(90f),
                    tint = if (canSend) palette.onStrong else palette.secondary,
                )
            }
        }
        if (thinking == true) {
            Text(strings.deepThinkingCost, color = palette.secondary, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(start = 2.dp))
        }
    }
}
