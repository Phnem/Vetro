package com.example.myapplication.ui.design

import androidx.compose.foundation.Indication
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.TraversableNode.Companion.TraverseDescendantsAction
import androidx.compose.ui.node.traverseDescendants
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.example.myapplication.ui.shared.theme.MotionTokens
import kotlin.math.max
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.material3.Icon as MaterialIcon

/**
 * Как всё приложение ощущается под пальцем в новом дизайне; подключается один раз в корне. Прежний вид получает
 * пустой список и остаётся при своём. «Резинка» списков общая для обоих видов (`iosOverscrollFactory`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberTouchPhysics(next: Boolean): Array<ProvidedValue<*>> = remember(next) {
    if (!next) emptyArray() else arrayOf(
        LocalIndication provides TouchIndication,
        LocalRippleConfiguration provides null,
    )
}

private object TouchKey

/** Насколько край уступает пальцу. В dp, поэтому широкая строка проседает так же глубоко, как маленькая кнопка. */
private val TouchDepth = 7.dp
private const val TOUCH_LIMIT = .10f

/** Проседает, пока его держат, отскакивает с одним перелётом и передаёт толчок значкам внутри, см. [Icon]. */
private class TouchNode(var source: InteractionSource) : Modifier.Node(), LayoutModifierNode, TraversableNode {
    override val traverseKey: Any get() = TouchKey
    private val press = Animatable(0f)
    private var watching: Job? = null
    private var moving: Job? = null
    private val layer: GraphicsLayerScope.() -> Unit = {
        val give = (TouchDepth.toPx() / max(size.width, size.height).coerceAtLeast(1f)).coerceAtMost(TOUCH_LIMIT)
        val scale = 1f - give * press.value
        scaleX = scale; scaleY = scale
    }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val body = measurable.measure(constraints)
        return layout(body.width, body.height) { body.placeWithLayer(0, 0, layerBlock = layer) }
    }

    override fun onAttach() = watch()

    fun watch() {
        watching?.cancel()
        watching = coroutineScope.launch {
            var held = 0
            source.interactions.collect {
                when (it) {
                    is PressInteraction.Press -> { held++; hold() }
                    is PressInteraction.Release -> { held--; if (held <= 0) letGo(tapped = true) }
                    is PressInteraction.Cancel -> { held--; if (held <= 0) letGo(tapped = false) }
                }
            }
        }
    }

    private fun hold() {
        moving?.cancel()
        moving = coroutineScope.launch { press.animateTo(1f, MotionTokens.touchDown()) }
    }

    private fun letGo(tapped: Boolean) {
        moving?.cancel()
        moving = coroutineScope.launch {
            // Быстрый тап кончается раньше, чем кнопка сдвинулась: сначала она проседает, иначе ничего не видно.
            if (tapped && press.value < .8f) press.animateTo(1f, MotionTokens.touchDown())
            if (tapped) push()
            press.animateTo(0f, MotionTokens.touchUp())
        }
    }

    private fun push() = traverseDescendants(TouchKey) {
        if (it is SymbolNode) { it.hop(); TraverseDescendantsAction.ContinueTraversal }
        // Кнопка внутри кнопки отвечает за свои значки сама.
        else TraverseDescendantsAction.SkipSubtreeAndContinueTraversal
    }
}

private data class TouchElement(val source: InteractionSource) : ModifierNodeElement<TouchNode>() {
    override fun create() = TouchNode(source)
    override fun update(node: TouchNode) {
        if (node.source !== source) { node.source = source; node.watch() }
    }
}

/** Для элементов, которые сами рисуют свой фон: движется весь элемент, а не только подпись. */
internal fun Modifier.touch(source: InteractionSource): Modifier = this then TouchElement(source)

internal object TouchIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = TouchNode(interactionSource)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 0x70C4
}

/** Для элементов, у которых в прежнем виде отклика на палец нет вовсе: в новом он появляется, в прежнем — по-прежнему null. */
internal val touchOnly: Indication? get() = if (isNext) TouchIndication else null

/** Значок внутри нажатого элемента: получает толчок и качается на своей, более живой пружине. */
private class SymbolNode : Modifier.Node(), LayoutModifierNode, TraversableNode {
    override val traverseKey: Any get() = TouchKey
    private val swing = Animatable(0f)
    private val layer: GraphicsLayerScope.() -> Unit = { scaleX = 1f + swing.value; scaleY = scaleX }

    override fun MeasureScope.measure(measurable: Measurable, constraints: Constraints): MeasureResult {
        val body = measurable.measure(constraints)
        return layout(body.width, body.height) { body.placeWithLayer(0, 0, layerBlock = layer) }
    }

    fun hop() {
        coroutineScope.launch { swing.animateTo(0f, MotionTokens.symbolPop(), initialVelocity = swing.velocity + 5.2f) }
    }
}

private object SymbolElement : ModifierNodeElement<SymbolNode>() {
    override fun create() = SymbolNode()
    override fun update(node: SymbolNode) = Unit
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 0x5B01
}

/** Узел добавляется только в новом дизайне: в прежнем цепочка модификаторов значка не меняется. */
internal fun Modifier.symbol(): Modifier = if (isNext) SymbolElement.then(this) else this

/** `Icon` из Material. В новом дизайне подпрыгивает, когда нажимают элемент вокруг него. */
@Composable
internal fun Icon(
    imageVector: ImageVector, contentDescription: String?, modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) = MaterialIcon(imageVector, contentDescription, modifier.symbol(), tint)

@Composable
internal fun Icon(
    painter: Painter, contentDescription: String?, modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) = MaterialIcon(painter, contentDescription, modifier.symbol(), tint)

@Composable
internal fun Icon(
    bitmap: ImageBitmap, contentDescription: String?, modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) = MaterialIcon(bitmap, contentDescription, modifier.symbol(), tint)
