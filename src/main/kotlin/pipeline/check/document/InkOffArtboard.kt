package io.github.clacy44.creative.pipeline.check.document

import io.github.clacy44.creative.pipeline.document.Artboard
import io.github.clacy44.creative.pipeline.render.Box

/**
 * Whether the ink [turned] (a text's bounds, turned about its layer's center) reaches past an edge of the [artboard] by more than the edge's tolerance: the one case in which
 * ink outside a text's box is a finding; ink that hangs past the box inside the artboard is judged by the spacing checks.
 */
internal fun inkOffArtboard(turned: Box, artboard: Artboard): Boolean {
    val pastTopLeft = turned.x < -EDGE_TOLERANCE_PX || turned.y < -EDGE_TOLERANCE_PX

    val pastBottomRight =
        turned.x + turned.width > artboard.width + EDGE_TOLERANCE_PX ||
        turned.y + turned.height > artboard.height + EDGE_TOLERANCE_PX

    return pastTopLeft || pastBottomRight
}
