package io.github.clacy44.creative.pipeline.template.plan

import io.github.clacy44.creative.pipeline.document.GradientStop
import io.github.clacy44.creative.pipeline.document.LinearFill
import io.github.clacy44.creative.pipeline.document.Point
import io.github.clacy44.creative.pipeline.document.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.FillSpec
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.StrokeSpec
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tan

// The decoration words of the plan language: shapes that a motif is made of (diagonal bands and corners at one angle, a
// triangle). Each is a panel like the older words, and compiles to one ShapeSpec drawn from box-relative points, so the
// editor shows and moves it as any shape. A texture mark compiles to many (PlanMarks.kt).

/**
 * A band's slant, as a share of the area's height, is at most this: a band flatter than that cannot be drawn at the
 * design's angle in its area.
 */
private const val MAX_BAND_RISE = 0.7

/**
 * The two leans: parallelograms with a level top and bottom whose sides lean; they follow the band rules of today
 * exactly.
 */
private val leanWords = setOf(PanelShape.LEAN_RIGHT, PanelShape.LEAN_LEFT)

private val bandWords = setOf(PanelShape.BAND_UP, PanelShape.BAND_DOWN, PanelShape.BAND_UP_OUTLINE, PanelShape.BAND_DOWN_OUTLINE) + leanWords

private val cornerWords = setOf(PanelShape.CORNER_TOP_LEFT, PanelShape.CORNER_TOP_RIGHT, PanelShape.CORNER_BOTTOM_LEFT, PanelShape.CORNER_BOTTOM_RIGHT)

private val fadeWords = setOf(
    PanelShape.FADE_FROM_TOP,
    PanelShape.FADE_FROM_BOTTOM,
    PanelShape.FADE_FROM_LEFT,
    PanelShape.FADE_FROM_RIGHT
)

private val outlineWords = setOf(
    PanelShape.RECT_OUTLINE,
    PanelShape.ROUNDED_OUTLINE,
    PanelShape.TRIANGLE_OUTLINE,
    PanelShape.BAND_UP_OUTLINE,
    PanelShape.BAND_DOWN_OUTLINE
)

/** The words that draw a line and no surface: they never count as covering the picture. */
private val lineWords = setOf(PanelShape.RING, PanelShape.ARCS) + outlineWords

/** The words that [decorShapes] compiles; every other word is compiled by the compiler itself. */
private val decorWords = buildSet {
    addAll(bandWords)
    addAll(cornerWords)
    addAll(fadeWords)
    addAll(outlineWords)
    addAll(MARK_WORDS)
    addAll(setOf(PanelShape.TRIANGLE, PanelShape.ARCS))
}

/** True for a word that [decorShapes] compiles. */
internal val PanelShape.isDecor: Boolean get() = this in decorWords

/** The band words: a parallelogram whose top and bottom edges slant at the design's angle. */
internal val PanelShape.isBand: Boolean get() = this in bandWords

/** The fade words: a rectangle that is solid at one edge and fades to nothing at the opposite one. */
internal val PanelShape.isFade: Boolean get() = this in fadeWords

/** The five outline words: the thin outline of a rect, a rounded rect, a triangle or a band, with nothing inside it. */
internal val PanelShape.isOutline: Boolean get() = this in outlineWords

/** The words that draw only a line, as a ring does; a panel of one never counts as covering the picture. */
internal val PanelShape.isLine: Boolean get() = this in lineWords

/** The word as the plan writes it. */
internal val PanelShape.word: String get() = PanelShape.serializer().descriptor.getElementName(ordinal)

/**
 * A fade counts as covering the picture only over the first share of its length from its solid edge, where it is at
 * least as opaque as [MIN_COVER_OPACITY].
 */
internal const val FADE_COVER_SHARE = 0.6

/**
 * The tangent of the design's angle; declared before the lines that are worked out from it, which are built when the
 * file is first used.
 */
