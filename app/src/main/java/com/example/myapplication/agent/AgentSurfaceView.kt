package com.example.myapplication.agent

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import coil3.compose.AsyncImage
import org.koin.compose.koinInject
import com.example.myapplication.ui.shared.theme.BrandOrange

/**
 * Рисует поверхность, пришедшую от сервера. Это свой рендерер за простым деревом [SurfaceNode]: официальный A2UI для Android
 * требует compileSdk 37.1 и Compose 1.13 alpha, поэтому подключим его, когда он станет стабильным (см. .scratch/ai-search/spec.md).
 */
@Composable
internal fun AgentSurfaceView(
    node: SurfaceNode,
    dark: Boolean,
    modifier: Modifier = Modifier,
    /** Кнопки нажимаются только у последней поверхности и пока агент не занят. */
    enabled: Boolean = true,
    onAction: (SurfaceAction) -> Unit = {},
) {
    val palette = SurfacePalette(
        text = if (dark) Color(0xFFF3F3F3) else Color(0xFF191919),
        secondary = if (dark) Color(0xFFB9B9B9) else Color(0xFF555555),
        card = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.07f),
        placeholder = if (dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.10f),
        enabled = enabled,
        onAction = onAction,
    )
    Node(node, palette, modifier)
}

private data class SurfacePalette(
    val text: Color,
    val secondary: Color,
    val card: Color,
    val placeholder: Color,
    val enabled: Boolean,
    val onAction: (SurfaceAction) -> Unit,
)

@Composable
private fun Node(node: SurfaceNode, palette: SurfacePalette, modifier: Modifier = Modifier) {
    when (node) {
        is SurfaceNode.Column -> Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (child in node.children) Node(child, palette)
        }
        is SurfaceNode.Row -> Row(
            modifier,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = if (node.centered) Alignment.CenterVertically else Alignment.Top,
        ) {
            for (child in node.children) RowChild(child, palette)
        }
        is SurfaceNode.Card -> Column(
            modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(palette.card).padding(10.dp),
        ) { node.child?.let { Node(it, palette) } }
        is SurfaceNode.Text -> when (node.variant) {
            TextVariant.Title -> Text(
                node.text, modifier, color = palette.text, style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            TextVariant.Caption -> Text(node.text, modifier, color = palette.secondary, style = MaterialTheme.typography.labelMedium)
            TextVariant.Body -> Text(node.text, modifier, color = palette.text, style = MaterialTheme.typography.bodyMedium)
        }
        is SurfaceNode.Image -> AsyncImage(
            model = if (node.url.startsWith(COLLECTION_COVER)) rememberCollectionCover(node.url.removePrefix(COLLECTION_COVER)) else node.url,
            contentDescription = null,
            modifier = modifier
                .then(if (node.small) Modifier.width(56.dp).height(80.dp) else Modifier.fillMaxWidth().height(160.dp))
                .clip(RoundedCornerShape(10.dp))
                .background(palette.placeholder),
            contentScale = ContentScale.Crop,
        )
        is SurfaceNode.Button -> Box(
            modifier
                .clip(CircleShape)
                .background(if (node.primary) BrandOrange.copy(alpha = if (palette.enabled) 1f else 0.35f) else palette.placeholder)
                .clickable(enabled = palette.enabled) { palette.onAction(node.action) }
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text(
                node.label,
                color = if (node.primary) Color.Black else palette.text.copy(alpha = if (palette.enabled) 1f else 0.5f),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
        SurfaceNode.Divider -> HorizontalDivider(modifier.padding(vertical = 4.dp), color = palette.placeholder)
    }
}

/** Обложка записи коллекции берётся с телефона: до загрузки и без файла там пустая плашка. */
@Composable
private fun rememberCollectionCover(id: String): Any? {
    val library: AgentLibrary = koinInject()
    val cover by produceState<Any?>(null, id) { value = runCatching { library.cover(id) }.getOrNull() }
    return cover
}

/** Колонка с текстом занимает остаток строки, картинка держит свой размер. */
@Composable
private fun RowScope.RowChild(child: SurfaceNode, palette: SurfacePalette) {
    Node(child, palette, if (child is SurfaceNode.Column) Modifier.weight(1f) else Modifier)
}
