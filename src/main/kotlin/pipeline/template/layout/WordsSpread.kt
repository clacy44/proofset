package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.template.StackSpec
import kotlin.math.max
import kotlin.math.min

/** A frame is upright when it is at least this much taller than it is wide: the skyscraper, the tall, the portrait and the story. */
internal const val UPRIGHT_RATIO = 1.11

/** The artboard's height is cut into this many rows; a gap grows by at most one of them. */
private const val SPREAD_ROWS = 12

/**
 * The most that a gap of [stack] may grow ([spreadGaps]): one twelfth of the frame's height for the main stack of a directed
 * template in an upright frame, else 0.0, which leaves every stack as the template has it. In a skyscraper the cap is returned
 * negative: the column groups its words instead of spreading them ([groupedGaps], and the stack stands in the middle of its column).
 */
internal fun LayoutBuilder.spreadCapOf(stack: StackSpec): Double {
    val cap = if (options.spreadWords && template.directed && stack.id == "main" && frame.height >= UPRIGHT_RATIO * frame.width) frame.height / SPREAD_ROWS else 0.0

    return if (cap > 0.0 && options.groupSkyscrapers && aspectClassOf(format) == AspectClass.SKYSCRAPER) -cap else cap
}

/** How many times the stack's own largest gap a grouped gap may reach: the words stay together, and what the column has over is left above and under them. */
internal const val GROUPED_GAP_TIMES = 2.0

/**
 * The gaps of a stack of words in a skyscraper's column after [slack] px is shared as [spreadGaps] shares it, but with no gap wider than [GROUPED_GAP_TIMES] times the largest gap
 * the stack has of its own (a gap that is already wider keeps its width), so that a column that is taller than its words need does not read as spacing: the words stay grouped and
 * the caller stands them in the middle of the column. The very list handed in where nothing grew.
 */
internal fun groupedGaps(slots: List<String>, gaps: List<Double>, slack: Double, cap: Double, ends: Int): List<Double> {
    val spread = spreadGaps(slots, gaps, slack, cap, ends)

    if (spread === gaps)
        return gaps

    val ceiling = GROUPED_GAP_TIMES * (gaps.drop(1).maxOrNull() ?: 0.0)
    val grouped = spread.mapIndexed { index, gap -> if (index == 0) gap else min(gap, max(gaps[index], ceiling)) }

    return if (grouped == gaps) gaps else grouped
}

/**
 * The gaps of a stack of words after [slack] px of its box's height is shared between them: the gap before the button first, up to
 * [cap] px, and only what is left past that cap goes to the gap before the subheadline (the item that follows the headline when
 * there is none), up to [cap] px too. The gap before the headline never grows, so the eyebrow, the headline and the subheadline stay
 * together and the room lies before the button. A gap grows only while it stays shorter than the room that is left at each of the
 * [ends] of the stack (2 when the words stand in the middle of their box, else 1), so that no gap becomes the longest empty run of
 * the design. [slots] and [gaps] hold each item's slot and the gap placed before it (the first is unused); the result has the same
 * size, and is the very list it was handed (not a copy of it) where nothing grew: for no slack, no cap, a stack with no headline, or gaps that leave
 * nothing to add, so that a caller that places the words reads their own total and not a sum taken back, which moves a centered column by a rounding.
 */
internal fun spreadGaps(slots: List<String>, gaps: List<Double>, slack: Double, cap: Double, ends: Int): List<Double> {
    val headline = slots.indexOf("headline")

    if (headline < 0 || slack <= 0.0 || cap <= 0.0 || !slack.isFinite() || ends < 1)
        return gaps

    val button = slots.indexOf("cta").takeIf { it > headline }
    val after = (headline + 1).takeIf { it < slots.size && it != button }
    val grown = gaps.toMutableList()
    var left = slack
    var spread = false

    for (index in listOfNotNull(button, after)) {
        // The gap g grows by a while g + a stays within the room left at an end, (left - a) / ends: a = (left / ends - g) / (1 + 1 / ends).
        val level = max(0.0, (left / ends - grown[index]) / (1.0 + 1.0 / ends))
        val added = min(min(left, cap), level)
        grown[index] += added
        left -= added
        spread = spread || added > 0.0

        if (added < cap)
            break
    }

    return if (spread) grown else gaps
}
