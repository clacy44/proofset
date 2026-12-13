package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.ColorRef
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Shape
import java.awt.geom.Area as ShapeArea
import java.awt.geom.PathIterator
import java.awt.geom.Point2D
import java.awt.geom.Rectangle2D
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * A band of whole rows (columns in the square and landscape shapes) this share of the artboard or more that holds only
 * color is a problem.
 */
const val PICTURE_MAX_EMPTY_BAND = 1.0 / 3

/**
 * A button whose color has less contrast than this (the ratio of the words' rule, from 1 to 21) with the flat color
 * under its center has lost its shape.
 */
const val PICTURE_MIN_BUTTON_CONTRAST = 1.3

/**
 * A line drawn after a panel the words sit on (an outline, a ring or arcs, listed after the panel) of which this many
 * cells pass beyond the panel's edge into it is refused: it is drawn across the panel the words are on (a line lying on
 * the edge counts for nothing). 1.6602 is the midpoint of the longest length in any design that must pass, 0 cells
 * (every design on file, with both brands, and "Golden Sun Arch", made-s1h3dtvj, have none), and the shorter of the two
 * lengths that must be refused, 3.3204 cells (Golden Triangle Orbit, square shape, panel 4 over panel 1; its landscape
 * shape gives 5.4255).
 */
const val PICTURE_MAX_WORDS_LINE = 1.6602

/** The longest empty band of one size: from [from] to [to] along an axis [length] long. */
internal class BandMeasure(
    val shape: AspectClass,
    val where: String,
    val byRows: Boolean,
    val from: Double,
    val to: Double,
    val length: Double
) {

    val share: Double = (to - from) / length
}

/**
 * One size's button and what lies under its center, when both are one flat color: the button's color role ([role]),
 * what it lies on as a sentence names it ([under]: "the ground" or the name of the panel) and the contrast ratio of the
 * two colors.
 */
internal class ButtonMeasure(
    val shape: AspectClass,
    val where: String,
    val name: String,
    val role: String,
    val under: String,
    val ratio: Double
)

internal fun bandMeasure(document: CreativeDocument, shape: AspectClass, where: String): BandMeasure {
    val artboard = artboardOf(document)
    val byRows = shape == AspectClass.TALL || shape == AspectClass.PORTRAIT || shape == AspectClass.SKYSCRAPER
    val length = if (byRows) artboard.height else artboard.width
    val spans = document.layers
        .filter { it.visible && holdsMore(it) }
        .mapNotNull { layer ->
            val visible = intersection(boxOf(layer), artboard)
            visible?.let { if (byRows) it.y to it.y + it.height else it.x to it.x + it.width }
        }
        .sortedBy { (from, _) -> from }
    var reach = 0.0
    var bestFrom = 0.0
    var bestTo = 0.0

    for ((from, to) in spans) {
        if (from - reach > bestTo - bestFrom) {
            bestFrom = reach
            bestTo = from
        }

        reach = max(reach, to)
    }

    if (length - reach > bestTo - bestFrom) {
        bestFrom = reach
        bestTo = length
    }

    return BandMeasure(
        shape = shape,
        where = where,
        byRows = byRows,
        from = bestFrom,
        to = bestTo,
        length = length
    )
}

internal fun bandFinding(m: BandMeasure): Finding? {
    if (m.share < PICTURE_MAX_EMPTY_BAND - 1e-9)
        return null

    val axis = if (m.byRows) "rows" else "columns"
    val extent = if (m.byRows) "height" else "width"

    return Finding(
        kind = Kind.BAND,
        shape = m.shape,
        label = null,
        sentence = "${m.shape.word} layout (${m.where}): $axis ${cellsOf(m.from, m.to, m.length)} hold only color, ${percent(m.share)}% of the $extent; put the picture, the words or a shape in them, or make what is next to them larger"
    )
}

/**
 * The color of [fill] when it is one flat color that shows as it is: a solid fill that is not see-through. Null for
 * no fill, a gradient and a see-through color.
 */
internal fun flatColor(fill: Fill?, tokens: BrandTokens): Color? = (fill as? Fill.Solid)
    ?.let { resolveColor(it.color, tokens) }
    ?.takeIf { it.alpha == 255 }

/** What lies under a point: the sentence's [name] of it and its flat [color]. */
private data class Ground(
    val name: String,
    val color: Color
)

/**
 * What lies under [point] among the [before] layers (drawn before it, bottom first) and the artboard's [background]:
 * the topmost visible layer that holds the point and hides what is below it, as the cover rule counts one ([covers] and
 * [hides]), or the ground. The sentence's name of it and its flat color; null when it is a picture, words, a badge, a
 * logo or a shape that is not one flat opaque color at that point (a fade, a gradient, a tint), because no one color
 * is under the point.
 */
