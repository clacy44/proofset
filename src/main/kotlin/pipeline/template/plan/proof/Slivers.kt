package io.github.clacy44.creative.pipeline.template.plan.proof

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.plan.compiler.slantPoints
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Finding
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.nameOf
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A leftover is thin (R6a) when it is under this share of the artboard's short side thick by the map's measure. 0.045
 * is the midpoint, rounded down to half a percent, of the thickest needle that must be refused (Golden Slant,
 * skyscraper: 3.44%, 6 px of 160) and the thinnest leftover 2 cells long or more among the designs that must pass (the
 * built-in orbit plan before the new words, tall 1080x1920, row 0, columns 6 to 9: 5.72%).
 */
const val SLIVER_MAX_THICKNESS = 0.045

/**
 * A thin leftover is refused (R6a) when the longer side of its bounding box is at least this many cells of the
 * artboard's grid: a thin speck is not a strip.
 */
const val SLIVER_MIN_LENGTH = 2.0

/**
 * The regions that are what a panel leaves of the background and of the photograph: a panel's own shape, a stripe or a
 * ring drawn on purpose, is a design and not a leftover.
 */
private val leftoverNames = setOf("the background", "the photograph")

/**
 * One thin leftover of one size (R6a): the [region] and the artboard's [short] side in pixels, which the sentence gives
 * it in. [onSlant] is true when a panel that lies beside the strip is a slantUp or slantDown, whose top edge alone
 * slants (the sentence then says so).
 */
internal class SliverMeasure(
    val shape: AspectClass,
    val where: String,
    val short: Int,
    val region: Region,
    val onSlant: Boolean = false
) {
    val what: String = region.what
    val thickness: Double = region.thickness
    val length: Double = region.length
}

/**
 * The thin leftovers of [document] (R6a), of every length: the regions of the background or of the photograph under
 * [SLIVER_MAX_THICKNESS] thick. The map is built once, here.
 */
internal fun sliverMeasures(
    document: CreativeDocument,
    window: HeroWindow?,
    tokens: BrandTokens,
    shape: AspectClass,
    where: String
): List<SliverMeasure> {
    val short = min(document.artboard.width, document.artboard.height)
    val slants = document.layers
        .filterIsInstance<Layer.Shape>()
        .filter { it.isSlant() }
        .map { nameOf(it) }
        .toSet()

    return regionMap(document, window, tokens)
        .filter { it.what in leftoverNames && it.thickness < SLIVER_MAX_THICKNESS }
        .map { region ->
            SliverMeasure(
                shape = shape,
                where = where,
                short = short,
                region = region,
                onSlant = region.between.any { it in slants }
            )
        }
}

/** Whether the layer is what a slantUp or a slantDown compiles to: a polygon with the points of [slantPoints]. */
private fun Layer.Shape.isSlant(): Boolean =
    shape == ShapeKind.POLYGON &&
        points.isNotEmpty() &&
        points in listOf(PanelShape.SLANT_UP, PanelShape.SLANT_DOWN).map { slantPoints(it) }

/**
 * What a thin-strip sentence adds when a slantUp or a slantDown lies beside the strip: which edge such a shape slants,
 * and the shapes that end a block above the photograph.
 */
private const val SLANT_HINT = "; a slantUp or slantDown slants only its top edge: " +
    "for a block that lies above the photograph use cornerTopLeft or cornerTopRight instead, " +
    "and for one below it lay the slant, or a cornerBottomLeft or cornerBottomRight, " +
    "inside the photograph's last rows"

/**
 * The finding of R6a for each shape: the thinnest of the thin leftovers that are [SLIVER_MIN_LENGTH] cells long or more
 * in the shape's sizes (the first size of a tie), with where it lies in the grid, what lies on either side of it and
 * the thickness, in pixels, at which it would no longer be thin.
 */
internal fun sliverFindings(measures: List<SliverMeasure>): List<Finding> =
    measures
        .filter { it.length >= SLIVER_MIN_LENGTH }
        .groupBy { it.shape }
        .map { (shape, strips) ->
            val thinnest = strips.minBy { it.thickness }
            val region = thinnest.region
            val sides = region.between + List(2 - region.between.size) { "the edge of the artboard" }
            val firstRow = region.rows.first
            val lastRow = region.rows.last
            val firstColumn = region.columns.first
            val lastColumn = region.columns.last
            val rows = if (firstRow == lastRow) "row $firstRow" else "rows $firstRow to $lastRow"
            val columns = if (firstColumn == lastColumn) {
                "column $firstColumn"
            } else {
                "columns $firstColumn to $lastColumn"
            }
            val thin = (thinnest.thickness * thinnest.short).roundToInt()
            val wide = ceil(SLIVER_MAX_THICKNESS * thinnest.short).toInt()
            val hint = if (thinnest.onSlant) SLANT_HINT else ""

            Finding(
                kind = Kind.SLIVER,
                shape = shape,
                label = null,
                sentence = "${shape.word} (${thinnest.where}): a strip of ${thinnest.what} $thin px thin " +
                    "shows between ${sides[0]} and ${sides[1]} in $rows, $columns; " +
                    "close the gap or widen it to at least $wide px" + hint
            )
        }
