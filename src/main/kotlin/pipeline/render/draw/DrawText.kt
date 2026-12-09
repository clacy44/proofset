package io.github.clacy44.creative.pipeline.render.draw

import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.VAlign
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.LayerPlan
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.TextMetrics
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.metricsFor
import io.github.clacy44.creative.pipeline.render.shadowSpec
import io.github.clacy44.creative.pipeline.render.text.LaidOutText
import io.github.clacy44.creative.pipeline.render.text.applyTransform
import io.github.clacy44.creative.pipeline.render.text.breakLines
import io.github.clacy44.creative.pipeline.render.text.fitText
import io.github.clacy44.creative.pipeline.render.text.styledFont
import io.github.clacy44.creative.pipeline.render.text.textRenderContext
import java.awt.BasicStroke
import java.awt.Font
import java.awt.geom.AffineTransform
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

private const val HEIGHT_TOLERANCE = 0.5
private const val INK_PAD = 0.5

/** The vertical numbers of a font at one size; first baseline follows the contract: centered in the line pitch. */
internal class FontBox(
    val ascent: Double,
    val descent: Double
)

internal fun fontBox(font: Font, size: Double, letterSpacing: Double = 0.0): FontBox {
    val metrics = styledFont(font, size, letterSpacing).getLineMetrics("Hxg", textRenderContext)
    return FontBox(metrics.ascent.toDouble(), metrics.descent.toDouble())
}

/** Where each line of a laid-out text sits in a box. */
internal class Placement(
    val baselines: List<Double>,
    val lefts: List<Double>,
    val contentHeight: Double
)

internal fun place(
    laid: LaidOutText,
    box: Box,
    lineHeight: Double,
    align: HAlign,
    vertical: VAlign,
    font: FontBox
): Placement {
    val pitch = laid.size * lineHeight
    val contentHeight = laid.lines.size * pitch
    val top = when (vertical) {
        VAlign.TOP -> box.y
        VAlign.MIDDLE -> box.y + (box.height - contentHeight) / 2
        VAlign.BOTTOM -> box.y + box.height - contentHeight
    }
    val first = top + (pitch - (font.ascent + font.descent)) / 2 + font.ascent
    val baselines = laid.lines.indices.map { first + it * pitch }
    val lefts = laid.lines.map {
        when (align) {
            HAlign.LEFT -> box.x
            HAlign.CENTER -> box.x + (box.width - it.width) / 2
            HAlign.RIGHT -> box.x + box.width - it.width
        }
    }
    return Placement(baselines, lefts, contentHeight)
}

/** The ink of the lines: where glyphs actually land, not the font's ascent and descent. */
internal fun inkBounds(laid: LaidOutText, placement: Placement, spread: Double): Box? {
    var x0 = Double.MAX_VALUE
    var y0 = Double.MAX_VALUE
    var x1 = -Double.MAX_VALUE
    var y1 = -Double.MAX_VALUE
    laid.lines.forEachIndexed { i, line ->
        if (line.width <= 0.0) return@forEachIndexed
        val ink = line.layout.bounds
        x0 = min(x0, placement.lefts[i] + ink.minX)
        x1 = max(x1, placement.lefts[i] + ink.maxX)
        y0 = min(y0, placement.baselines[i] + ink.minY)
        y1 = max(y1, placement.baselines[i] + ink.maxY)
    }
    if (x0 > x1) return null
    val pad = spread + INK_PAD
    return Box(x0 - pad, y0 - pad, x1 - x0 + 2 * pad, y1 - y0 + 2 * pad)
}

/**
 * The text of a text layer set in its box: at fontSize, or, when the layer has a fit, at the largest size from
 * fit.maxSize down to fit.minSize that wraps within the allowed lines and the box height.
 */