private fun groundUnder(
    before: List<Layer>,
    point: Point2D,
    background: ColorRef?,
    tokens: BrandTokens
): Ground? {
    for (layer in before.asReversed()) {
        if (!layer.visible)
            continue

        if (layer is Layer.Image) {
            if ((maskOutline(layer) ?: outlineOf(layer)).contains(point))
                return null

            continue
        }

        if (!covers(layer) || !hides(layer, point)) {
            // A tint or a fade that does not hide what is below it still shows over it: the color under the point is
            // then a blend, and no one color is.
            val blends =
                layer is Layer.Shape &&
                layer.fill != null &&
                outlineOf(layer).contains(point) &&
                opacityAt(layer.fill, boxOf(layer), point) * layer.opacity > 0.0

            if (blends)
                return null

            continue
        }

        val panel = layer as? Layer.Shape ?: return null
        val color = flatColor(panel.fill, tokens)?.takeIf { panel.opacity >= 1.0 } ?: return null
        val name = if (panel.slot == "background") "the ground" else objectOf(nameOf(panel))

        return Ground(name, color)
    }

    val color = background?.let { resolveColor(it, tokens) }?.takeIf { it.alpha == 255 } ?: return null

    return Ground(name = "the ground", color = color)
}

/**
 * For each visible button of [document] that is one flat color with no stroke that shows, the contrast ratio of that
 * color and the flat color under the button's center ([groundUnder]); a button on the photograph, or on a fade or a
 * gradient, or with a stroke, has no measure. The button's box is what is drawn: the renderer fills its box.
 */
internal fun buttonMeasures(
    document: CreativeDocument,
    shape: AspectClass,
    where: String,
    tokens: BrandTokens
): List<ButtonMeasure> =
    document.layers.withIndex().mapNotNull { (index, layer) ->
        if (layer !is Layer.Cta || !layer.visible || layer.opacity < 1.0)
            return@mapNotNull null

        val stroke = layer.stroke

        if (stroke != null && stroke.width > 0.0 && resolveColor(stroke.color, tokens).alpha > 0)
            return@mapNotNull null

        val role = (layer.fill as? Fill.Solid)?.color?.removePrefix("brand:") ?: return@mapNotNull null
        val color = flatColor(layer.fill, tokens) ?: return@mapNotNull null
        val before = document.layers.subList(0, index)
        val center = Point2D.Double(layer.x + layer.width / 2, layer.y + layer.height / 2)
        val background = document.artboard.background
        val directly = groundUnder(
            before = before,
            point = center,
            background = background,
            tokens = tokens
        )
        val (under, ground) = directly ?: groundSideOf(
            button = layer,
            before = before,
            center = center,
            background = background,
            tokens = tokens
        ) ?: return@mapNotNull null

        ButtonMeasure(
            shape = shape,
            where = where,
            name = nameOf(layer),
            role = role,
            under = under,
            ratio = contrastRatio(color, ground)
        )
    }

/**
 * What a button that straddles the picture lies on, on its ground side: where the center of [button] is on a picture,
 * the ground under the first of the four middles of its sides (a fifth of its shorter side in from the edge) that is
 * not on one; null where there is none, or where the center is not on a picture (the button has no measure there, as
 * before).
 */
private fun groundSideOf(
    button: Layer.Cta,
    before: List<Layer>,
    center: Point2D,
    background: ColorRef?,
    tokens: BrandTokens
): Ground? {
    val onPicture = before.any {
        it is Layer.Image && it.visible && (maskOutline(it) ?: outlineOf(it)).contains(center)
    }

    if (!onPicture)
        return null

    val inset = min(button.width, button.height) / 5
    val sides = listOf(
        Point2D.Double(button.x + inset, center.y),
        Point2D.Double(button.x + button.width - inset, center.y),
        Point2D.Double(center.x, button.y + inset),
        Point2D.Double(center.x, button.y + button.height - inset)
    )

    return sides.firstNotNullOfOrNull { groundUnder(before, it, background, tokens) }
}

internal fun buttonFinding(m: ButtonMeasure): Finding? {
    if (m.ratio >= PICTURE_MIN_BUTTON_CONTRAST)
        return null

    return Finding(
        kind = Kind.BUTTON,
        shape = m.shape,
        label = null,
        sentence = "${m.shape.word} ${m.name} (${m.where}): the button is ${m.role}, which for this brand is the same color as ${m.under} under it; give the button another color or move it"
    )
}

/**
 * One line of one size that is drawn after a panel the words sit on and runs inside it: the line's name ([line], as a
 * sentence says it: "panel 4"), that panel's name ([panel]) and the length of the line's visible stroke inside the
 * panel, in cells of the artboard's grid ([cells], the smaller side of a cell).
 */
internal class WordsLineMeasure(
    val shape: AspectClass,
    val where: String,
    val line: String,
    val panel: String,
    val cells: Double
)

/**
 * The layers of words a panel is the ground of: the eyebrow, the headline and the subheadline. The legal line is small
 * print and is not one of them.
 */
private val wordSlots = setOf("eyebrow", "headline", "subheadline")

/**
 * The area of [area], in square pixels: its edges cut into straight pieces at 0.25 px, and the shoelace sum of them (a
 * hole has the opposite turn, so it takes its share off).
 */
