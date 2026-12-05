package com.example.myapplication.agent

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * Поверхность A2UI v0.9, которую присылает сервер (событие surface), в виде дерева для отрисовки.
 * Понимаются только компоненты базового каталога, которые нужны карточкам каталога: Column, Row, Card, Text, Image, Divider.
 * Всё остальное пропускается, так что сервер может добавлять компоненты, не ломая старые версии приложения.
 * VETRO-TAIL[agent-surface-action]: Button и действия (открыть тайтл, добавить в коллекцию) — сюда новый узел и разбор action.
 */
internal sealed interface SurfaceNode {
    data class Column(val children: List<SurfaceNode>) : SurfaceNode
    data class Row(val children: List<SurfaceNode>, val centered: Boolean) : SurfaceNode
    data class Card(val child: SurfaceNode?) : SurfaceNode
    data class Text(val text: String, val variant: TextVariant) : SurfaceNode
    data class Image(val url: String, val small: Boolean) : SurfaceNode
    data object Divider : SurfaceNode
}

internal enum class TextVariant { Title, Body, Caption }

internal object AgentSurface {
    private const val MAX_COMPONENTS = 200
    private const val MAX_DEPTH = 8
    private const val MAX_TEXT = 400

    /** Дерево от компонента с id "root"; null, если поверхности нет или она пустая. */
    fun parse(surface: JsonObject): SurfaceNode? {
        val components = (surface["messages"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonObject)?.get("updateComponents") as? JsonObject }
            .lastOrNull()
            ?.let { it["components"] as? JsonArray }
            ?: return null
        if (components.size > MAX_COMPONENTS) return null
        val byId = components.mapNotNull { it as? JsonObject }.mapNotNull { c -> c.string("id")?.let { it to c } }.toMap()
        return node("root", byId, emptySet())
    }

    private fun node(id: String, byId: Map<String, JsonObject>, path: Set<String>): SurfaceNode? {
        if (id in path || path.size >= MAX_DEPTH) return null
        val c = byId[id] ?: return null
        val next = path + id
        fun children() = (c["children"] as? JsonArray).orEmpty().mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
            .mapNotNull { node(it, byId, next) }
        return when (c.string("component")) {
            "Column" -> SurfaceNode.Column(children())
            "Row" -> SurfaceNode.Row(children(), c.string("align") == "center")
            "Card" -> SurfaceNode.Card(c.string("child")?.let { node(it, byId, next) })
            "Text" -> c.string("text")?.takeIf { it.isNotBlank() }?.let {
                SurfaceNode.Text(it.take(MAX_TEXT), variantOf(c.string("variant")))
            }
            "Image" -> c.string("url")?.takeIf { it.startsWith("https://") }?.let {
                SurfaceNode.Image(it, c.string("variant") == "smallFeature")
            }
            "Divider" -> SurfaceNode.Divider
            else -> null
        }
    }

    private fun variantOf(name: String?) = when (name) {
        "h1", "h2", "h3", "h4", "h5" -> TextVariant.Title
        "caption" -> TextVariant.Caption
        else -> TextVariant.Body
    }
}
