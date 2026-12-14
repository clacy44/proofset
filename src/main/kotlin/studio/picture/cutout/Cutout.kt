package io.github.clacy44.creative.studio.picture.cutout

import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import io.github.clacy44.creative.studio.asset.model.CutoutFacts
import java.awt.image.BufferedImage

/** The sentence for a picture that is not one product on one plain color with space around it. */
const val NOT_PLAIN =
    "The studio can remove a background only when the product stands whole on one plain color with space around it, and this picture is not like that. " +
        "Use such a photograph, or generate the product alone."

/** The sentence for a picture in which a second thing, as large as a part of the product, stands on the background. */
const val MANY_THINGS =
    "This picture shows more than one thing on its background, " +
        "so the studio cannot tell which one is the product."

/** The sentence for a product whose edge is too close in color to its background to be followed. */
const val EDGE_LOST =
    "The edge of the product is too close in color to its background, " +
        "so the studio could not cut it out cleanly."

/** What [cutOut] made of a picture. */
sealed interface CutOutcome {
    /**
     * The product alone ([cutout], trimmed to the product plus two pixels, with transparency), where it stood ([facts])
     * and the picture without it ([plate], in the size of the source; null when the source was already transparent, so
     * there was no background to keep).
     */
    class CutOut(
        val cutout: BufferedImage,
        val facts: CutoutFacts,
        val plate: BufferedImage?
    ) : CutOutcome

    /** The picture cannot be cut out; [sentence] says why, in words for the person who chose it. */
    data class NotCut(val sentence: String) : CutOutcome
}

private const val GROUND_MARGIN = 8
private const val GROUND_LEAST = 12
private const val GROUND_MOST = 36
private const val COVERAGE = 0.9
internal const val TRIM_ALPHA = 0.02
internal const val TRANSPARENT_SHARE = 0.01
internal const val TRANSPARENT_BELOW = 16

/**
 * Removes the plain ground a product photograph stands on. The product must be one thing, whole, on one plain color
 * ([measurePicture] says so); the ground is found from the picture's border inwards, a cast shadow below the middle of
 * the product is taken with it, and the edge is made soft by how far each pixel is from the ground beside it. A picture
 * that is already transparent is only trimmed. The source is never changed.
 *
 * The answer holds the cut-out, where it stood in the source, and the plate: the source with the product and its shadow
 * taken out and the ground drawn across the gap, row by row. A picture that cannot be cut out is a [CutOutcome.NotCut]
 * with the sentence to show the person; that includes a photograph in which more than the allowed share of the outline
 * ends in a smooth shade of the product ([smoothOutlineShare]), where a pale part of the product went with the ground.
 */
