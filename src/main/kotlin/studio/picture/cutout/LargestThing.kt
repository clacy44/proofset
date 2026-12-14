package io.github.clacy44.creative.studio.picture.cutout

import io.github.clacy44.creative.studio.asset.model.CutoutFacts
import java.awt.image.BufferedImage

/** The alpha of every pixel of [picture], as a share of full. */
private fun alphaOf(picture: BufferedImage, argb: IntArray): FloatArray {
    val w = picture.width
    picture.getRGB(0, 0, w, picture.height, argb, 0, w)

    return FloatArray(argb.size) { (argb[it] ushr 24) / 255f }
}

/**
 * How many separate things the [w] by [h] picture with the alpha [alpha] holds: its 8-connected groups of solid pixels,
 * specks not counted, and at least one. A picture with nothing solid in it holds one.
 */
internal fun piecesOf(alpha: FloatArray, w: Int, h: Int): Int = solidGroupsOf(w, h) { alpha[it] >= SOLID }.pieces.coerceAtLeast(1)

/** How many separate things the cut-out [picture] holds, counted from its pixels as [piecesOf] counts them. */
fun piecesOf(picture: BufferedImage): Int {
    val alpha = alphaOf(picture, IntArray(picture.width * picture.height))

    return piecesOf(alpha, picture.width, picture.height)
}

/**
 * This cut-out with the number of pieces counted again on its own picture, as [piecesOf] counts them. A cut-out that was made
 * smaller is counted again, because the shrink can close a gap between two things, and the stored number must describe the
 * stored file.
 */
internal fun CutOutcome.CutOut.recounted(): CutOutcome.CutOut = CutOutcome.CutOut(cutout, facts.copy(pieces = piecesOf(cutout)), plate)

/**
 * The cut-out [picture] with only its largest thing left: the largest 8-connected group of solid pixels and the soft edge
 * pixels beside it, as [keepMainThing] keeps what it keeps, trimmed to its box. A soft pixel (less than half opaque) stays only
 * when it lies within a few pixels of a solid pixel of the kept thing; one farther away is cleared, so a see-through part wider
 * than a few pixels is lost, as it is in the studio's own cut-out. A soft edge pixel of a dropped thing that lies within that
 * reach of the kept one stays with it. The [facts] come with it: the same canvas, the corner moved by how far the trim moved
 * the picture, the same ground, and one piece. A picture that holds one thing keeps it, trimmed the same way. The picture given
 * is never changed.
 */
fun keepLargest(picture: BufferedImage, facts: CutoutFacts): CutOutcome.CutOut {
    val w = picture.width
    val h = picture.height
    val argb = IntArray(w * h)
    val alpha = alphaOf(picture, argb)
    val groups = solidGroupsOf(w, h) { alpha[it] >= SOLID }
    val largest = groups.sizes.indices.maxByOrNull { groups.sizes[it] }

    if (largest != null)
        keepSolid(alpha, w, h, BooleanArray(alpha.size) { groups.label[it] == largest })

    val box = trimBox(alpha, w, h, TRIM_ALPHA) ?: PixelBox(0, 0, w, h)
    val kept = BufferedImage(box.width, box.height, BufferedImage.TYPE_INT_ARGB)
    val pixels = IntArray(box.width * box.height) {
        val p = (box.y + it / box.width) * w + box.x + it % box.width

        if (alpha[p] <= 0f)
            0
        else
            argb[p]
    }
    kept.setRGB(0, 0, box.width, box.height, pixels, 0, box.width)

    val moved = facts.copy(x = facts.x + box.x, y = facts.y + box.y, pieces = 1)

    return CutOutcome.CutOut(kept, moved, plate = null)
}
