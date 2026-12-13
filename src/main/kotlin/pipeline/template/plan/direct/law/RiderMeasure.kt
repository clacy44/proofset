package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.layout.Frame
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.layout.intersect
import io.github.clacy44.creative.pipeline.template.layout.overlaps
import io.github.clacy44.creative.pipeline.template.layout.seam.SeamLine
import io.github.clacy44.creative.pipeline.template.layout.seam.seamEdges
import io.github.clacy44.creative.pipeline.template.plan.compiler.seamSpec
import io.github.clacy44.creative.pipeline.template.plan.compiler.storyShapeOf
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import io.github.clacy44.creative.pipeline.template.seam.SeamSpec

/**
 * How far a dot or a stroke of paint keeps from the words, the button, the logo, the badge and the product, as a share of the
 * short side.
 */
internal const val KEEP_OFF = 0.01

/** The columns the logo takes of a roomy class, at the most. */
private const val LOGO_COLUMNS = 4

/** The rows the logo takes of a roomy class, at the most. */
private const val LOGO_ROWS = 2

/**
 * The share of a picture window's width and of its height, on each side, that the product is taken to leave free: the laws
 * do not know the picture, and the product stands in the middle of its window (the engine centers it, and fits a located
 * subject clear of the seam), so its box is the middle of the window. The builder takes out a part that meets the real
 * product (MarkProductClear.kt); this keeps that from being the plan's only answer.
 */
private const val PRODUCT_INSET = 0.30

/**
 * The cells of the logo of [shape] in [layout]: its corner of the artboard, the whole height of its columns in a banner,
 * else a few cells.
 */
private fun logoCells(shape: AspectClass, layout: ShapeLayout): Area {
    val banner = shape == AspectClass.WIDE || shape == AspectClass.STRIP

    val columns = when (shape) {
        AspectClass.WIDE -> WIDE_TEXT_X
        AspectClass.STRIP -> STRIP_TEXT_X
        else -> LOGO_COLUMNS
    }

    val rows = if (banner) GRID else LOGO_ROWS
    val atEnd = layout.logo.place == LogoCorner.TOP_RIGHT || layout.logo.place == LogoCorner.BOTTOM_RIGHT
    val atBottom = layout.logo.place == LogoCorner.BOTTOM_LEFT || layout.logo.place == LogoCorner.BOTTOM_RIGHT

    return Area(if (atEnd) GRID - columns else 0, if (atBottom) GRID - rows else 0, columns, rows)
}

private fun Area.boxIn(frame: Frame): Box =
    Box(x * frame.width / GRID, y * frame.height / GRID, w * frame.width / GRID, h * frame.height / GRID)

/** The boxes, at [frame], that dots and paint keep clear of: the words, the legal line, the button, the badge and the logo. */
private fun keptClear(shape: AspectClass, layout: ShapeLayout, frame: Frame): List<Box> {
    val areas = listOfNotNull(layout.text.area, layout.legal.area, layout.button.area, layout.badge?.area, logoCells(shape, layout))

    return areas.map { it.boxIn(frame) }
}

/** The middle of [window], where the product is taken to stand ([PRODUCT_INSET]). */
private fun productIn(window: Box): Box = Box(
    x = window.x + PRODUCT_INSET * window.width,
    y = window.y + PRODUCT_INSET * window.height,
    width = window.width * (1 - 2 * PRODUCT_INSET),
    height = window.height * (1 - 2 * PRODUCT_INSET)
)

/**
 * What one built-in size of a class says of a rider: its frame, the seam line it rides, the boxes to keep clear of, the part
 * of the photograph's window on the artboard, the box the product is taken to stand in, and its spec.
 */
internal class Measure(
    val frame: Frame,
    val line: SeamLine,
    val clear: List<Box>,
    val window: Box,
    val product: Box,
    val rider: RiderSpec
) {

    fun meets(box: Box, margin: Double = KEEP_OFF * frame.u): Boolean = clear.any { box.overlaps(it, margin) }

    fun coversProduct(box: Box): Boolean = box.overlaps(product, KEEP_OFF * frame.u)
}

/**
 * The layout of [shape] as the product builds it at [format]: the tall layout's story where the format is a story
 * ([storyShapeOf]), else [layout]; null for a story that keeps the virtual frame, which has no layout of its own to measure.
 */
private fun laidOutAt(format: Format, shape: AspectClass, layout: ShapeLayout): ShapeLayout? =
    if (shape == AspectClass.TALL && format.safeArea != null) storyShapeOf(layout) else layout