private fun areaOf(area: ShapeArea): Double {
    var twice = 0.0
    val c = DoubleArray(6)
    var startX = 0.0
    var startY = 0.0
    var x = 0.0
    var y = 0.0
    val edges = area.getPathIterator(null, 0.25)

    while (!edges.isDone) {
        when (edges.currentSegment(c)) {
            PathIterator.SEG_MOVETO -> {
                startX = c[0]
                startY = c[1]
                x = startX
                y = startY
            }
            PathIterator.SEG_LINETO -> {
                twice += x * c[1] - c[0] * y
                x = c[0]
                y = c[1]
            }
            PathIterator.SEG_CLOSE -> {
                twice += x * startY - startX * y
                x = startX
                y = startY
            }
        }

        edges.next()
    }

    return abs(twice) / 2
}

/**
 * How much of [line] passes beyond the edge of [panel] into it, as a length in pixels: the area of its stroke, as the
 * renderer draws it ([lineOutline]), that lies inside the panel shrunk inward by half the stroke's width and inside
 * [artboard], over the width of the stroke. A line lying on the panel's edge counts for nothing.
 */
private fun strokeInside(line: Layer.Shape, panel: Shape, artboard: Rectangle2D): Double {
    val width = checkNotNull(line.stroke).width
    val interior = ShapeArea(panel).apply {
        subtract(ShapeArea(BasicStroke(width.toFloat()).createStrokedShape(panel)))
    }
    val inside = ShapeArea(lineOutline(line)).apply {
        intersect(interior)
        intersect(ShapeArea(artboard))
    }

    return areaOf(inside) / width
}

/**
 * For each line of [document] drawn after a panel the words sit on, the length of it that passes beyond that panel's
 * edge into the panel (more than 0 only; a line lying on the edge counts for nothing). A panel the words sit on is a
 * visible shape that is not the background, is one flat color that shows as it is and is not see-through (as
 * [flatColor] and the button rule count one), and whose outline holds the center of every visible eyebrow, headline and
 * subheadline; there may be none (the words lie on the ground or on the picture) or several (nested panels count each).
 * A line is a [isLine] layer; its stroke is what the renderer draws of it ([strokeInside]), as far as it lies on the
 * artboard (a line drawn before the panel passes behind it and is not measured). The layers a plan line compiles to are
 * one line ([nameOf] gives them one name): the circles of an arcs panel are summed into one length, as the sentence
 * names the one panel.
 */
internal fun wordsLineMeasures(
    document: CreativeDocument,
    shape: AspectClass,
    where: String,
    tokens: BrandTokens
): List<WordsLineMeasure> {
    val layers = document.layers
    val words = layers.filter {
        it is Layer.Text && it.visible && it.slot in wordSlots && it.width > 0.0 && it.height > 0.0
    }

    if (words.isEmpty() || layers.none { it is Layer.Shape && it.visible && isLine(it) })
        return emptyList()

    val artboard = artboardOf(document)
    val bounds = Rectangle2D.Double(artboard.x, artboard.y, artboard.width, artboard.height)
    val cell = min(artboard.width, artboard.height) / GRID

    return layers.withIndex().flatMap { (index, panel) ->
        if (panel !is Layer.Shape || !panel.visible || panel.slot == "background")
            return@flatMap emptyList()

        if (flatColor(panel.fill, tokens) == null || panel.opacity < 1.0)
            return@flatMap emptyList()

        val outline = outlineOf(panel)

        if (outline.contains(bounds))
            return@flatMap emptyList()

        if (!words.all { outline.contains(it.x + it.width / 2, it.y + it.height / 2) })
            return@flatMap emptyList()

        val lines = layers.asSequence()
            .drop(index + 1)
            .filterIsInstance<Layer.Shape>()
            .filter { it.visible && isLine(it) }
            .groupBy { nameOf(it) }

        lines.mapNotNull { (name, parts) ->
            val inside = parts.sumOf { strokeInside(it, outline, bounds) }
            inside.takeIf { it > 0.0 }?.let { length ->
                WordsLineMeasure(
                    shape = shape,
                    where = where,
                    line = name,
                    panel = nameOf(panel),
                    cells = length / cell
                )
            }
        }.toList()
    }
}

internal fun wordsLineFinding(m: WordsLineMeasure): Finding? {
    if (m.cells < PICTURE_MAX_WORDS_LINE)
        return null

    return Finding(
        kind = Kind.WORDS_LINE,
        shape = m.shape,
        label = null,
        sentence = "${m.shape.word} ${m.line} (${m.where}): its line is drawn across ${objectOf(m.panel)}, the panel the words sit on; shorten it so that it ends at that panel's edge, or give it that panel's overPicture and list it before the panel so that it passes behind, or slide it off that panel"
    )
}

/**
 * Whether a layer is something to look at: the picture window, words, a button, the logo, a badge or a shape that is
 * not a rectangle. The background and plain rectangles are color only.
 */
private fun holdsMore(layer: Layer): Boolean = when (layer) {
    is Layer.Image, is Layer.Text, is Layer.Cta, is Layer.Logo, is Layer.Badge -> true
    is Layer.Shape -> layer.slot != "background" && layer.shape != ShapeKind.RECT
    else -> false
}