private val tanDiagonal = tan(Math.toRadians(DIAGONAL_DEGREES.toDouble()))

/** The widths, in columns, that [bandAreaLine] gives the least rows for. */
private val bandLineWidths = listOf(4, 6, 8, 10, 12)

/**
 * The line that tells the model what a band's area is: its bounding box, and not the band's thickness. The least rows
 * for each width in each shape are worked out by [bandRows], the function the band rule uses, so the line and the rule
 * cannot differ. At the least rows a band is between a third of a row and about three and a half rows thick, depending
 * on the shape and the width, so what is said is what holds for every one: each row more is a row thicker.
 */
internal val bandAreaLine: String = "A band's area is its bounding box, not its thickness: the band rises across the area and is as thick as what is left of the area's height. " +
    "Least rows of the area for a width of ${bandLineWidths.dropLast(1).joinToString(", ")} and ${bandLineWidths.last()} columns: " +
    planShapes.joinToString("; ") { shape -> "${shape.word} ${bandLineWidths.joinToString(", ") { bandRows(it, shape).toString() }}" } +
    "; each row more makes the band one row thicker."

/**
 * What the model is told of the decoration words, one line each in the standing instructions, in the order of the
 * words: the meaning of each, the one angle the bands and corners share, what a fade may lie under and the tint. The
 * plan's rules are written in PlanRules.kt; these lines say the same in plain words.
 */
internal val decorPromptLines: List<String> = listOf(
    "bandUp: A parallelogram band across the area whose top and bottom edges rise from left to right at the design's one angle; it may run off a corner of the artboard; off one edge alone, keep three quarters of it on the artboard.",
    "bandDown: The same band, falling from left to right.",
    "cornerTopLeft, cornerTopRight, cornerBottomLeft, cornerBottomRight: A right triangle filling the named corner of the area, its long edge at the design's one angle.",
    "triangle: A triangle with its point at the top middle of the area and its base along the bottom. Its angle follows the shape of its area, not the design's angle.",
    "fadeFromTop, fadeFromBottom, fadeFromLeft, fadeFromRight: A rectangle of the colour that is solid at the named edge, stays solid to the middle of the area and fades to nothing at the opposite edge; words may sit on its solid half over the picture.",
    "rectOutline: The thin outline of rect in the colour, with nothing inside it; an outline never counts as covering the picture, but its line must not cross the product.",
    "roundedOutline: The thin outline of rounded in the colour, with nothing inside it; an outline never counts as covering the picture, but its line must not cross the product.",
    "triangleOutline: The thin outline of triangle in the colour, with nothing inside it; an outline never counts as covering the picture, but its line must not cross the product.",
    "bandUpOutline: The thin outline of bandUp in the colour, with nothing inside it; an outline never counts as covering the picture, but its line must not cross the product.",
    "bandDownOutline: The thin outline of bandDown in the colour, with nothing inside it; an outline never counts as covering the picture, but its line must not cross the product.",
    "arcs: Three thin concentric circles, the largest the largest circle that fits the area and the others 72 and 44 percent of it, all centred in the area; run the area off an edge to show them as arcs, and keep their lines off the product. They count as one of the $MAX_PANELS panels.",
    "framed (a picture mask): The photograph in its rectangle with a thick border, in the surface colour (ink when the shape's background is surface), like a print laid on the ground; put a panel behind it offset by one cell for a shadow.",
    "slantUp, slantDown: A rectangle whose TOP edge rises or falls from left to right by about a fifth of its height; no other edge slants. It ends a block of colour that lies BELOW the photograph: lay its area inside the photograph's last rows, in the block's colour, with overPicture true; a cornerBottomLeft or cornerBottomRight laid there in the same way does it too, with its slanted edge uppermost. A slantUp or slantDown cannot end a block that lies ABOVE the photograph: there, lay cornerTopLeft or cornerTopRight in the block's colour over the photograph's first rows, with overPicture true; its slanted edge is the lower one. Give such a corner an area at least two rows high: its edge crosses the whole width of the area when the area has at least about seven tenths of the rows the band line below gives for that width, and stops short of the far side in a flatter area.",
    "The design's one angle is $DIAGONAL_DEGREES degrees to the horizontal in the usual artboard of each shape. Draw every band and corner at it, in all five shapes, so that they are one motif; slantUp and slantDown keep their own fixed slant and are not drawn at this angle. A band whose area is too flat for the angle is refused, and the refusal says how many rows it needs.",
    bandAreaLine,
    "A fade at opacity $MAX_OPACITY may lie under the words, the legal line or a button's own area when the whole area is in its solid half; drawn over the picture, it lets the words sit over the photograph; it counts as covering the picture only over the first ${(FADE_COVER_SHARE * 100).toInt()} percent of its length.",
    "To tint the picture, lay a rect panel over it at opacity $MIN_OPACITY to ${MIN_COVER_OPACITY - 1}: it shows the picture through and covers none of it, but words may not sit on it, so a design that tints the picture puts a fade or an opaque panel under the words, drawn after the tint."
)