/**
 * The measure at [format] of a rider with [spec]. The layout of a story is the one the product builds there: the tall
 * layout's story ([storyShapeOf]), which has its own rows for the words; a story that keeps the virtual frame has none to
 * measure (it is laid out as the square class, whose sizes are measured).
 */
private fun measureAt(format: Format, shape: AspectClass, layout: ShapeLayout, spec: SeamSpec): Measure? {
    val laidOut = laidOutAt(format, shape, layout) ?: return null
    val window = laidOut.picture?.area ?: return null
    val frame = frameOf(format)
    val box = intersect(Box(0.0, 0.0, frame.width, frame.height), window.boxIn(frame)) ?: return null
    val edge = seamEdges(box, frame.width, frame.height).firstOrNull() ?: return null

    return Measure(frame, SeamLine(edge, spec), keptClear(shape, laidOut, frame), box, productIn(box), spec.riders.single())
}

/** The measures of [rider] at every built-in size of [shape], on the photograph of [layout]; a size with no seam to ride is left out. */
internal fun measures(shape: AspectClass, layout: ShapeLayout, rider: Rider): List<Measure> {
    val word = shape.word
    val spec = checkNotNull(seamSpec(shape, layout.copy(riders = listOf(rider)))) { "no seam for the $word" }

    return builtInFormats().filter { aspectClassOf(it) == shape }.mapNotNull { measureAt(it, shape, layout, spec) }
}

/**
 * The product's width, as a share of the short side, that a corner mark takes it to have: a pack shot's or a bottle's, a
 * little over the 0.32 the photograph kind measures.
 */
private const val CORNER_PRODUCT_WIDTH = 0.34

/**
 * The product's height, as a share of the short side, that a corner mark takes it to have: a little over the 0.56 the
 * photograph kind measures.
 */
private const val CORNER_PRODUCT_HEIGHT = 0.58

/**
 * How far below the middle of its window the product stands, as a share of the short side: the located subject of a
 * photograph stands low in it.
 */
private const val CORNER_PRODUCT_DROP = 0.04

/**
 * The box a corner mark takes the product to stand in at [window]: as large as the photograph kind draws it at the sizes
 * measured (about a third of the short side wide and a little over half of it high), centered in the window and a little low,
 * and no larger than the window. A product cut out over its backdrop fills more of the window, so the builder takes a mark out
 * where it meets that one (CornerLayers.kt); the plan serves both kinds.
 */
internal fun cornerProductIn(window: Box, frame: Frame): Box {
    val width = minOf(window.width, CORNER_PRODUCT_WIDTH * frame.u)
    val height = minOf(window.height, CORNER_PRODUCT_HEIGHT * frame.u)
    val x = window.x + (window.width - width) / 2
    val y = (window.y + (window.height - height) / 2 + CORNER_PRODUCT_DROP * frame.u).coerceIn(window.y, window.y + window.height - height)

    return Box(x, y, width, height)
}

/**
 * What one built-in size of a class says of a corner mark: its frame, the boxes to keep clear of (the words, the legal line,
 * the button, the badge and the logo, each cut to the frame's safe area, where the engine sets them), and the box the product
 * is taken to stand in, null where the layout has no picture. The laws have no content, so a text box is its area of cells; the
 * legal line and the others stand inside the safe area as built, which a side class's areas, reaching to the artboard's edge, do not.
 */
internal class CornerMeasure(
    val frame: Frame,
    val clear: List<Box>,
    val product: Box?
)

/**
 * The corner measures of a mark on [layout], the layout of [shape] as it is drawn (the photograph where the placement puts
 * it), at every built-in size of [shape].
 */
internal fun cornerMeasures(shape: AspectClass, layout: ShapeLayout): List<CornerMeasure> =
    builtInFormats().filter { aspectClassOf(it) == shape }.mapNotNull { format ->
        val laidOut = laidOutAt(format, shape, layout) ?: return@mapNotNull null
        val frame = frameOf(format)
        val artboard = Box(0.0, 0.0, frame.width, frame.height)
        val window = laidOut.picture?.area?.boxIn(frame)?.let { intersect(artboard, it) }

        CornerMeasure(
            frame = frame,
            clear = keptClear(shape, laidOut, frame).mapNotNull { intersect(it, frame.safe) },
            product = window?.let { cornerProductIn(it, frame) }
        )
    }
