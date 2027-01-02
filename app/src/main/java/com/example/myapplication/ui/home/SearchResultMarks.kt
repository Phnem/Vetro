package com.example.myapplication.ui.home

import com.example.myapplication.ui.design.Text
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints

/** Метки, по которым в выдаче отличаются тайтлы с одинаковым началом названия: номер сезона и «ещё не вышел». */

private val NOT_YET_RELEASED = setOf("NOT_YET_RELEASED", "NOT_YET_AIRED", "ANONS", "ANNOUNCED", "UPCOMING", "TBA")

/** Статус сырым кодом любого источника: `anons`, `NOT_YET_RELEASED`, `Not yet aired`, `announced`. */
internal fun isNotYetReleased(status: String?): Boolean =
    status?.trim()?.uppercase()?.replace(' ', '_')?.replace('-', '_') in NOT_YET_RELEASED

private val SEASON_TAIL = Regex(
    """\s+(?:\d{1,2}(?:st|nd|rd|th)?[ -](?:season|сезон)|(?:season|сезон|part|часть)[ -]?\d{1,2}|[2-9]|1\d|II|III|IV|V|VI)$""",
    RegexOption.IGNORE_CASE,
)

/** Хвост названия, по которому различаются сезоны (« 2», « Season 3»); null — хвоста нет. */
internal fun seasonTail(title: String): String? = SEASON_TAIL.find(title)?.value

/** Самое длинное начало названия, при котором «начало… хвост» ещё помещается; помещается целиком — название как есть. */
internal fun fitKeepingTail(title: String, tail: String, fits: (String) -> Boolean): String {
    if (fits(title)) return title
    val head = title.dropLast(tail.length)
    fun cut(length: Int) = head.take(length).trimEnd() + "…" + tail
    var low = 0
    var high = head.length
    while (low < high) {
        val middle = (low + high + 1) / 2
        if (fits(cut(middle))) low = middle else high = middle - 1
    }
    return cut(low)
}

/** Название в две строки, у которого многоточие не съедает номер сезона. */
@Composable
internal fun SeasonAwareTitle(title: String, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val tail = remember(title) { seasonTail(title) }
    if (tail == null) {
        Text(title, style = style, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = modifier)
        return
    }
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val shown = remember(title, style, width) {
            fitKeepingTail(title, tail) { candidate ->
                !measurer.measure(candidate, style = style, maxLines = 2, constraints = Constraints(maxWidth = width)).hasVisualOverflow
            }
        }
        Text(shown, style = style, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
