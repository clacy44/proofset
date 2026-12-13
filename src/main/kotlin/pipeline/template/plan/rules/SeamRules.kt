package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.layout.seam.DISC_MAX_SIZE
import io.github.clacy44.creative.pipeline.template.layout.seam.EdgeSide
import io.github.clacy44.creative.pipeline.template.layout.seam.INNER_EDGE_MIN
import io.github.clacy44.creative.pipeline.template.plan.concept.maskWord
import io.github.clacy44.creative.pipeline.template.plan.direct.model.MAX_RIDERS
import io.github.clacy44.creative.pipeline.template.plan.direct.model.MIN_RIDER_LENGTH
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.Seam
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.writtenShapes

/** The angles, in degrees, a diagonal seam of a plan may lean: a multiple of 6 from 6 to 36. */
val SEAM_LEANS: List<Int> = listOf(6, 12, 18, 24, 30, 36)

/** The sides each kind of rider may take, the kind's own side first. */
internal val sidesOfKind: Map<RiderKind, List<RiderSide>> = mapOf(
    RiderKind.BAND to listOf(RiderSide.PHOTO, RiderSide.GROUND),
    RiderKind.GHOST to listOf(RiderSide.PHOTO, RiderSide.GROUND),
    RiderKind.OUTLINE to listOf(RiderSide.ACROSS),
    RiderKind.ECHO to listOf(RiderSide.GROUND, RiderSide.PHOTO),
    RiderKind.SWATH to listOf(RiderSide.ACROSS, RiderSide.PHOTO, RiderSide.CORNER),
    RiderKind.DOTS to listOf(RiderSide.GROUND, RiderSide.PHOTO, RiderSide.CORNER)
)

/** The most a place, a length or an opacity is, in percent. */
private const val PERCENT = 100

/** The least unit, in pixels, that some size of a class must have for a disc to ride its seam. */
private const val DISC_MIN_UNIT = 480

/** The kinds of rider that lie along a seam and so need one; a swath and dots do not. */
internal val kindsNeedingSeam: Set<RiderKind> = setOf(RiderKind.BAND, RiderKind.GHOST, RiderKind.OUTLINE, RiderKind.ECHO)

/**
 * True when the circle button of [this] is asked to ride the seam: the shape has a seam, and its button is a circle of
 * its own that straddles the picture. The builder then sets the button's center on the seam (DiscOnSeam.kt).
 */
internal fun ShapeLayout.ridesSeam(): Boolean = seam != null && button.straddle && button.shape == ButtonShape.CIRCLE && button.area != null

/**
 * The sentences for the seam and the riders of every shape [plan] writes, each starting with the shape's word and naming
 * the field. A seam, or a rider, needs a picture without a mask, and the picture must have an inner edge to lie on: one
 * side of its window, or two that face each other, inside the artboard (the builder draws nothing else, SeamEdge.kt).
 * The lean is 0 unless the seam is diagonal, and then one of [SEAM_LEANS]; a rider takes only the sides its kind does
 * ([sidesOfKind]), a kind of [kindsNeedingSeam] needs the shape to have a seam, at the most [MAX_RIDERS] riders ride, and
 * their place, length and opacity keep to their ranges. A circle button that rides the seam must share cells with the
 * picture's first inner edge, its area's shorter side may be at most a fifth of the unit at the shape's nominal format,
 * and the shape must have a size with a unit of 480 pixels or more. Empty for a shape with neither.
 */
internal fun seamProblems(plan: LayoutPlan): List<String> = buildList {
    for (shape in writtenShapes(plan))
        addAll(shapeSeamProblems(shape, checkNotNull(plan.layouts[shape])))
}

private fun shapeSeamProblems(shape: AspectClass, layout: ShapeLayout): List<String> = buildList {
    val where = shape.word
    val seam = layout.seam

    if (seam == null && layout.riders.isEmpty())
        return@buildList

    if (seam != null)
        addAll(leanProblems(where, seam))

    if (layout.riders.size > MAX_RIDERS)
        add("$where riders: has ${layout.riders.size}; use at most $MAX_RIDERS")

    // A list of thousands is refused above and not walked: its first MAX_RIDERS entries say enough.
    layout.riders.take(MAX_RIDERS).forEachIndexed { i, rider ->
        addAll(riderProblems("$where rider ${i + 1}", rider, seam != null))
    }
    addAll(windowProblems(where, layout))
    addAll(discSizeProblems(shape, layout))
}

private fun leanProblems(where: String, seam: Seam): List<String> = buildList {
    val shape = article(seam.shape.name.lowercase())

    if (seam.shape == SeamShape.DIAGONAL && seam.lean !in SEAM_LEANS)
        add("$where seam lean: ${seam.lean} is not allowed on a diagonal seam; use one of ${SEAM_LEANS.joinToString(", ")}")
    else if (seam.shape != SeamShape.DIAGONAL && seam.lean != 0)
        add("$where seam lean: ${seam.lean} is not allowed on $shape seam; use 0, or make the seam diagonal")
}

private fun riderProblems(where: String, rider: Rider, hasSeam: Boolean): List<String> = buildList {
    val kind = rider.kind.called()
    val sides = sidesOfKind.getValue(rider.kind)
    val allowed = sides.joinToString(" or ") { it.name.lowercase() }

    if (rider.side !in sides)
        add("$where side: $kind may lie on $allowed, not ${rider.side.name.lowercase()}")

    if (rider.kind in kindsNeedingSeam && !hasSeam)
        add("$where kind: $kind needs a seam and this shape has none; give the shape a seam (a straight one will do), or use a swath or dots")

    range(where, "at", rider.at, 0, PERCENT)
    range(where, "length", rider.length, MIN_RIDER_LENGTH, PERCENT)
    range(where, "opacity", rider.opacity, MIN_OPACITY, PERCENT)
}

