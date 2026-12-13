package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.LayoutBuilder
import io.github.clacy44.creative.pipeline.template.layout.contrastOn
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DEVICE_FLOOR
import io.github.clacy44.creative.pipeline.template.layout.PRODUCT_EDGE_BAND
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.GroundColors
import io.github.clacy44.creative.pipeline.template.plan.rules.subject
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import java.util.Locale

/** The corners a fan that asked for [asked] is tried at when its own does not hold: the opposite one first, then the other two. */
private fun otherCorners(asked: FrameCorner): List<FrameCorner> = listOf(asked.opposite) + (FrameCorner.entries - setOf(asked, asked.opposite))

/**
 * What in the way refuses a fan of dots, as the trace words it, or null where nothing does: a box of the words, the logo, the badge or the button, the product's band, or a part
 * already [placed].
 */
private fun LayoutBuilder.blockedBy(fan: List<CornerPart>, avoided: List<Box>, product: Box?, placed: List<CornerPart>): String? = fan.firstNotNullOfOrNull { dot ->
    when {
        avoided.any { dot.meets(it, 0.0) } -> "a box of the words, the logo, the badge or the button"
        product != null && dot.meets(product, PRODUCT_EDGE_BAND * frame.u) -> "the product's band"
        placed.any { dot.meets(it.box, 0.0) } -> "a part already placed"
        else -> null
    }
}

/**
 * Why the dots of [rider] in [boxes] do not read on the ground at [index], as the trace words it: a photograph whose colors are not known, or the least contrast found; null where
 * they read.
 */
private fun LayoutBuilder.groundCause(rider: RiderSpec, boxes: List<Box>, index: Int, ground: GroundColors): String? {
    val least = boxes.minOfOrNull { contrastOn(ground, rider.color, rider.opacity, index, it) ?: 0.0 } ?: return null

    if (least >= DEVICE_FLOOR)
        return null

    return if (boxes.any { ground.under(index, it).photograph }) "the photograph, whose colors are not known" else "a contrast of ${"%.2f".format(Locale.ROOT, least)} to 1"
}

/**
 * Whether the dots of [rider] drawn in [boxes] reach [DEVICE_FLOOR] against every color that can lie under them, among the layers before the one at [index] ([ground]):
 * false where a photograph whose colors the build does not know shows through, and where nothing is known of what lies there.
 */
private fun LayoutBuilder.readsOnGround(rider: RiderSpec, boxes: List<Box>, index: Int, ground: GroundColors): Boolean =
    boxes.all { box -> (contrastOn(ground, rider.color, rider.opacity, index, box) ?: 0.0) >= DEVICE_FLOOR }

/**
 * The fan of dots [rider] draws where its dots lie on a ground the build knows and reach [DEVICE_FLOOR] against it, or null where the fan it asked for already does
 * ([drawn], the boxes of its dots, at [index] among the layers; nothing to judge where none is drawn). Otherwise the fan is tried at the other corners, the opposite one
 * first, at each of [reaches] (the largest first): the first fan whose every dot keeps clear of [avoided] and of [product], meets no part of [placed] and reaches the floor
 * is taken, and the class [shape] says that it moved; a corner that [askedByOthers] (the corners the strokes of the other riders are drawn at) names is never tried, so that a
 * moved fan does not lie under or over another rider's stroke; where none is, no dots are drawn and a sentence says so. A fan is whole or it is not drawn, so a dot that meets
 * something refuses the corner. Every sentence is added to the builder's device notes.
 */
internal fun LayoutBuilder.dotsOnKnownGround(
    rider: RiderSpec,
    drawn: List<Box>,
    shape: AspectClass,
    reaches: List<Double>,
    index: Int,
    ground: GroundColors,
    avoided: List<Box>,
    product: Box?,
    placed: List<CornerPart>,
    askedByOthers: Set<FrameCorner>
): List<CornerPart>? {
    if (drawn.isNotEmpty() && readsOnGround(rider, drawn, index, ground))
        return null

    val asked = cornerAt(rider.at)
    val word = shape.subject
    options.cornerTrace?.add("${rider.slot} dots at the $asked corner do not read on the ground: ${groundCause(rider, drawn, index, ground) ?: "the fit left no dots there"}")

    val found = otherCorners(asked).filter { it !in askedByOthers }.firstNotNullOfOrNull { corner ->
        reaches.firstNotNullOfOrNull { reach ->
            val fan = dotsFanAt(corner, reach, frame)
            val cause = blockedBy(fan, avoided, product, placed) ?: groundCause(rider, fan.map { it.box }, index, ground)

            options.cornerTrace?.add("${rider.slot} dots at the $corner corner at ${"%.3f".format(Locale.ROOT, reach / frame.u)} ${cause?.let { "refused by $it" } ?: "fit"}")

            if (cause == null) corner to fan else null
        }
    }

    if (found == null) {
        deviceNotes += dotsGroundSentence(word)

        return emptyList()
    }

    deviceNotes += dotsMovedSentence(word, found.first, asked)

    return found.second
}
