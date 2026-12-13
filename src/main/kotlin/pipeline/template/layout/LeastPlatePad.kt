package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.Box
import kotlin.math.min
import kotlin.math.hypot
import kotlin.math.max

/** px: the padding a plate keeps round its logo on every side at the least, however little room the frame leaves. */
internal const val LEAST_PLATE_PAD_PX = 3.0

/** The share of the padding a design wants that a plate keeps on every side at the least. */
internal const val LEAST_PLATE_PAD_SHARE = 0.25

/** The least padding, in px, a plate keeps to the left and to the right of [logo]: the larger of [LEAST_PLATE_PAD_PX] and [LEAST_PLATE_PAD_SHARE] of the padding its design wants there, so that a logo never sits in its plate's corner. */
internal fun leastPlateReach(logo: Box): Double = max(LEAST_PLATE_PAD_PX, LEAST_PLATE_PAD_SHARE * plateReach(logo))

/** The least padding, in px, a plate keeps above and below [logo], on the same terms as [leastPlateReach]. */
internal fun leastPlatePadY(logo: Box): Double = max(LEAST_PLATE_PAD_PX, LEAST_PLATE_PAD_SHARE * platePadY(logo))

/** The distance between two boxes, 0 where they touch or overlap. */
private fun boxGap(a: Box, b: Box): Double {
    val dx = max(0.0, max(a.x - (b.x + b.width), b.x - (a.x + a.width)))
    val dy = max(0.0, max(a.y - (b.y + b.height), b.y - (a.y + a.height)))

    return hypot(dx, dy)
}

/**
 * The sentences of the plate that are true of [plate] drawn round [logo] where its padding on a side is under the least ([leastPlateReach], [leastPlatePadY]): the frame's edge
 * holds a side at [edge] from the frame's [width] by [height] ([PLATE_EDGE_NOTE]), a line of [words] or the button stands at [gap] from the plate ([PLATE_WORDS_NOTE]), or a box of
 * [products] does ([PLATE_PRODUCT_NOTE]). A side under the least that none of these holds is told nothing, since no sentence is true of it.
 */
internal fun underLeastNotes(
    plate: Box,
    logo: Box,
    width: Double,
    height: Double,
    edge: Double,
    gap: Double,
    words: List<Box>,
    products: List<Box>
): List<String> {
    val reach = leastPlateReach(logo)
    val padY = leastPlatePadY(logo)
    val sides = listOf(
        Triple(logo.x - plate.x, reach, plate.x),
        Triple(logo.y - plate.y, padY, plate.y),
        Triple(plate.x + plate.width - logo.x - logo.width, reach, width - plate.x - plate.width),
        Triple(plate.y + plate.height - logo.y - logo.height, padY, height - plate.y - plate.height)
    ).filter { (pad, least, _) -> pad < least - SAME }
    val atEdge = sides.any { (_, _, away) -> away <= edge + PLATE_TOLERANCE }
    val nearWord = sides.isNotEmpty() && words.any { boxGap(plate, it) < gap + PLATE_TOLERANCE }
    val nearProduct = sides.isNotEmpty() && products.any { boxGap(plate, it) < gap + PLATE_TOLERANCE }

    return listOfNotNull(
        PLATE_EDGE_NOTE.takeIf { atEdge },
        PLATE_WORDS_NOTE.takeIf { nearWord },
        PLATE_PRODUCT_NOTE.takeIf { nearProduct }
    )
}

/** The gap from the plate of [this] to its button, or null where it has no plate or no button. */
internal fun CreativeDocument.plateButtonGap(): Double? {
    val plate = layers.firstOrNull { it.slot == "logo-plate" }?.boxed() ?: return null
    val button = layers.firstOrNull { it is Layer.Cta }?.boxed() ?: return null

    return boxGap(plate, button)
}

/**
 * Whether [now] has its plate nearer its button than the gap a plate keeps from the words ([plateWordsGap]) and nearer than it stood in [was]: a change that brings the
 * plate to the button under that gap. A plate that stood nearer in [was] and stands no nearer is not brought nearer.
 */
internal fun plateBroughtToButton(was: CreativeDocument, now: CreativeDocument): Boolean {
    val after = now.plateButtonGap() ?: return false
    val before = was.plateButtonGap() ?: return false
    val floor = plateWordsGap(min(now.artboard.width, now.artboard.height).toDouble())

    return after < floor - PLATE_TOLERANCE && after < before - SAME
}
