package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.product.PRODUCT_BREAKOUT
import kotlin.math.min

/**
 * The box a document's recorded product reach (the origin's productReach) is honored as: where it lies inside
 * the [window] grown by [PRODUCT_BREAKOUT] of the artboard's short side on every side, and inside the [artboard]. A recorded reach beyond that is cut down to
 * it, so that a stored document cannot widen the rules it is judged by. Null for none, or when none of it is left.
 */
internal fun honoredReach(recorded: Box?, window: Box, artboard: Box): Box? {
    if (recorded == null)
        return null

    val grow = PRODUCT_BREAKOUT * min(artboard.width, artboard.height)
    val grown = Box(
        x = window.x - grow,
        y = window.y - grow,
        width = window.width + 2 * grow,
        height = window.height + 2 * grow
    )

    return intersection(recorded, grown)?.let { intersection(it, artboard) }
}
