package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.render.text.measureText
import kotlin.math.abs

/** px: how far apart two widths of a line may be and still be the one word's: the drawing's rounding. */
private const val SAME_WIDTH = 1.0

/** px: the steps in which a narrower box is tried, from the column's own width down to the narrowest box that keeps the lines. */
private const val NARROWING_STEPS = 24

/**
 * Whether the last of [lines] lines [layer] is set in is a single word: the width of that line is the width of the text's last word alone. A text of one line
 * has no last line of its own and is never one.
 */
internal fun endsOnOneWord(layer: Layer.Text, lineWidths: List<Double>, context: RenderContext): Boolean {
    if (lineWidths.size < 2)
        return false

    val word = layer.text.trim().substringAfterLast(' ').substringAfterLast('\n')
    val alone = measureText(
        text = word,
        fontRef = layer.font,
        size = layer.fontSize,
        width = 100_000.0,
        renderContext = context,
        lineHeight = layer.lineHeight,
        letterSpacing = layer.letterSpacing,
        maxLines = null,
        transform = layer.transform
    ) ?: return false

    return abs(lineWidths.last() - alone.width) <= SAME_WIDTH
}

/**
 * The subheadline [layer], set in the full [column], in a narrower box when its last line is a single word and a narrower box of the same number of lines, at the same
 * size, does not end on one: the widest such box found in [NARROWING_STEPS] steps down to the narrowest box that keeps the lines, placed on the edge its [align]
 * holds, as the headline's balanced box is (HeadlineBalance.kt). [layer] itself is returned for a subheadline of one line, one whose last line is not a single word, and one
 * for which no narrower box keeps its lines and avoids it: never more lines, never a smaller size.
 */
internal fun LayoutBuilder.balancedSubheadline(layer: Layer.Text, column: Box, align: HAlign): Layer.Text {
    val full = measureLayer(layer, renderContext).text ?: return layer

    if (full.lines < 2 || full.overflow || !endsOnOneWord(layer, full.lineWidths, renderContext))
        return layer

    val narrowest = balancedWidth(column.width, full.lines, BALANCE_SLACK_EM * layer.fontSize) { width ->
        val metrics = measureLayer(layer.copy(width = width), renderContext).text

        metrics != null && metrics.lines == full.lines && abs(metrics.fontSize - layer.fontSize) < SAME_WIDTH && !metrics.overflow
    }
    val step = (column.width - narrowest) / NARROWING_STEPS

    for (index in 1..NARROWING_STEPS) {
        val width = column.width - step * index
        val metrics = measureLayer(layer.copy(width = width), renderContext).text ?: continue
        val keeps = metrics.lines == full.lines && abs(metrics.fontSize - layer.fontSize) < SAME_WIDTH && !metrics.overflow

        if (keeps && !endsOnOneWord(layer.copy(width = width), metrics.lineWidths, renderContext))
            return layer.copy(x = extentX(align, column, width), width = width)
    }

    return layer
}
