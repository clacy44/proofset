package io.github.clacy44.creative.pipeline.template.plan.compiler.decor

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.MARK_WORDS
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.nominalAspect
import io.github.clacy44.creative.pipeline.template.plan.rules.DIAGONAL_DEGREES
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_PANELS
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_COVER_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.panelAreaLimits
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.math.ceil
import kotlin.math.tan

// The decoration words of the plan language: shapes that a motif is made of (diagonal bands and corners at one angle, a
// triangle). Each is a panel like the older words, and compiles to one ShapeSpec drawn from box-relative points, so the
// editor shows and moves it as any shape. A texture mark compiles to many (MarkShapes.kt).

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

private val bandWords = setOf(
    PanelShape.BAND_UP,
    PanelShape.BAND_DOWN,
    PanelShape.BAND_UP_OUTLINE,
    PanelShape.BAND_DOWN_OUTLINE
) + leanWords

private val cornerWords = setOf(
    PanelShape.CORNER_TOP_LEFT,
    PanelShape.CORNER_TOP_RIGHT,
    PanelShape.CORNER_BOTTOM_LEFT,
    PanelShape.CORNER_BOTTOM_RIGHT
)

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
internal val PanelShape.word: String
    get() {
        val descriptor = PanelShape.serializer().descriptor

        return descriptor.getElementName(ordinal)
    }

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
internal val bandAreaLine: String = "A band's area is its bounding box, not its thickness: the band rises across the " +
    "area and is as thick as what is left of the area's height. " +
    "Least rows of the area for a width of ${bandLineWidths.dropLast(1).joinToString(", ")} and " +
        "${bandLineWidths.last()} columns: " +
    planShapes.joinToString("; ") { shape ->
        "${shape.word} ${bandLineWidths.joinToString(", ") { bandRows(it, shape).toString() }}"
    } +
    "; each row more makes the band one row thicker."

/**
 * What the model is told of the decoration words, one line each in the standing instructions, in the order of the
 * words: the meaning of each, the one angle the bands and corners share, what a fade may lie under and the tint. The
 * plan's rules are written in PlanRules.kt; these lines say the same in plain words.
 */
internal val decorPromptLines: List<String> = listOf(
    "bandUp: A parallelogram band across the area whose top and bottom edges rise from left to right at the design's " +
        "one angle; it may run off a corner of the artboard; off one edge alone, keep three quarters of it on the " +
        "artboard.",
    "bandDown: The same band, falling from left to right.",
    "cornerTopLeft, cornerTopRight, cornerBottomLeft, cornerBottomRight: A right triangle filling the named corner " +
        "of the area, its long edge at the design's one angle.",
    "triangle: A triangle with its point at the top middle of the area and its base along the bottom. Its angle " +
        "follows the shape of its area, not the design's angle.",
    "fadeFromTop, fadeFromBottom, fadeFromLeft, fadeFromRight: A rectangle of the color that is solid at the named " +
        "edge, stays solid to the middle of the area and fades to nothing at the opposite edge; words may sit on its " +
        "solid half over the picture.",
    "rectOutline: The thin outline of rect in the color, with nothing inside it; an outline never counts as covering " +
        "the picture, but its line must not cross the product.",
    "roundedOutline: The thin outline of rounded in the color, with nothing inside it; an outline never counts as " +
        "covering the picture, but its line must not cross the product.",
    "triangleOutline: The thin outline of triangle in the color, with nothing inside it; an outline never counts as " +
        "covering the picture, but its line must not cross the product.",
    "bandUpOutline: The thin outline of bandUp in the color, with nothing inside it; an outline never counts as " +
        "covering the picture, but its line must not cross the product.",
    "bandDownOutline: The thin outline of bandDown in the color, with nothing inside it; an outline never counts as " +
        "covering the picture, but its line must not cross the product.",
    "arcs: Three thin concentric circles, the largest the largest circle that fits the area and the others 72 and 44 " +
        "percent of it, all centered in the area; run the area off an edge to show them as arcs, and keep their " +
        "lines off the product. They count as one of the $MAX_PANELS panels.",
    "framed (a picture mask): The photograph in its rectangle with a thick border, in the surface color (ink when " +
        "the shape's background is surface), like a print laid on the ground; put a panel behind it offset by one " +
        "cell for a shadow.",
    "slantUp, slantDown: A rectangle whose TOP edge rises or falls from left to right by about a fifth of its " +
        "height; no other edge slants. It ends a block of color that lies BELOW the photograph: lay its area inside " +
        "the photograph's last rows, in the block's color, with overPicture true; a cornerBottomLeft or " +
        "cornerBottomRight laid there in the same way does it too, with its slanted edge uppermost. A slantUp or " +
        "slantDown cannot end a block that lies ABOVE the photograph: there, lay cornerTopLeft or cornerTopRight in " +
        "the block's color over the photograph's first rows, with overPicture true; its slanted edge is the lower " +
        "one. Give such a corner an area at least two rows high: its edge crosses the whole width of the area when " +
        "the area has at least about seven tenths of the rows the band line below gives for that width, and stops " +
        "short of the far side in a flatter area.",
    "The design's one angle is $DIAGONAL_DEGREES degrees to the horizontal in the usual artboard of each shape. Draw " +
        "every band and corner at it, in all five shapes, so that they are one motif; slantUp and slantDown keep " +
        "their own fixed slant and are not drawn at this angle. A band whose area is too flat for the angle is " +
        "refused, and the refusal says how many rows it needs.",
    bandAreaLine,
    "A fade at opacity $MAX_OPACITY may lie under the words, the legal line or a button's own area when the whole " +
        "area is in its solid half; drawn over the picture, it lets the words sit over the photograph; it counts as " +
        "covering the picture only over the first ${(FADE_COVER_SHARE * 100).toInt()} percent of its length.",
    "To tint the picture, lay a rect panel over it at opacity $MIN_OPACITY to ${MIN_COVER_OPACITY - 1}: it shows the " +
        "picture through and covers none of it, but words may not sit on it, so a design that tints the picture puts " +
        "a fade or an opaque panel under the words, drawn after the tint."
)

/**
 * How far a slanted edge rises across [area] at the design's angle in the nominal format of [shape], as a share of the
 * area's height. One cell is as wide as the artboard's width over twelve and as high as its height over twelve, so the
 * rise is w * A * tan(angle) / h, A being the nominal width over height of the shape.
 */
internal fun rise(area: Area, shape: AspectClass): Double = area.w * nominalAspect(shape) * tanDiagonal / area.h

/**
 * The rows a band [cols] wide needs at the design's angle in [shape]: the least height at which its slant is at most
 * [MAX_BAND_RISE] of it.
 */
internal fun bandRows(cols: Int, shape: AspectClass): Int {
    val rows = cols * nominalAspect(shape) * tanDiagonal / MAX_BAND_RISE - 1e-9

    return ceil(rows).toInt()
}

/**
 * The sentence, without the shape's name in front, for a band that is too flat to be drawn at the design's angle in its
 * area; null when it can be.
 */
internal fun bandProblem(shape: AspectClass, number: Int, panel: Panel): String? {
    if (!panel.shape.isBand || panel.area.w !in panelAreaLimits.w || panel.area.h !in panelAreaLimits.h) return null

    val rows = bandRows(panel.area.w, shape)
    if (panel.area.h >= rows) return null

    return "panel $number: a ${panel.shape.word} ${panel.area.w} cells wide needs at least $rows rows at the " +
        "design's angle; make it at least $rows high or narrower"
}