/** [word] with its indefinite article: "a band", "an outline". */
private fun article(word: String): String = if (word.first() in "aeiou") "an $word" else "a $word"

/** The kind of rider as a sentence names it: with its article, and dots without one. */
private fun RiderKind.called(): String = if (this == RiderKind.DOTS) "dots" else article(name.lowercase())

private fun MutableList<String>.range(where: String, field: String, value: Int, min: Int, max: Int) {
    if (value in min..max)
        return

    val size = if (value < min) "small" else "large"
    add("$where $field: $value is too $size; use a whole number from $min to $max")
}

/**
 * Why the picture of [layout] has no window the seam and the riders can be drawn along; the disc's place too. Corner marks lie at
 * the artboard's corners and need no window: a layout with no seam and only corner marks has no problem here.
 */
private fun windowProblems(where: String, layout: ShapeLayout): List<String> {
    if (layout.seam == null && layout.riders.all { it.side == RiderSide.CORNER })
        return emptyList()

    val what = if (layout.seam != null) "seam" else "riders"
    val picture = layout.picture

    if (picture == null)
        return listOf("$where $what: this shape has no picture to lay it on; give the shape a picture, or leave the seam and the riders out")

    if (picture.mask != PictureMask.NONE)
        return listOf("$where $what: the picture's mask is ${picture.mask.maskWord()} and a masked window's edge is its mask; use the mask none")

    val edges = innerEdges(picture.area)
    val sides = edges.keys
    val facing = sides == setOf(EdgeSide.LEFT, EdgeSide.RIGHT) || sides == setOf(EdgeSide.TOP, EdgeSide.BOTTOM)
    val names = sides.joinToString(", ") { it.name.lowercase() }

    return when {
        edges.isEmpty() ->
            listOf("$where $what: the picture reaches all four sides of the artboard, so it has no edge to lay it on; keep one side of the picture inside the artboard")
        edges.size > 1 && !facing ->
            listOf("$where $what: the picture has ${edges.size} inner edges ($names); a seam lies on one, or on two that face each other, so let the picture reach the artboard's border on the others")
        else -> discProblems(where, layout, edges.entries.first())
    }
}

/** Why the circle button that rides the seam of [layout] does not lie on [edge], the picture's first inner edge. */
private fun discProblems(where: String, layout: ShapeLayout, edge: Map.Entry<EdgeSide, Int>): List<String> {
    val button = layout.button.area

    if (!layout.ridesSeam() || button == null || button.shares(edgeCells(edge.key, edge.value)))
        return emptyList()

    return listOf("$where button: its circle rides the seam and its area shares no cell with the picture's ${edge.key.name.lowercase()} edge; move its area so that it lies on that edge")
}

/**
 * Why the circle button that rides the seam of [layout] is too large, or has no size of [shape] to ride in: its area's
 * shorter side, at the nominal format of the shape, is more than [DISC_MAX_SIZE] of the unit, or every built-in format
 * of the shape has a unit under [DISC_MIN_UNIT] pixels. Empty for a button that does not ride the seam.
 */
private fun discSizeProblems(shape: AspectClass, layout: ShapeLayout): List<String> = buildList {
    val area = layout.button.area

    if (!layout.ridesSeam() || area == null)
        return@buildList

    val formats = builtInFormats().filter { aspectClassOf(it) == shape }
    val nominal = formats.first()
    val unit = minOf(nominal.width, nominal.height)
    val shorter = minOf(area.w * nominal.width, area.h * nominal.height) / GRID.toDouble()

    if (shorter > DISC_MAX_SIZE * unit)
        add("${shape.word} button: a disc on the seam is at most a fifth of the short side")

    if (formats.all { minOf(it.width, it.height) < DISC_MIN_UNIT })
        add("${shape.word} button: no size of this class is large enough for a disc on the seam; place it in the column")
}

/**
 * The inner edges of a picture window, side by side with the cell line each lies on, in the order the builder takes them:
 * left, right, top, bottom (SeamEdge.kt). [area] is clipped to the artboard; a side is an inner edge when it lies more
 * than [INNER_EDGE_MIN] of the artboard's extent from the border. Empty for a window that is not on the artboard.
 */
private fun innerEdges(area: Area): Map<EdgeSide, Int> {
    val left = maxOf(area.x.toLong(), 0L)
    val top = maxOf(area.y.toLong(), 0L)
    val right = minOf(area.x.toLong() + area.w, GRID.toLong())
    val bottom = minOf(area.y.toLong() + area.h, GRID.toLong())

    if (right <= left || bottom <= top)
        return emptyMap()

    return buildMap {
        if (left > INNER_EDGE_MIN * GRID)
            put(EdgeSide.LEFT, left.toInt())

        if (right < GRID - INNER_EDGE_MIN * GRID)
            put(EdgeSide.RIGHT, right.toInt())

        if (top > INNER_EDGE_MIN * GRID)
            put(EdgeSide.TOP, top.toInt())

        if (bottom < GRID - INNER_EDGE_MIN * GRID)
            put(EdgeSide.BOTTOM, bottom.toInt())
    }
}

/** The two rows or columns of cells on either side of the cell line [at] that [side] lies on. */
private fun edgeCells(side: EdgeSide, at: Int): Area = when (side) {
    EdgeSide.LEFT, EdgeSide.RIGHT -> Area(at - 1, 0, 2, GRID)
    EdgeSide.TOP, EdgeSide.BOTTOM -> Area(0, at - 1, GRID, 2)
}
