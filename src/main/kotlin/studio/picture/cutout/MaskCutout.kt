package io.github.clacy44.creative.studio.picture.cutout

import io.github.clacy44.creative.studio.asset.model.CutoutFacts
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/** How far the answer's shape may be from the photograph's: one percent of the photograph's width over its height. */
private const val SHAPE_TOLERANCE = 0.01

/**
 * The product of [original] cut out by the see-through part of [answer], a service's picture of the same photograph. Only
 * the answer's alpha is read: every pixel of the cut-out has the color of [original] at its place, never the service's
 * color. An answer of another size is drawn to the original's size first, and one of another shape (more than one
 * percent apart) is not used. An answer that is see-through in less than the share of a picture the studio counts as already
 * cut out is not used either, because a cut-out of the whole photograph is no cut-out. Specks are dropped as the studio's
 * own cut-out drops them; when the mask keeps more than one thing, all of them stay, and the cut-out's facts and the
 * outcome say how many things it holds.
 */
fun cutOutWithMask(original: BufferedImage, answer: BufferedImage): MaskOutcome {
    if (!answer.colorModel.hasAlpha())
        return MaskOutcome.Unusable(MaskProblem.NO_ALPHA)

    val w = original.width
    val h = original.height
    val shapeGap = abs(answer.width.toDouble() / answer.height - w.toDouble() / h) / (w.toDouble() / h)

    if (shapeGap > SHAPE_TOLERANCE)
        return MaskOutcome.Unusable(MaskProblem.OTHER_SHAPE)

    val mask = maskAt(answer, w, h)

    if (mask.count { (it ushr 24) < TRANSPARENT_BELOW } < TRANSPARENT_SHARE * mask.size)
        return MaskOutcome.Unusable(MaskProblem.NO_ALPHA)

    val alpha = FloatArray(w * h) { (mask[it] ushr 24) / 255f }
    val kept = alpha.copyOf()
    val oneThing = keepMainThing(kept, w, h)
    val used = if (oneThing) kept else alpha
    val box = trimBox(used, w, h, TRIM_ALPHA) ?: return MaskOutcome.Unusable(MaskProblem.NOTHING_KEPT)

    val colors = original.getRGB(0, 0, w, h, null, 0, w)
    val cut = BufferedImage(box.width, box.height, BufferedImage.TYPE_INT_ARGB)
    val pixels = IntArray(box.width * box.height) {
        val p = (box.y + it / box.width) * w + box.x + it % box.width
        val a = (used[p] * 255).roundToInt()

        if (a == 0)
            0
        else
            (a shl 24) or (colors[p] and 0xFFFFFF)
    }
    cut.setRGB(0, 0, box.width, box.height, pixels, 0, box.width)

    val facts = CutoutFacts(
        canvasWidth = w,
        canvasHeight = h,
        x = box.x,
        y = box.y,
        ground = null,
        pieces = piecesOf(used, w, h)
    )

    return MaskOutcome.Cut(CutOutcome.CutOut(cut, facts, plate = null), severalThings = facts.pieces > 1)
}

/** The pixels of [answer] at [w] by [h], drawn smoothly to that size when it has another. */
private fun maskAt(answer: BufferedImage, w: Int, h: Int): IntArray {
    if (answer.width == w && answer.height == h)
        return answer.getRGB(0, 0, w, h, null, 0, w)

    val drawn = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    val g = drawn.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
    g.drawImage(answer, 0, 0, w, h, null)
    g.dispose()

    return drawn.getRGB(0, 0, w, h, null, 0, w)
}

/**
 * This cut-out made [s] times as large. The picture is drawn smoothly at its scaled size rounded down to whole pixels (at
 * least one), and the canvas and the corner are scaled and rounded down the same way, so that the box stays inside the
 * canvas. The ground is kept. A scaled cut-out lands where the full one would. The number of pieces is copied, not counted again:
 * a smooth shrink can close a narrow gap, so a caller that stores the result counts it with [recounted].
 */
internal fun CutOutcome.CutOut.scaledBy(s: Double): CutOutcome.CutOut {
    val width = floor(cutout.width * s).toInt().coerceAtLeast(1)
    val height = floor(cutout.height * s).toInt().coerceAtLeast(1)
    val scaled = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    val g = scaled.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
    g.drawImage(cutout, 0, 0, width, height, null)
    g.dispose()

    val scaledFacts = CutoutFacts(
        canvasWidth = floor(facts.canvasWidth * s).toInt(),
        canvasHeight = floor(facts.canvasHeight * s).toInt(),
        x = floor(facts.x * s).toInt(),
        y = floor(facts.y * s).toInt(),
        ground = facts.ground,
        pieces = facts.pieces
    )

    return CutOutcome.CutOut(scaled, scaledFacts, plate)
}
