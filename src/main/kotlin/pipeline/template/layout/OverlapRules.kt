package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.turnedAbout
import java.util.Locale

private const val OVERLAP_TOLERANCE = 1.5

/**
 * Two pieces of copy must stay this far apart (a fraction of u); a badge only must not overlap, by more than the
 * tolerance.
 */
internal const val CLEARANCE = 0.008

/** Pieces that sit side by side (they share a stretch of height) need more air, so they never read as touching. */
internal const val SIDE_CLEARANCE = 0.03

/**
 * How far apart two pieces are ([gap], negative by the shallower intrusion when they overlap) and how far apart the
 * rules keep them ([needed]).
 */
internal class Spacing(
    val gap: Double,
    val needed: Double
)

/**
 * The spacing of two pieces on an artboard whose shorter side is [u] px: the pieces of a side-by-side pair need
 * [SIDE_CLEARANCE], the rest [CLEARANCE], and a piece that is a badge ([badge]) only must not overlap by more than the
 * tolerance.
 */
internal fun spacingOf(a: Box, b: Box, u: Double, badge: Boolean = false): Spacing {
    val sideBySide = a.verticalOverlap(b) > 0.0

    val needed = when {
        badge -> -OVERLAP_TOLERANCE
        sideBySide -> SIDE_CLEARANCE * u
        else -> CLEARANCE * u
    }

    return Spacing(separation(a, b), needed)
}

/**
 * What the creative draws for one piece of copy: the ink of a text, the button of a CTA, the box of the logo or badge.
 */
private class Piece(
    val id: String,
    val bounds: Box,
    val isBadge: Boolean
)

/**
 * The pairs of text, button, logo and badge of [document] that are closer than the spacing rules allow, as sentences;
 * empty when it is sound.
 */
internal fun overlapProblems(document: CreativeDocument, renderContext: RenderContext, format: Format): List<String> {
    val pieces = document.layers.mapNotNull { layer ->
        when (layer) {
            is Layer.Text, is Layer.Cta -> Piece(
                id = layer.id,
                bounds = turnedAbout(measureLayer(layer, renderContext).bounds, layer),
                isBadge = false
            )
            is Layer.Logo -> {
                val bounds = Box(
                    x = layer.x,
                    y = layer.y,
                    width = layer.width,
                    height = layer.height
                )
                Piece(id = layer.id, bounds = bounds, isBadge = false)
            }
            is Layer.Badge -> {
                val bounds = Box(
                    x = layer.x,
                    y = layer.y,
                    width = layer.width,
                    height = layer.height
                )
                Piece(id = layer.id, bounds = bounds, isBadge = true)
            }
            else -> null
        }
    }

    val found = mutableListOf<String>()

    for (i in pieces.indices) {
        for (j in i + 1 until pieces.size) {
            val spacing = spacingOf(
                a = pieces[i].bounds,
                b = pieces[j].bounds,
                u = minOf(format.width, format.height).toDouble(),
                badge = pieces[i].isBadge || pieces[j].isBadge
            )

            if (spacing.gap < spacing.needed) {
                val apart = "%.1f".format(Locale.ROOT, spacing.gap)
                found += "${pieces[i].id} and ${pieces[j].id} are $apart px apart"
            }
        }
    }

    return found
}

private fun Box.verticalOverlap(other: Box) = minOf(y + height, other.y + other.height) - maxOf(y, other.y)

/**
 * The clear distance between two boxes along the axis that separates them best; negative by the shallower intrusion
 * when they overlap.
 */
private fun separation(a: Box, b: Box): Double {
    val dx = maxOf(a.x, b.x) - minOf(a.x + a.width, b.x + b.width)
    val dy = maxOf(a.y, b.y) - minOf(a.y + a.height, b.y + b.height)

    return maxOf(dx, dy)
}