internal fun planText(layer: TextLayer, renderContext: RenderContext): LayerPlan {
    val box = layerBox(layer)
    val resolved = renderContext.fonts.resolve(layer.font, renderContext.tokens)
    val text = applyTransform(layer.text, layer.transform, renderContext.locale)
    val fit = layer.fit
    val allowed = listOfNotNull(fit?.maxLines, layer.maxLines).minOrNull()
    val laid = chooseLayout(text, resolved.font, layer, box, allowed, renderContext.locale)
    val font = fontBox(resolved.font, laid.size, layer.letterSpacing)
    val placement = place(laid, box, layer.lineHeight, layer.align, layer.verticalAlign, font)
    val overflow = laid.wordTooWide || (allowed != null && laid.lines.size > allowed) ||
        placement.contentHeight > box.height + HEIGHT_TOLERANCE
    val outline = layer.outline?.takeIf { it.width > 0.0 }
    val spread = outline?.width ?: 0.0
    val ink = inkBounds(laid, placement, spread)
    val shadow = shadowSpec(layer.shadow, renderContext)
    val fill = resolveColor(layer.color, renderContext.tokens)
    val accentAt = layer.accent?.let { accent -> accentLineIndex(laid.lines.map { line -> line.width }, accent.line) }
    val accentFill = layer.accent?.takeIf { accentAt != null }?.let { resolveColor(it.color, renderContext.tokens) }
    val outlineColor = outline?.let { resolveColor(it.color, renderContext.tokens) }
    val metrics = metricsFor(
        layer, ink ?: Box(box.x, box.y, 0.0, 0.0), shadow,
        TextMetrics(
            fontSize = laid.size,
            lines = laid.lines.size,
            contentHeight = placement.contentHeight,
            baselines = placement.baselines,
            lineWidths = laid.lines.map { it.width },
            overflow = overflow,
            missingGlyphs = resolved.font.canDisplayUpTo(text.replace("\n", "")) != -1,
            fontFallback = resolved.fallback
        )
    )
    return LayerPlan(metrics, shadow) { g, _ ->
        if (outline != null && outlineColor != null) {
            // The stroke is centered on the glyph edge and the fill covers its inner half, so twice the width shows
            // [width] outside.
            g.color = outlineColor
            g.stroke = BasicStroke((outline.width * 2).toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            laid.lines.forEachIndexed { i, line ->
                if (line.width > 0.0) g.draw(
                    line.layout.getOutline(
                        AffineTransform.getTranslateInstance(placement.lefts[i], placement.baselines[i])
                    )
                )
            }
        }
        g.color = fill
        laid.lines.forEachIndexed { i, line ->
            if (line.width > 0.0) {
                g.color = if (i == accentAt && accentFill != null) accentFill else fill
                line.layout.draw(g, placement.lefts[i].toFloat(), placement.baselines[i].toFloat())
            }
        }
    }
}

/**
 * The line [line] names among the lines that have words ([widths] > 0), or null when fewer than two lines have words: a
 * text on one line is drawn in one color.
 */
internal fun accentLineIndex(widths: List<Double>, line: AccentLine): Int? {
    val worded = widths.indices.filter { widths[it] > 0.0 }
    if (worded.size < 2) return null
    return if (line == AccentLine.FIRST) worded.first() else worded.last()
}

private fun chooseLayout(
    text: String,
    font: Font,
    layer: TextLayer,
    box: Box,
    allowed: Int?,
    locale: Locale
): LaidOutText {
    val fit = layer.fit ?: return breakLines(text, font, layer.fontSize, box.width, layer.letterSpacing, locale)
    val minSize = min(fit.minSize, fit.maxSize)
    return fitText(
        text,
        font,
        fit.maxSize,
        minSize,
        box.width,
        allowed,
        box.height,
        layer.lineHeight,
        layer.letterSpacing,
        locale
    )
        // Nothing fits: draw at the smallest size, as the contract says text is never clipped, and let overflow report
        // it.
        ?: breakLines(text, font, minSize, box.width, layer.letterSpacing, locale)
}

