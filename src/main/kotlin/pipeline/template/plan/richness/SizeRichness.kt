package io.github.clacy44.creative.pipeline.template.plan.richness

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MAX_EMPTY_BAND
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.artboardOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.bandMeasure
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowOf
import java.awt.geom.Area as ShapeArea
import java.awt.geom.Rectangle2D
import kotlin.math.min

/** The number of kinds that make the kinds term (K) whole. */
internal const val KINDS_FOR_FULL = 4

/** A device counts as crossing the window when this share of it or more lies in it and this share or more outside it. */
internal const val MIN_CROSSING_SHARE = 0.10

/** Two devices lie over one another when they overlap by this share of the smaller one's drawn area or more. */
internal const val MIN_LAYERED_SHARE = 0.05

/** A window that covers this share of the artboard or more leaves no outside to cross into. */
internal const val FULL_BLEED_SHARE = 0.95

/** How many devices drawn over a full-bleed picture, each a half crossing, make the crossing term whole. */
internal const val HALF_CROSSINGS_FOR_FULL = 4

/** How many crossing devices, and how many overlapping pairs, make their terms whole. */
internal const val DEVICES_FOR_FULL = 2

/** The headline is this many times the line under it or less: no contrast in size. */
internal const val CONTRAST_FLOOR = 1.5

/** From [CONTRAST_FLOOR] up, the size ratio that adds a whole contrast in size. */
internal const val CONTRAST_SPAN = 1.5

/** The share of the type contrast term that the headline's size against the line under it gives. */
internal const val CONTRAST_SIZE_SHARE = 0.6

/** The share of the type contrast term that an accent line or a second face gives. */
internal const val CONTRAST_STYLE_SHARE = 0.4

/** How far under a threshold a measure may fall and still count as meeting it: the rounding of a flattened outline. */
private const val EPSILON = 1e-9

private const val SUBHEADLINE_SLOT = "subheadline"
private const val EYEBROW_SLOT = "eyebrow"

/**
 * The five terms of one built size, each from 0 to 1 and kept in [terms]; [value] is
 * their weighted sum.
 */
internal class SizeRichness(
    val terms: Map<RichnessTerm, Double>
) {

    val value: Double = RichnessTerm.entries.sumOf { it.weight * terms.getValue(it) }
}

/** What a size that does not build is worth: nothing in any term. */
internal val UNBUILT_SIZE = SizeRichness(RichnessTerm.entries.associateWith { 0.0 })

/**
 * The richness of the built [document] of a size of class [shape] of [plan]: the kinds, crossing, layered, type
 * contrast and empty band terms. [where] names the size in the band measure's sentence. [artboard] is the part of the
 * document the layout is drawn on (the story's virtual frame, else the whole artboard), against which a picture window
 * is judged to leave no outside.
 */
internal fun sizeRichnessOf(
    document: CreativeDocument,
    plan: LayoutPlan,
    shape: AspectClass,
    where: String,
    artboard: Box = artboardOf(document)
): SizeRichness {
    val devices = devicesOf(document, plan, shape)
    val window = heroWindowOf(document, shape, where)
    val outline = window?.let { windowOutlineOf(it) }
    val hero = document.layers
        .filterIsInstance<Layer.Image>()
        .firstOrNull { it.slot in PICTURE_WINDOW_SLOTS && it.visible }
    val shaped = window != null && when (val layout = plan.layouts[shape]) {
        null -> hero?.mask != null
        else -> layout.picture?.mask?.let { it != PictureMask.NONE } == true
    }
    val kinds = buildSet {
        devices.forEach { add(it.kind) }

        if (hasBadge(document))
            add(LayerKind.BADGE)

        if (shaped)
            add(LayerKind.SHAPED_WINDOW)
    }

    return SizeRichness(
        mapOf(
            RichnessTerm.KINDS to min(1.0, kinds.size.toDouble() / KINDS_FOR_FULL),
            RichnessTerm.CROSSING to crossing(devices, outline, artboard),
            RichnessTerm.LAYERED to layered(devices),
            RichnessTerm.TYPE_CONTRAST to typeContrast(document),
            RichnessTerm.EMPTY_BAND to emptyBand(document, shape, where)
        )
    )
}

