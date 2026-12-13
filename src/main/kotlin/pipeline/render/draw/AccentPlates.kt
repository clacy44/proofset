package io.github.clacy44.creative.pipeline.render.draw

import io.github.clacy44.creative.pipeline.document.style.AccentLine
import io.github.clacy44.creative.pipeline.document.style.AccentTarget
import io.github.clacy44.creative.pipeline.document.style.HAlign
import io.github.clacy44.creative.pipeline.document.style.TextAccent
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.text.LaidOutText
import io.github.clacy44.creative.pipeline.render.text.WordRun
import io.github.clacy44.creative.pipeline.render.text.styledFont
import io.github.clacy44.creative.pipeline.render.text.textRenderContext
import java.awt.Font
import java.awt.geom.Rectangle2D
import kotlin.math.max
import kotlin.math.min

/** How far a plate reaches past the ink of its letters to the sides, in em. */
internal const val PLATE_PAD_X_EM = 0.15

/** How far a plate reaches above the capitals and below the baseline, in em. */
private const val PLATE_PAD_Y_EM = 0.10

/** The least a plate keeps clear of the capitals of the line above and the line below it, in em. */
private const val PLATE_CLEAR_EM = 0.08

/**
 * The least a plate stands from the ink of the word it sits behind, above and below, in em, where it gives way to keep [LINE_INK_CLEAR_EM] of the ink of the line above or below:
 * the plate's usual pad ([PLATE_PAD_Y_EM]) shortens to this and no further.
 */
internal const val PLATE_LEAST_PAD_EM = 0.03

/** One plated piece: the line it is on and its characters [from] to [to] of that line. */
internal class PlatePiece(
    val line: Int,
    val from: Int,
    val to: Int
)

/**
 * The room a plate takes to each side of the letters it sits behind, in em: 0 for an accent with no plate. A text with a plate is broken
 * as if its column were this much narrower on both sides, the one number that the fit, the measure and the drawer share.
 */
fun plateInsetEm(accent: TextAccent?): Double = if (accent?.plate != null) PLATE_PAD_X_EM else 0.0

/** The line a plate's inset depends on: the line of a line accent with a plate (the inset applies only where that line shows), else null. */
fun plateLineOf(accent: TextAccent?): AccentLine? = accent?.takeIf { it.plate != null && it.target == AccentTarget.LINE }?.line

/** The pieces of [laid] that [accent] sets on a plate: the line [accentAt] whole for a line accent, the characters of [run] on each line for a word. */
internal fun platePieces(laid: LaidOutText, accent: TextAccent, accentAt: Int?, run: WordRun?): List<PlatePiece> {
    if (accent.target == AccentTarget.LINE)
        return accentAt?.let { listOf(PlatePiece(it, 0, laid.lines[it].length)) }.orEmpty()

    val word = run ?: return emptyList()

    return laid.lines.mapIndexedNotNull { i, line ->
        val from = max(word.start, line.start) - line.start
        val to = min(word.end, line.start + line.length) - line.start

        if (from < to && line.width > 0.0) PlatePiece(i, from, to) else null
    }
}

/**
 * The lines' left edges moved in by the plate's pad where a plated piece starts the line (left alignment) or ends it (right alignment), so
 * that the plate's outer edge meets the column and the unplated lines stay flush with it.
 */
internal fun platedLefts(laid: LaidOutText, lefts: List<Double>, pieces: List<PlatePiece>, align: HAlign): List<Double> {
    val pad = PLATE_PAD_X_EM * laid.size

    return lefts.mapIndexed { i, left ->
        val piece = pieces.firstOrNull { it.line == i }
        val line = laid.lines[i]

        when {
            piece == null -> left
            align == HAlign.LEFT && piece.from == 0 -> left + pad
            align == HAlign.RIGHT && piece.to >= line.length -> left - pad
            else -> left
        }
    }
}

