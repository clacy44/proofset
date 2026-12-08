package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.LogoLayer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.measureLayer
import java.util.Locale

private const val OVERLAP_TOLERANCE = 1.5
/** Two pieces of copy must stay this far apart (a fraction of u); a badge only must not overlap, by more than the tolerance. */
internal const val CLEARANCE = 0.008
/** Pieces that sit side by side (they share a stretch of height) need more air, so they never read as touching. */
internal const val SIDE_CLEARANCE = 0.03

/** What the creative draws for one piece of copy: the ink of a text, the button of a CTA, the box of the logo or badge. */
private class Piece(val id: String, val bounds: Box, val isBadge: Boolean)

/** The pairs of text, button, logo and badge of [doc] that are closer than the spacing rules allow, as sentences; empty when it is sound. */
internal fun overlapProblems(doc: CreativeDocument, ctx: RenderContext, format: Format): List<String> {
    val pieces = doc.layers.mapNotNull { layer ->
        when (layer) {
            is TextLayer, is CtaLayer -> Piece(layer.id, measureLayer(layer, ctx).bounds, false)
            is LogoLayer -> Piece(layer.id, Box(layer.x, layer.y, layer.width, layer.height), false)
            is BadgeLayer -> Piece(layer.id, Box(layer.x, layer.y, layer.width, layer.height), true)
            else -> null
        }
    }
    val found = mutableListOf<String>()
    for (i in pieces.indices) for (j in i + 1 until pieces.size) {
        val gap = separation(pieces[i].bounds, pieces[j].bounds)
        val u = minOf(format.width, format.height)
        val sideBySide = pieces[i].bounds.verticalOverlap(pieces[j].bounds) > 0.0
        val needed = when {
            pieces[i].isBadge || pieces[j].isBadge -> -OVERLAP_TOLERANCE
            sideBySide -> SIDE_CLEARANCE * u
            else -> CLEARANCE * u
        }
        if (gap < needed) found += "${pieces[i].id} and ${pieces[j].id} are ${"%.1f".format(Locale.ROOT, gap)} px apart"
    }
    return found
}

private fun Box.verticalOverlap(other: Box) = minOf(y + height, other.y + other.height) - maxOf(y, other.y)

/** The clear distance between two boxes along the axis that separates them best; negative by the shallower intrusion when they overlap. */
private fun separation(a: Box, b: Box): Double {
    val dx = maxOf(a.x, b.x) - minOf(a.x + a.width, b.x + b.width)
    val dy = maxOf(a.y, b.y) - minOf(a.y + a.height, b.y + b.height)
    return maxOf(dx, dy)
}