/**
 * How far a slanted edge rises across [area] at the design's angle in the nominal format of [shape], as a share of the
 * area's height. One cell is as wide as the artboard's width over twelve and as high as its height over twelve, so the
 * rise is w * A * tan(angle) / h, A being the nominal width over height of the shape.
 */
private fun rise(area: Area, shape: AspectClass): Double = area.w * nominalAspect(shape) * tanDiagonal / area.h

/** Four decimals, as every point of a decoration shape is written. */
internal fun round4(value: Double): Double = (value * 10_000).roundToInt() / 10_000.0

/** A point of a decoration shape, relative to its box, to four decimals. */
internal fun point(x: Double, y: Double) = Point(round4(x), round4(y))

/**
 * The rows a band [cols] wide needs at the design's angle in [shape]: the least height at which its slant is at most
 * [MAX_BAND_RISE] of it.
 */
internal fun bandRows(cols: Int, shape: AspectClass): Int = ceil(
    cols * nominalAspect(shape) * tanDiagonal / MAX_BAND_RISE - 1e-9
).toInt()

/**
 * The sentence, without the shape's name in front, for a band that is too flat to be drawn at the design's angle in its
 * area; null when it can be.
 */
internal fun bandProblem(shape: AspectClass, number: Int, panel: Panel): String? {
    if (!panel.shape.isBand || panel.area.w !in panelAreaLimits.w || panel.area.h !in panelAreaLimits.h) return null
    val rows = bandRows(panel.area.w, shape)
    if (panel.area.h >= rows) return null
    return "panel $number: a ${panel.shape.word} ${panel.area.w} cells wide needs at least $rows rows at the design's angle; make it at least $rows high or narrower"
}

/**
 * The scales of the three circles of arcs, from the largest that fits the area: the others are 72 and 44 percent of it.
 */
private val arcScales = listOf(1.0, 0.72, 0.44)

/**
 * The shapes of a panel whose word is a decoration word; [shape] is the artboard shape the panel is in, which sets the
 * angle's rise. [layout] and [type] are the shape's whole layout and the plan's family, which a texture mark reads to
 * keep off the words, the button, the badge, the logo and the product ([markShapes]); [line] is the width of a line in
 * the plan's type set. A texture mark gives its own shapes, and a lean gives one parallelogram with a level top and
 * bottom.
 */
internal fun decorShapes(
    number: Int,
    panel: Panel,
    shape: AspectClass,
    layout: ShapeLayout,
    type: PlanType,
    line: String = RING_WIDTH
): List<ShapeSpec> {
    if (panel.shape.isMark) return markShapes(number, panel, shape, layout, type, line)
    return plainDecorShapes(number, panel, shape, line)
}

