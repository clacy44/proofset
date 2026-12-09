package io.github.clacy44.creative.studio.document

import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.GroupLayer
import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.LogoLayer
import io.github.clacy44.creative.pipeline.document.ShapeLayer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.draw.ctaHugSize
import kotlin.math.abs

/**
 * What the server keeps true on every save and rebuild (B.1, B.4), after the overrides are recorded and so not counted
 * as them: a hugging button is as wide as its label needs, and a group's box is the union of its members' boxes.
 */
fun normalize(document: CreativeDocument, renderContext: RenderContext): CreativeDocument = document.copy(
    layers = withGroupBoxes(withHugWidths(document.layers, renderContext))
)

private const val EPSILON = 1e-6

/**
 * A CTA with hug = true gets the width its label, icon and padding need; the edge named by its anchor stays where it
 * was.
 */
private fun withHugWidths(layers: List<Layer>, renderContext: RenderContext): List<Layer> = layers.map { layer ->
    if (layer !is CtaLayer || !layer.hug) return@map layer
    val width = ctaHugSize(layer, renderContext).first
    if (abs(width - layer.width) < EPSILON) return@map layer
    val x = when (layer.anchor) {
        HAlign.LEFT -> layer.x
        HAlign.CENTER -> layer.x + (layer.width - width) / 2
        HAlign.RIGHT -> layer.x + layer.width - width
    }
    layer.copy(x = x, width = width)
}

/**
 * A group's box is the union of the boxes (unrotated, as stored) of its members; a group with no members keeps its box.
 */
private fun withGroupBoxes(layers: List<Layer>): List<Layer> {
    val members = layers.filter { it.groupId != null }.groupBy { it.groupId }
    return layers.map { layer ->
        if (layer !is GroupLayer) return@map layer
        val inside = members[layer.id] ?: return@map layer
        val left = inside.minOf { it.x }
        val top = inside.minOf { it.y }
        val right = inside.maxOf { it.x + it.width }
        val bottom = inside.maxOf { it.y + it.height }
        if (same(layer.x, left) && same(layer.y, top) && same(layer.width, right - left) && same(layer.height, bottom - top)) layer
        else layer.copy(x = left, y = top, width = right - left, height = bottom - top)
    }
}

private fun same(a: Double, b: Double) = abs(a - b) < EPSILON

/**
 * The layer with its overrides replaced; one branch per layer type because the layers are a sealed set of data classes.
 */
fun Layer.withOverrides(overrides: Set<String>): Layer = when (this) {
    is TextLayer -> copy(overrides = overrides)
    is ShapeLayer -> copy(overrides = overrides)
    is ImageLayer -> copy(overrides = overrides)
    is LogoLayer -> copy(overrides = overrides)
    is CtaLayer -> copy(overrides = overrides)
    is BadgeLayer -> copy(overrides = overrides)
    is GroupLayer -> copy(overrides = overrides)
}