/** The height of a capital of [font] at [size] px. */
private fun plateCapHeight(font: Font, size: Double): Double =
    styledFont(font, size).createGlyphVector(textRenderContext, "H").visualBounds.height

/**
 * The plates behind [pieces], one rectangle each in artboard coordinates: from the ink of the piece less [PLATE_PAD_X_EM] to its ink plus
 * the same, and from the capitals' top less [PLATE_PAD_Y_EM] to the ink's foot plus the same, clamped to the plate's own line band so that it
 * never comes within [PLATE_CLEAR_EM] of the capitals of the line above or below, and then to keep [LINE_INK_CLEAR_EM] of the ink of the line above and below
 * (a script tail, an accented capital) by shortening its pad over the word's ink as far as [PLATE_LEAST_PAD_EM]; where both cannot hold the plate keeps its least pad and the ink
 * stays over it. A plate the clamp leaves no taller than a capital is left out, and [leftOut] says so.
 */
internal fun plateShapes(
    laid: LaidOutText,
    placement: Placement,
    pieces: List<PlatePiece>,
    font: Font,
    box: Box,
    leftOut: MutableList<PlatePiece>
): List<Rectangle2D> {
    val size = laid.size
    val cap = plateCapHeight(font, size)

    return pieces.mapNotNull { piece ->
        val line = laid.lines[piece.line]
        val ink = line.layout.getBlackBoxBounds(piece.from, piece.to).bounds2D
        val baseline = placement.baselines[piece.line]
        val left = placement.lefts[piece.line]
        val x0 = max(left + ink.minX - PLATE_PAD_X_EM * size, box.x)
        val x1 = min(left + ink.maxX + PLATE_PAD_X_EM * size, box.x + box.width)
        var top = baseline - max(cap, -ink.minY) - PLATE_PAD_Y_EM * size
        var bottom = baseline + max(ink.maxY, 0.0) + PLATE_PAD_Y_EM * size
        // The plate stays inside the layer's own box (the safe-area check measures the box), whose foot lies nearer the baseline than the pad.
        top = max(top, box.y)
        bottom = min(bottom, box.y + box.height)

        if (piece.line > 0)
            top = max(top, placement.baselines[piece.line - 1] + PLATE_CLEAR_EM * size)

        if (piece.line < laid.lines.size - 1)
            bottom = min(bottom, placement.baselines[piece.line + 1] - cap - PLATE_CLEAR_EM * size)

        // The plate keeps LINE_INK_CLEAR_EM clear of the ink of the neighboring lines (the tail of a letter above, the ascender of a letter below) by shortening its pad over the word's ink, no further than the least pad.
        val clear = LINE_INK_CLEAR_EM * size
        val inkTop = baseline - max(cap, -ink.minY)
        val inkFoot = baseline + max(ink.maxY, 0.0)

        if (piece.line > 0) {
            val above = laid.lines[piece.line - 1]
            val reach = placement.baselines[piece.line - 1] + above.layout.bounds.maxY + clear

            if (above.width > 0.0 && reach > top)
                inkEdgeOver(above.layout, placement.lefts[piece.line - 1], x0, x1, lowest = true)?.let { tail ->
                    top = max(top, min(placement.baselines[piece.line - 1] + tail + clear, inkTop - PLATE_LEAST_PAD_EM * size))
                }
        }

        if (piece.line < laid.lines.size - 1) {
            val below = laid.lines[piece.line + 1]
            val reach = placement.baselines[piece.line + 1] + below.layout.bounds.minY - clear

            if (below.width > 0.0 && reach < bottom)
                inkEdgeOver(below.layout, placement.lefts[piece.line + 1], x0, x1, lowest = false)?.let { rise ->
                    bottom = min(bottom, max(placement.baselines[piece.line + 1] + rise - clear, inkFoot + PLATE_LEAST_PAD_EM * size))
                }
        }

        if (bottom - top < cap) {
            leftOut += piece
            null
        } else
            Rectangle2D.Double(x0, top, x1 - x0, bottom - top)
    }
}