/**
 * The devices a plan adds to a banner of [shape] (PlanBanner.kt), compiled as the plan's own panels are but with the
 * slots "banner-[number]" (and "-arc2", "-arc3" of arcs): a plain word or a decoration word is one shape or the few it
 * is made of. A texture mark is compiled by [bannerMarkShapes], [marks] of its small shapes at most.
 */
internal fun bannerDecorShapes(
    number: Int,
    panel: Panel,
    shape: AspectClass,
    line: String = RING_WIDTH,
    marks: Int = MAX_LAYOUT_SHAPES
): List<ShapeSpec> {
    if (panel.shape.isMark) return bannerMarkShapes(number, panel, shape, line, marks)
    val plain = if (panel.shape.isDecor) plainDecorShapes(number, panel, shape, line) else listOf(panelShape(number, panel, line))
    return plain.map { it.copy(slot = "banner-" + it.slot.removePrefix("panel-"), name = "Banner " + it.name.replaceFirstChar { c -> c.lowercase() }) }
}

/** The shapes of a decoration word that is not a mark. */
private fun plainDecorShapes(number: Int, panel: Panel, shape: AspectClass, line: String): List<ShapeSpec> {
    val spec = ShapeSpec(
        slot = "panel-$number", name = "Panel $number", shape = ShapeKind.POLYGON, box = box(panel.area),
        fill = FillSpec(color = brand(panel.color)), aboveHero = panel.overPicture, opacity = panel.opacity / 100.0
    )
    val stroke = StrokeSpec(brand(panel.color), line)
    return when {
        panel.shape.isFade -> listOf(spec.copy(shape = ShapeKind.RECT, fill = fade(panel)))
        panel.shape == PanelShape.ARCS -> arcScales.mapIndexed { i, scale ->
            // The engine shrinks a box with an aspect of 1 to the largest square in it, centred: scaling both sides of
            // the same area by one factor about its centre keeps the centre.
            val side = if (i == 0) "" else " arc ${i + 1}"
            spec.copy(
                slot = "panel-$number" + if (i == 0) "" else "-arc${i + 1}", name = "Panel $number$side", shape = ShapeKind.ELLIPSE,
                box = scaledBox(panel.area, scale), fill = null, stroke = stroke
            )
        }
        panel.shape == PanelShape.ROUNDED_OUTLINE -> listOf(spec.copy(shape = ShapeKind.RECT, cornerRadius = "0.03u", fill = null, stroke = stroke))
        panel.shape == PanelShape.RECT_OUTLINE -> listOf(spec.copy(shape = ShapeKind.RECT, fill = null, stroke = stroke))
        panel.shape.isOutline -> listOf(spec.copy(points = decorPoints(panel, shape), fill = null, stroke = stroke))
        else -> listOf(spec.copy(points = decorPoints(panel, shape)))
    }
}

/**
 * The box of one circle of arcs: [area] scaled by [scale] about its centre, in twelfths with fractions, a square at the
 * centre of the area.
 */
private fun scaledBox(area: Area, scale: Double): BoxSpec {
    fun twelfths(value: Double, unit: String) = "${number(value / GRID)}$unit"
    return BoxSpec(
        twelfths(area.x + area.w * (1 - scale) / 2, "w"), twelfths(area.y + area.h * (1 - scale) / 2, "h"),
        twelfths(area.w * scale, "w"), twelfths(area.h * scale, "h"), aspect = 1.0
    )
}

/**
 * The fill of a fade: the colour, solid at the named edge and to the middle of the area, then fading to nothing at the
 * opposite edge. The angle of a linear fill runs from its first stop.
 */
private fun fade(panel: Panel): FillSpec {
    val angle = when (panel.shape) {
        PanelShape.FADE_FROM_LEFT -> 0.0
        PanelShape.FADE_FROM_TOP -> 90.0
        PanelShape.FADE_FROM_RIGHT -> 180.0
        else -> 270.0
    }
    val colour = brand(panel.color)
    return FillSpec(
        gradient = LinearFill(
            angle,
            listOf(GradientStop(0.0, colour, 1.0), GradientStop(0.5, colour, 1.0), GradientStop(1.0, colour, 0.0))
        )
    )
}

