package io.github.clacy44.creative.pipeline.render.draw

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.TextAccent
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
import io.github.clacy44.creative.pipeline.render.text.TextMemo
import io.github.clacy44.creative.pipeline.render.text.WordRun
import io.github.clacy44.creative.pipeline.render.text.accentSetsWord
import io.github.clacy44.creative.pipeline.render.text.applyTransform
import io.github.clacy44.creative.pipeline.render.text.breakLines
import io.github.clacy44.creative.pipeline.render.text.layoutText
import io.github.clacy44.creative.pipeline.render.text.fitText
import io.github.clacy44.creative.pipeline.render.text.styledFont
import io.github.clacy44.creative.pipeline.render.text.textRenderContext
import io.github.clacy44.creative.pipeline.render.text.wordRunOf
import java.awt.BasicStroke
import java.awt.Font
import java.awt.geom.AffineTransform
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

private const val HEIGHT_TOLERANCE = 0.5
private const val INK_PAD = 0.5

/** The vertical numbers of a font at one size; first baseline centered in the line pitch. */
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
    val leads = lineLeads(laid, lineHeight, align)
    val contentHeight = textHeightOf(laid, lineHeight, align, leads)

    val top = when (vertical) {
        VAlign.TOP -> box.y
        VAlign.MIDDLE -> box.y + (box.height - contentHeight) / 2
        VAlign.BOTTOM -> box.y + box.height - contentHeight
    }

    val first = top + (pitch - (font.ascent + font.descent)) / 2 + font.ascent
    val baselines = laid.lines.indices.map { first + it * pitch + leads.take(it + 1).sum() }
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
        if (line.width <= 0.0)
            return@forEachIndexed

        val ink = line.layout.bounds
        x0 = min(x0, placement.lefts[i] + ink.minX)
        x1 = max(x1, placement.lefts[i] + ink.maxX)
        y0 = min(y0, placement.baselines[i] + ink.minY)
        y1 = max(y1, placement.baselines[i] + ink.maxY)
    }

    if (x0 > x1)
        return null

    val pad = spread + INK_PAD

    return Box(
        x = x0 - pad,
        y = y0 - pad,
        width = x1 - x0 + 2 * pad,
        height = y1 - y0 + 2 * pad
    )
}

/**
 * The text of a text layer set in its box: at fontSize, or, when the layer has a fit, at the largest size from
 * fit.maxSize down to fit.minSize that wraps within the allowed lines and the box height.
 */
