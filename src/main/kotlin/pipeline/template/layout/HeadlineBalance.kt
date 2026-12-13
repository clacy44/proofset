package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.measureLayer
import kotlin.math.abs
import kotlin.math.min

/** The width of the headline's box that must stay beyond the longest line, as a share of the headline's size. */
internal const val BALANCE_SLACK_EM = 0.05

/** px: the bisection for the balanced width stops when the interval is narrower than this. */
internal const val BALANCE_STEP_PX = 0.25

/** px: how far the balanced headline's ink may reach above or below the ink of the headline in the full column. */
internal const val INK_GUARD_PX = 0.5

/**
 * The share of the headline's size that a line of round capitals (S, O, G) reaches past the baseline or the cap height
 * beyond a line of flat ones (H, E, T): the ink of a headline that breaks differently moves by it, whatever the box.
 */
internal const val INK_OVERSHOOT_EM = 0.015

/** px: how far two sizes of a headline may differ and still be the same size. */
private const val SAME_SIZE = 0.01

/**
 * The narrowest box, not wider than [full], in which a text of [lines] lines that [fits] in [full] still fits, and [slack]
 * px more so that the longest line does not fill the box exactly: [fits] is asked for a width and answers whether the text
 * is laid out in it as it is in [full]. [full] is returned for a text of one line and for one that does not fit in [full].
 * The width is found by bisection down to [BALANCE_STEP_PX], so a text whose lines fit [full] ends up with its words spread
 * over its lines, and no last line of one word where a shorter first line would give it a companion.
 */
internal fun balancedWidth(full: Double, lines: Int, slack: Double, fits: (Double) -> Boolean): Double {
    if (lines < 2 || !fits(full))
        return full

    var low = 0.0
    var high = full

    while (high - low >= BALANCE_STEP_PX) {
        val middle = (low + high) / 2

        if (fits(middle))
            high = middle
        else
            low = middle
    }

    val padded = min(full, high + slack)

    return if (fits(padded)) padded else full
}

/**
 * The headline [layer], set in the full [column], with its box narrowed to the balanced width (see [balancedWidth]) and
 * placed on the edge its [align] holds: the left edge for left, the right edge for right, the middle for centered text,
 * where every line keeps its center; in a strip that gives way ([StripYield]) the narrowed box is always centered in its column, whatever the [align]. The text is not changed and no line break is written: the renderer, which wraps in the
 * layer's box, draws the balanced lines at the same size over the same number of lines. Whether the text fits is asked of the
 * renderer itself ([measureLayer]): the same number of lines at the same size without overflow. [layer] itself is returned
 * when no narrower box does that, and when the narrower box would let the headline's ink reach more than [INK_GUARD_PX] above
 * or below where it reaches in the full column, which the stack's spacing was measured with: [INK_GUARD_PX] plus
 * [INK_OVERSHOOT_EM] of the headline's size, which the round letters of another last line reach by themselves (0.8 px at 75 px).
 */
internal fun LayoutBuilder.balancedHeadline(layer: Layer.Text, column: Box, align: HAlign): Layer.Text {
    val full = measureLayer(layer, renderContext)
    val laid = full.text ?: return layer

    fun fits(width: Double): Boolean {
        val metrics = measureLayer(layer.copy(width = width), renderContext).text ?: return false

        return metrics.lines == laid.lines && abs(metrics.fontSize - layer.fontSize) < SAME_SIZE && !metrics.overflow
    }

    val width = balancedWidth(column.width, laid.lines, BALANCE_SLACK_EM * layer.fontSize, ::fits)

    if (width >= column.width)
        return layer

    // A strip that gives way stands its balanced words in the middle of their span, so that the empty room is shared between the logo and the button.
    val x = if (options.stripYield !== NO_YIELD) column.x + (column.width - width) / 2 else extentX(align, column, width)
    val narrowed = layer.copy(x = x, width = width)
    val ink = measureLayer(narrowed, renderContext).bounds
    val guard = INK_GUARD_PX + INK_OVERSHOOT_EM * layer.fontSize
    val above = ink.y >= full.bounds.y - guard
    val below = ink.y + ink.height <= full.bounds.y + full.bounds.height + guard

    return if (above && below) narrowed else layer
}
