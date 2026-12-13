package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Seam
import io.github.clacy44.creative.pipeline.template.plan.model.SeamBulge
import io.github.clacy44.creative.pipeline.template.plan.model.SeamDepth
import io.github.clacy44.creative.pipeline.template.plan.model.SeamRise
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.Under
import io.github.clacy44.creative.pipeline.template.plan.rules.ridesSeam
import io.github.clacy44.creative.pipeline.template.plan.rules.underArea
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.seam.GHOST_BAND_SHARE
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import io.github.clacy44.creative.pipeline.template.seam.SeamBulgeKind
import io.github.clacy44.creative.pipeline.template.seam.SeamEnd
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import io.github.clacy44.creative.pipeline.template.seam.SeamSpec
import java.util.Locale
import kotlin.math.abs

/** A percent as a share. */
private const val PERCENT = 100.0

/** The height of an arc seam over its chord, for each depth word. */
private fun SeamDepth.sagitta(): Double = when (this) {
    SeamDepth.SHALLOW -> 0.06
    SeamDepth.REGULAR -> 0.12
    SeamDepth.DEEP -> 0.18
}

/** The thickness of a thin band, as a share of the artboard's short side, in the square, portrait and landscape classes. */
private const val THIN_BAND = 0.04

/** The thickness of a regular band, as a share of the artboard's short side, in the square, portrait and landscape classes. */
private const val REGULAR_BAND = 0.12

/** The thickness of a wide band, as a share of the artboard's short side, in the square, portrait and landscape classes. */
private const val WIDE_BAND = 0.24

/** How much thicker the bands of the tall, the skyscraper and the wide banner are than those of the square classes. */
private const val UPRIGHT_BAND_SCALE = 1.25

/** How much thicker the bands of the strip are than those of the square classes: its wide band is 0.45 of its height. */
private const val STRIP_BAND_SCALE = 1.875

/** How much a band of [this] class is scaled from the thickness of the square classes. */
private fun AspectClass.bandScale(): Double = when (this) {
    AspectClass.STRIP -> STRIP_BAND_SCALE
    AspectClass.TALL, AspectClass.SKYSCRAPER, AspectClass.WIDE -> UPRIGHT_BAND_SCALE
    else -> 1.0
}

/**
 * Whether [thickness], a thickness written for a band, is that of the thin weight in some class: a band of the thin weight is a rule
 * line, which the builder draws along its whole seam or not at all (RiderThinning.kt).
 */
internal fun isThinBand(thickness: String): Boolean {
    val share = thickness.removeSuffix("u").toDoubleOrNull() ?: return false

    return AspectClass.entries.any { abs(share - THIN_BAND * it.bandScale()) < THIN_TOLERANCE }
}

/** How far a written thickness may differ from the thin one, as a share of the short side: the writer keeps four decimals. */
private const val THIN_TOLERANCE = 0.00006

/** The thickness of a rider's band in [shape], as a length (Length.kt), for each weight word. */
private fun RiderWeight.thickness(shape: AspectClass): String {
    val base = when (this) {
        RiderWeight.THIN -> THIN_BAND
        RiderWeight.REGULAR -> REGULAR_BAND
        RiderWeight.WIDE -> WIDE_BAND
    }

    return "%.4fu".format(Locale.ROOT, base * shape.bandScale())
}

/** The thickness of a ghost in [shape]: [GHOST_BAND_SHARE] of the band of the same weight. */
private fun RiderWeight.ghostThickness(shape: AspectClass): String =
    "%.4fu".format(Locale.ROOT, GHOST_BAND_SHARE * thickness(shape).removeSuffix("u").toDouble())

/** The thickness written for an outline, which has a hairline of its own that the builder computes (it ignores this). */
private const val OUTLINE_THICKNESS = "0.006u"

private fun SeamShape.kind(): SeamKind = when (this) {
    SeamShape.STRAIGHT -> SeamKind.STRAIGHT
    SeamShape.DIAGONAL -> SeamKind.DIAGONAL
    SeamShape.ARC -> SeamKind.ARC
}

private fun SeamRise.end(): SeamEnd = when (this) {
    SeamRise.START -> SeamEnd.START
    SeamRise.END -> SeamEnd.END
}

private fun SeamBulge.kind(): SeamBulgeKind = when (this) {
    SeamBulge.IN -> SeamBulgeKind.IN
    SeamBulge.OUT -> SeamBulgeKind.OUT
}

private fun RiderKind.shape(): RiderShape = when (this) {
    RiderKind.BAND -> RiderShape.BAND
    RiderKind.GHOST -> RiderShape.GHOST
    RiderKind.OUTLINE -> RiderShape.OUTLINE
    RiderKind.ECHO -> RiderShape.ECHO
    RiderKind.SWATH -> RiderShape.SWATH
    RiderKind.DOTS -> RiderShape.DOTS
}

private fun RiderSide.place(): RiderPlace = when (this) {
    RiderSide.PHOTO -> RiderPlace.PHOTO
    RiderSide.GROUND -> RiderPlace.GROUND
    RiderSide.ACROSS -> RiderPlace.ACROSS
    RiderSide.CORNER -> RiderPlace.CORNER
}

/**
 * The seam of [layout] as the template writes it, or null for a shape with neither a seam nor a rider. The wedge between
 * the picture's edge and the seam is filled with the ground, the color the words sit on: the role under the text area,
 * or the shape's background when the words are not on a color. A shape with riders and no seam of its own gets a
 * straight one, which draws no wedge. A rider has no cells and no lengths of its own: its place and length are shares
 * of the seam, its thickness follows its weight (an outline's is always a hairline), and its slot is "rider-" and its number, one from the first. The
 * circle button rides the seam when the layout asks for it (ridesSeam). The seam is drawn when the layout is built, from
 * the picture's final box (layout/seam/SeamLayers.kt), so nothing here depends on the size.
 */
internal fun seamSpec(shape: AspectClass, layout: ShapeLayout): SeamSpec? {
    val seam = layout.seam

    if (seam == null && layout.riders.isEmpty())
        return null

    val under = underArea(shape.word, "text area", layout, layout.text.area)
    val ground = if (under is Under.Color) under.role else layout.background
    val plain = seam ?: Seam(SeamShape.STRAIGHT)

    return SeamSpec(
        shape = plain.shape.kind(),
        lean = plain.lean.toDouble(),
        rise = plain.rise.end(),
        bulge = plain.bulge.kind(),
        depth = if (plain.shape == SeamShape.ARC) plain.depth.sagitta() else 0.0,
        ground = brand(ground),
        riders = layout.riders.mapIndexed { i, rider -> riderSpec(shape, i + 1, rider) },
        discOnSeam = layout.ridesSeam()
    )
}

private fun riderSpec(shape: AspectClass, number: Int, rider: Rider) = RiderSpec(
    slot = "rider-$number",
    kind = rider.kind.shape(),
    side = rider.side.place(),
    at = rider.at / PERCENT,
    length = rider.length / PERCENT,
    thickness = when (rider.kind) {
        RiderKind.OUTLINE -> OUTLINE_THICKNESS
        RiderKind.GHOST -> rider.weight.ghostThickness(shape)
        else -> rider.weight.thickness(shape)
    },
    color = brand(rider.color),
    opacity = rider.opacity / PERCENT
)