/** The outline of [window]: its mask, or its box when it has none. */
private fun windowOutlineOf(window: HeroWindow): ShapeArea {
    val box = window.window

    return ShapeArea(window.mask ?: Rectangle2D.Double(box.x, box.y, box.width, box.height))
}

/**
 * X: seen devices lying partly in and partly out of the window [outline], two making the term whole; 0 with no window.
 * When the window covers [FULL_BLEED_SHARE] of the [artboard] there is no outside, and a seen device drawn over the
 * picture counts as half a crossing, so that four make the term whole.
 */
private fun crossing(devices: List<Device>, outline: ShapeArea?, artboard: Box): Double {
    if (outline == null)
        return 0.0

    val ground = Rectangle2D.Double(artboard.x, artboard.y, artboard.width, artboard.height)
    val covered = areaOf(ShapeArea(outline).apply { intersect(ShapeArea(ground)) })

    if (covered >= FULL_BLEED_SHARE * areaOf(ground) - EPSILON)
        return min(devices.count { it.overPicture }, HALF_CROSSINGS_FOR_FULL).toDouble() / HALF_CROSSINGS_FOR_FULL

    val crossing = devices.count { device ->
        val inside = areaOf(ShapeArea(device.area).apply { intersect(outline) }) / device.size

        inside >= MIN_CROSSING_SHARE - EPSILON && 1.0 - inside >= MIN_CROSSING_SHARE - EPSILON
    }

    return min(crossing, DEVICES_FOR_FULL).toDouble() / DEVICES_FOR_FULL
}

/**
 * L: pairs of seen devices whose drawn areas overlap by [MIN_LAYERED_SHARE] of the smaller one's drawn area:
 * one device lies over another, whether or not it hides it. Two pairs make the term whole.
 */
private fun layered(devices: List<Device>): Double {
    val pairs = devices.indices.sumOf { i ->
        (i + 1 until devices.size).count { j ->
            val overlap = areaOf(ShapeArea(devices[i].drawn).apply { intersect(devices[j].drawn) })

            overlap >= MIN_LAYERED_SHARE * min(devices[i].drawnSize, devices[j].drawnSize) - EPSILON
        }
    }

    return min(pairs, DEVICES_FOR_FULL).toDouble() / DEVICES_FOR_FULL
}

/**
 * T: the headline's size against the subheadline's (the eyebrow's when there is no subheadline), 0.6 for a ratio of 3 or
 * more, and 0.4 for an accent line or a headline in another face than that line. With no line to compare with, only the
 * accent counts; with no headline the term is 0.
 */
private fun typeContrast(document: CreativeDocument): Double {
    val texts = document.layers.filterIsInstance<Layer.Text>().filter { it.visible }
    val headline = texts.firstOrNull { it.slot == HEADLINE_SLOT } ?: return 0.0
    val under = texts.firstOrNull { it.slot == SUBHEADLINE_SLOT } ?: texts.firstOrNull { it.slot == EYEBROW_SLOT }
    val ratio = under?.takeIf { it.fontSize > 0.0 }?.let { headline.fontSize / it.fontSize }
    val bySize = ratio?.let { ((it - CONTRAST_FLOOR) / CONTRAST_SPAN).coerceIn(0.0, 1.0) } ?: 0.0
    val byStyle = headline.accent != null || (under != null && under.font.family != headline.font.family)

    return CONTRAST_SIZE_SHARE * bySize + if (byStyle) CONTRAST_STYLE_SHARE else 0.0
}

/** E: 1 less the longest band of only color as a share of [PICTURE_MAX_EMPTY_BAND], from 0 to 1. */
private fun emptyBand(document: CreativeDocument, shape: AspectClass, where: String): Double =
    1.0 - min(1.0, bandMeasure(document, shape, where).share / PICTURE_MAX_EMPTY_BAND)