/**
 * Whether [cell] (one cell of the grid) counts as covered by this panel when it is over the picture: any cell of its
 * area, and for a fade only the cells whose centre lies within [FADE_COVER_SHARE] of the fade's length from its solid
 * edge.
 */
internal fun Panel.coversCell(cell: Area): Boolean {
    if (!area.shares(cell)) return false
    return when (shape) {
        PanelShape.FADE_FROM_LEFT -> cell.x + 0.5 - area.x <= FADE_COVER_SHARE * area.w
        PanelShape.FADE_FROM_RIGHT -> area.x + area.w - (cell.x + 0.5) <= FADE_COVER_SHARE * area.w
        PanelShape.FADE_FROM_TOP -> cell.y + 0.5 - area.y <= FADE_COVER_SHARE * area.h
        PanelShape.FADE_FROM_BOTTOM -> area.y + area.h - (cell.y + 0.5) <= FADE_COVER_SHARE * area.h
        else -> true
    }
}

/**
 * Whether [area], which lies within a fade panel, lies in the half of it that is solid: exact in whole cells, with no
 * rounding.
 */
internal fun Panel.holdsInSolidHalf(area: Area): Boolean = when (shape) {
    PanelShape.FADE_FROM_LEFT -> 2 * (area.x + area.w - this.area.x) <= this.area.w
    PanelShape.FADE_FROM_RIGHT -> 2 * (this.area.x + this.area.w - area.x) <= this.area.w
    PanelShape.FADE_FROM_TOP -> 2 * (area.y + area.h - this.area.y) <= this.area.h
    PanelShape.FADE_FROM_BOTTOM -> 2 * (this.area.y + this.area.h - area.y) <= this.area.h
    else -> true
}

private fun decorPoints(panel: Panel, shape: AspectClass): List<Point> {
    val r = rise(panel.area, shape)
    // The corner words' long edge: the side of the area it runs along is cut short when the area is too thin for the
    // angle.
    val along = min(1.0, 1 / r)
    val across = min(1.0, r)
    return when (panel.shape) {
        PanelShape.BAND_UP, PanelShape.BAND_UP_OUTLINE -> listOf(
            point(0.0, r),
            point(1.0, 0.0),
            point(1.0, 1 - r),
            point(0.0, 1.0)
        )
        PanelShape.BAND_DOWN, PanelShape.BAND_DOWN_OUTLINE -> listOf(
            point(0.0, 0.0),
            point(1.0, r),
            point(1.0, 1.0),
            point(0.0, 1 - r)
        )
        PanelShape.CORNER_TOP_LEFT -> listOf(point(0.0, 0.0), point(along, 0.0), point(0.0, across))
        PanelShape.CORNER_TOP_RIGHT -> listOf(point(1 - along, 0.0), point(1.0, 0.0), point(1.0, across))
        PanelShape.CORNER_BOTTOM_LEFT -> listOf(point(0.0, 1 - across), point(along, 1.0), point(0.0, 1.0))
        PanelShape.CORNER_BOTTOM_RIGHT -> listOf(point(1.0, 1 - across), point(1.0, 1.0), point(1 - along, 1.0))
        PanelShape.LEAN_RIGHT -> listOf(point(0.4, 0.0), point(1.0, 0.0), point(0.6, 1.0), point(0.0, 1.0))
        PanelShape.LEAN_LEFT -> listOf(point(0.0, 0.0), point(0.6, 0.0), point(1.0, 1.0), point(0.4, 1.0))
        PanelShape.TRIANGLE, PanelShape.TRIANGLE_OUTLINE -> listOf(point(0.5, 0.0), point(1.0, 1.0), point(0.0, 1.0))
        else -> error("${panel.shape.word} is not a decoration word")
    }
}
