package com.example.myapplication.agent

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/**
 * Лёгкая разметка ответа агента: **жирный**, *курсив*, `код`, заголовки `#` и маркеры списка. Остальное остаётся текстом.
 * Незакрытая пара остаётся буквальной, пока ответ ещё пишется, а модель, нарушившая запрет на разметку, не показывает
 * пользователю сырые звёздочки.
 */
internal fun renderAgentMarkdown(source: String): AnnotatedString = buildAnnotatedString {
    val lines = source.replace("\r\n", "\n").split('\n')
    lines.forEachIndexed { index, raw ->
        if (index > 0) append('\n')
        val heading = HEADING.matchEntire(raw)
        val bullet = BULLET.matchEntire(raw)
        when {
            heading != null -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { inline(heading.groupValues[1]) }
            bullet != null -> {
                append(bullet.groupValues[1])
                append("• ")
                inline(bullet.groupValues[2])
            }
            else -> inline(raw)
        }
    }
}

private val HEADING = Regex("^#{1,6}\\s+(.*)$")
private val BULLET = Regex("^(\\s*)[-*]\\s+(.*)$")
private val SPAN = Regex("\\*\\*(.+?)\\*\\*|__(.+?)__|`([^`\\n]+)`|(?<![*\\w])\\*(?!\\s)([^*\\n]+?)(?<!\\s)\\*(?![*\\w])")

private fun AnnotatedString.Builder.inline(text: String) {
    var cursor = 0
    for (match in SPAN.findAll(text)) {
        append(text.substring(cursor, match.range.first))
        val (bold, underscore, code, italic) = match.destructured
        when {
            bold.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(bold) }
            underscore.isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(underscore) }
            code.isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(code) }
            else -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(italic) }
        }
        cursor = match.range.last + 1
    }
    append(text.substring(cursor))
}
