package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import io.github.clacy44.creative.pipeline.template.layout.CLEARANCE
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.wordLineBoxes
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import java.awt.geom.Area
import java.awt.geom.Rectangle2D
import kotlin.math.min

/**
 * How near a band or a ghost of the seam may come to a line of words, as a share of the artboard's short side: no rider lies
 * under a line of words or within this much of it.
 */
const val PICTURE_MIN_RIDER_WORDS_GAP = 0.03

/**
 * How near a band that lies flush with a straight seam may come to a line of words, as a share of the artboard's short side: the clearance the drawing keeps between
 * its devices and the words ([CLEARANCE]). The words stand at the layout's own gap from the seam, which is under [PICTURE_MIN_RIDER_WORDS_GAP] at several sizes: such a band is no nearer the words than the seam is.
 */
const val PICTURE_MIN_BAND_WORDS_GAP = CLEARANCE

/** Whether [rider], a band, lies flush with a straight seam as an upright rectangle: a band slanted with a diagonal seam, or bent with an arc, is not, and keeps [PICTURE_MIN_RIDER_WORDS_GAP]. */
private fun isFlushBand(rider: Layer.Shape): Boolean = rider.slot.orEmpty().endsWith("-band") && Area(outlineOf(rider)).isRectangular

/** The part of a seam's band or ghost, as one size draws it, that lies under a line of words or too near it: [rider] names its layer, [gap] is the share of the short side it keeps. */
internal class RiderWordsMeasure(
    val shape: AspectClass,
    val where: String,
    val rider: String,
    val gap: Double = PICTURE_MIN_RIDER_WORDS_GAP
)

/**
 * For each band or ghost layer of [document] (the slots "rider-N-band" and "rider-N-ghost") that lies under, or within
 * [PICTURE_MIN_BAND_WORDS_GAP] (a band flush with a straight seam) or [PICTURE_MIN_RIDER_WORDS_GAP] (any other) of the short side of, a line of words as the drawer sets it
 * ([wordLineBoxes], measured on the built document), one measure.
 */
internal fun riderWordsMeasures(
    document: CreativeDocument,
    shape: AspectClass,
    where: String,
    tokens: BrandTokens,
    fonts: FontRegistry
): List<RiderWordsMeasure> {
    val riders = document.layers.filterIsInstance<Layer.Shape>().filter { it.visible && isRiderBand(it) }

    if (riders.isEmpty())
        return emptyList()

    val artboard = artboardOf(document)
    val short = min(artboard.width, artboard.height)
    val words = wordLineBoxes(document, tokens, fonts)

    return riders.mapNotNull { rider ->
        val gap = if (isFlushBand(rider)) PICTURE_MIN_BAND_WORDS_GAP else PICTURE_MIN_RIDER_WORDS_GAP
        val outline = outlineOf(rider)

        RiderWordsMeasure(shape, where, nameOf(rider), gap).takeIf { words.any { outline.intersects(it.grownBy(gap * short)) } }
    }
}

private fun Box.grownBy(margin: Double) = Rectangle2D.Double(x - margin, y - margin, width + 2 * margin, height + 2 * margin)

/** Whether [layer] is the layer of a seam's band or ghost. */
internal fun isRiderBand(layer: Layer): Boolean = layer.slot?.let { riderBandName.matches(it) } == true

private val riderBandName = Regex("rider-\\d+-(band|ghost)")

/**
 * The finding for [measure], or null for none: it names the rider by its layer ("rider 1 band") so that the ladder mends that rider,
 * and says what to do about it, as the ladder does it: thin it, slide it, shorten it.
 */
internal fun riderWordsFinding(measure: RiderWordsMeasure): Finding =
    Finding(
        kind = Kind.WORDS_RIDER,
        shape = measure.shape,
        label = null,
        sentence = "${measure.shape.word} ${measure.rider} (${measure.where}): it lies under a line of words or within ${percent(measure.gap)}% of the short side of one; make it thinner, slide it along the seam off the words, or shorten it"
    )