internal fun planText(layer: Layer.Text, renderContext: RenderContext): LayerPlan {
    val box = layerBox(layer)
    val resolved = renderContext.fonts.resolve(layer.font, renderContext.tokens)
    val text = applyTransform(layer.text, layer.transform, renderContext.locale)

    val fit = layer.fit
    val allowed = listOfNotNull(fit?.maxLines, layer.maxLines).minOrNull()
    val lineAccent = layer.accent?.takeIf { it.target == AccentTarget.LINE }

    // A word accent is part of the layout, so that the line is broken as it is drawn; a line accent colors a whole line.
    val wordRun = layer.accent?.takeIf { it.target != AccentTarget.LINE }
        ?.let { wordRunOf(text, it, resolveColor(it.color, renderContext.tokens), renderContext) }
    val laid = chooseLayout(
        text = text,
        font = resolved.font,
        layer = layer,
        box = box,
        allowed = allowed,
        locale = renderContext.locale,
        run = wordRun,
        insetEm = plateInsetEm(layer.accent),
        lineAccent = plateLineOf(layer.accent),
        memo = renderContext.fonts.textMemo
    )
    val font = fontBox(resolved.font, laid.size, layer.letterSpacing)
    val flush = place(
        laid = laid,
        box = box,
        lineHeight = layer.lineHeight,
        align = layer.align,
        vertical = layer.verticalAlign,
        font = font
    )
    val accentWidths = laid.lines.map { it.width }
    val plated = layer.accent?.takeIf { it.plate != null && accentShown(it, text, accentWidths) }
    val plateAt = plated?.takeIf { it.target == AccentTarget.LINE }?.let { accentLineIndex(accentWidths, it.line) }
    val pieces = plated?.let { platePieces(laid, it, plateAt, wordRun) }.orEmpty()
    val placement = Placement(flush.baselines, platedLefts(laid, flush.lefts, pieces, layer.align), flush.contentHeight)
    val plateLeftOut = mutableListOf<PlatePiece>()
    val plates = if (pieces.isEmpty()) emptyList() else plateShapes(laid, placement, pieces, resolved.font, box, plateLeftOut)
    val plateColor = layer.accent?.plate?.takeIf { plates.isNotEmpty() }?.let { resolveColor(it.color, renderContext.tokens) }

    val tooManyLines = allowed != null && laid.lines.size > allowed
    val tooTall = placement.contentHeight > box.height + HEIGHT_TOLERANCE
    val overflow = laid.wordTooWide || tooManyLines || tooTall
    val outline = layer.outline?.takeIf { it.width > 0.0 }
    val spread = outline?.width ?: 0.0
    val ink = inkBounds(laid, placement, spread)

    val shadow = shadowSpec(layer.shadow, renderContext)
    val fill = resolveColor(layer.color, renderContext.tokens)
    val accentAt = lineAccent?.let { accent -> accentLineIndex(laid.lines.map { line -> line.width }, accent.line) }
    val accentFill = lineAccent?.takeIf { accentAt != null }?.let { resolveColor(it.color, renderContext.tokens) }
    val outlineColor = outline?.let { resolveColor(it.color, renderContext.tokens) }

    val inkBox = ink ?: Box(x = box.x, y = box.y, width = 0.0, height = 0.0)
    val bounds = plates.fold(inkBox) { acc, plate ->
        val x0 = min(acc.x, plate.minX)
        val y0 = min(acc.y, plate.minY)
        Box(x0, y0, max(acc.x + acc.width, plate.maxX) - x0, max(acc.y + acc.height, plate.maxY) - y0)
    }
    val textMetrics = TextMetrics(
        fontSize = laid.size,
        lines = laid.lines.size,
        contentHeight = placement.contentHeight,
        baselines = placement.baselines,
        lineWidths = laid.lines.map { it.width },
        overflow = overflow,
        missingGlyphs = resolved.font.canDisplayUpTo(text.replace("\n", "")) != -1,
        fontFallback = resolved.fallback,
        plateLeftOut = plateLeftOut.size,
        accentFaceLast = accentFaceOnLastLine(laid, wordRun)
    )
    val metrics = metricsFor(layer = layer, bounds = bounds, shadow = shadow, text = textMetrics)

    return LayerPlan(metrics, shadow) { g, _ ->
        if (plateColor != null) {
            g.color = plateColor
            plates.forEach { g.fill(it) }
        }

        if (outline != null && outlineColor != null) {
            // The stroke is centered on the glyph edge and the fill covers its inner half, so twice the width shows
            // [width] outside.
            g.color = outlineColor
            g.stroke = BasicStroke((outline.width * 2).toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
            laid.lines.forEachIndexed { i, line ->
                if (line.width > 0.0) {
                    val origin = AffineTransform.getTranslateInstance(placement.lefts[i], placement.baselines[i])
                    g.draw(line.layout.getOutline(origin))
                }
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
 * The line [line] names among the lines that have words ([widths] > 0), or null when fewer than two lines have words (three
 * for the middle line, which is the one at half the count): a text on one line is drawn in one color.
 */
internal fun accentLineIndex(widths: List<Double>, line: AccentLine): Int? {
    val worded = widths.indices.filter { widths[it] > 0.0 }

    if (worded.size < if (line == AccentLine.MIDDLE) 3 else 2)
        return null

    return when (line) {
        AccentLine.FIRST -> worded.first()
        AccentLine.MIDDLE -> worded[worded.size / 2]
        AccentLine.LAST -> worded.last()
    }
}

/**
 * Whether [accent] colors anything of a text ([text], laid out in lines of [lineWidths]): the line it names when it is a
 * line accent (see [accentLineIndex]), or the word it names when it is a word accent (a text of one word is drawn in one
 * color).
 */
internal fun accentShown(accent: TextAccent, text: String, lineWidths: List<Double>): Boolean =
    if (accent.target == AccentTarget.LINE) accentLineIndex(lineWidths, accent.line) != null else accentSetsWord(text, accent)

private fun chooseLayout(
    text: String,
    font: Font,
    layer: Layer.Text,
    box: Box,
    allowed: Int?,
    locale: Locale,
    run: WordRun?,
    insetEm: Double,
    lineAccent: AccentLine?,
    memo: TextMemo?
): LaidOutText {
    val fit = layer.fit ?: return layoutText(
        text = text,
        font = font,
        size = layer.fontSize,
        maxWidth = box.width,
        letterSpacing = layer.letterSpacing,
        maxLines = null,
        locale = locale,
        run = run,
        insetEm = insetEm,
        lineAccent = lineAccent,
        memo = memo
    ) ?: breakLines(
        text = text,
        font = font,
        size = layer.fontSize,
        maxWidth = box.width - 2 * insetEm * layer.fontSize,
        letterSpacing = layer.letterSpacing,
        locale = locale,
        run = run
    )
    val minSize = min(fit.minSize, fit.maxSize)
    val fitted = fitText(
        text = text,
        font = font,
        maxSize = fit.maxSize,
        minSize = minSize,
        width = box.width,
        maxLines = allowed,
        height = box.height,
        lineHeight = layer.lineHeight,
        letterSpacing = layer.letterSpacing,
        locale = locale,
        run = run,
        insetEm = insetEm,
        lineAccent = lineAccent,
        memo = memo,
        align = layer.align
    )

    // Nothing fits: draw at the smallest size, as text is never clipped, and let overflow report
    // it.
    return fitted ?: breakLines(
        text = text,
        font = font,
        size = minSize,
        maxWidth = box.width - 2 * insetEm * minSize,
        letterSpacing = layer.letterSpacing,
        locale = locale,
        run = run
    )
}