fun cutOut(image: BufferedImage): CutOutcome {
    val w = image.width
    val h = image.height
    val argb = IntArray(w * h)
    image.getRGB(0, 0, w, h, argb, 0, w)
    val transparent = TRANSPARENT_SHARE * argb.size

    if (image.colorModel.hasAlpha() && argb.count { (it ushr 24) < TRANSPARENT_BELOW } >= transparent)
        return alreadyCut(argb, w, h)

    val facts = measurePicture(image)
    val subject = facts.subject
    val groundColor = facts.ground

    if (facts.kind != PictureKind.PACK_SHOT || subject == null || groundColor == null)
        return CutOutcome.NotCut(NOT_PLAIN)

    val rgb = IntArray(argb.size) { flatOnWhite(argb[it]) }
    val ground = (groundColor.red shl 16) or (groundColor.green shl 8) or groundColor.blue
    val limit = (spreadOfBorder(rgb, w, h, ground) + GROUND_MARGIN).coerceIn(GROUND_LEAST, GROUND_MOST)

    val removed = groundRegion(rgb, w, h, ground, limit)
    val groundOnly = removed.copyOf()
    val middle = (subject.y + subject.h / 2) * h
    shadowRegion(
        rgb = rgb,
        w = w,
        h = h,
        ground = ground,
        removed = removed,
        fromRow = middle
    )
    val under = HashMap<Int, Int>()
    val alpha = softEdge(rgb, w, h, removed, under, limit)
    val edgeAlpha = alpha.copyOf()

    // On a key color the edge mend, the glass and opening step and the spill limit run here, on the whole picture and
    // before the one thing is kept and the box measured, so that an opening that let the ground through is no product
    // and the specks it frees are dropped as specks are; the alpha is then what that step left.
    val pixels = IntArray(argb.size) {
        val a = alpha[it]

        if (a <= 0f)
            0
        else
            colorOf(rgb[it], if (a < 1f) under[it] else null, a)
    }
    var glass: BooleanArray? = null

    if (keyHueOf(ground) != null) {
        glass = removeKeySpill(pixels, w, h, ground)

        for (p in pixels.indices)
            alpha[p] = (pixels[p] ushr 24) / 255f
    }

    // One mask says what is solid, for the one thing and for the box: what was solid before the edge mend and is still
    // shown, and the see-through glass.
    val solid = glass?.let { g -> BooleanArray(alpha.size) { (edgeAlpha[it] >= SOLID && alpha[it] > 0f) || g[it] } }

    if (!keepMainThing(alpha, w, h, solid))
        return CutOutcome.NotCut(MANY_THINGS)

    val boxed = if (solid == null) alpha else FloatArray(alpha.size) { if (solid[it] && alpha[it] > 0f) 1f else 0f }
    val box = solidBox(boxed, w, h) ?: return CutOutcome.NotCut(EDGE_LOST)
    val tooNarrow = box.width < COVERAGE * subject.w * w
    val tooShort = box.height < COVERAGE * subject.h * h

    if (tooNarrow || tooShort)
        return CutOutcome.NotCut(EDGE_LOST)

    // On a photograph a pale part of the product can fade into the ground so smoothly that the flood takes it.
    if (keyHueOf(ground) == null && smoothOutlineShare(rgb, alpha, w, h, ground, limit) > SMOOTH_OUTLINE_MOST)
        return CutOutcome.NotCut(EDGE_LOST)

    val trimmed = trimBox(
        alpha = alpha,
        w = w,
        h = h,
        least = TRIM_ALPHA
    )
    val outer = trimmed ?: return CutOutcome.NotCut(EDGE_LOST)
    val cut = BufferedImage(outer.width, outer.height, BufferedImage.TYPE_INT_ARGB)
    val cutPixels = IntArray(outer.width * outer.height)

    for (y in 0 until outer.height) {
        for (x in 0 until outer.width) {
            val p = (outer.y + y) * w + outer.x + x
            cutPixels[y * outer.width + x] = if (alpha[p] <= 0f) 0 else pixels[p]
        }
    }

    cut.setRGB(0, 0, outer.width, outer.height, cutPixels, 0, outer.width)

    val hex = "#%02X%02X%02X".format(groundColor.red, groundColor.green, groundColor.blue)
    val cutFacts = CutoutFacts(
        canvasWidth = w,
        canvasHeight = h,
        x = outer.x,
        y = outer.y,
        ground = hex
    )
    val filled = BooleanArray(argb.size) { alpha[it] > 0f || (removed[it] && !groundOnly[it]) }
    val plate = plateOf(
        rgb = rgb,
        w = w,
        h = h,
        ground = ground,
        filled = filled,
        groundOnly = groundOnly,
        fromRow = middle
    )

    return CutOutcome.CutOut(cut, cutFacts, plate)
}

/** The cut-out of a picture that already has transparency: trimmed, and with no ground to name. */
private fun alreadyCut(argb: IntArray, w: Int, h: Int): CutOutcome {
    val alpha = FloatArray(argb.size) { (argb[it] ushr 24) / 255f }
    val trimmed = trimBox(
        alpha = alpha,
        w = w,
        h = h,
        least = TRIM_ALPHA
    )
    val box = trimmed ?: return CutOutcome.NotCut(NOT_PLAIN)
    val cut = BufferedImage(box.width, box.height, BufferedImage.TYPE_INT_ARGB)
    val pixels = IntArray(box.width * box.height) { argb[(box.y + it / box.width) * w + box.x + it % box.width] }
    cut.setRGB(0, 0, box.width, box.height, pixels, 0, box.width)

    val facts = CutoutFacts(
        canvasWidth = w,
        canvasHeight = h,
        x = box.x,
        y = box.y,
        ground = null
    )

    return CutOutcome.CutOut(cutout = cut, facts = facts, plate = null)
}
