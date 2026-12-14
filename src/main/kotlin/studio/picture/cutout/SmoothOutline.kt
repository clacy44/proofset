package io.github.clacy44.creative.studio.picture.cutout

/** How far, in pixels, the line across the outline is followed to each side of it. */
private const val INWARD = 6

/** How many levels inside the ground limit a pixel outside the cut may be and still count as a piece of the product. */
private const val GROUND_SLACK = 4

/**
 * The largest share of the outline that may end in a smooth shade of the product; above it the cut is refused. It sits
 * between the two shares measured: the largest on a cut that was whole, about 0.018 (a pale cap with a blurred edge), and the
 * one of the photograph that showed the fault, about 0.046.
 */
internal const val SMOOTH_OUTLINE_MOST = 0.036

/**
 * The share of the cut's outline where the product ends in a smooth shade instead of at an edge. Above [SMOOTH_OUTLINE_MOST]
 * the cut is refused, because a pale part of the product that fades into the ground went with the ground.
 *
 * The outline is measured on the final, softened cut: every shown pixel with a neighbor that is not shown. An outline pixel
 * counts when all of these hold along the line from the pixel across the outline:
 * - its step in color to the pixel just outside is no more than [STEP_LIMIT], so there is no edge between them;
 * - the pixel [INWARD] pixels in is shown and no further from [ground] than [limit] and one more such step, so the product
 *   is still near the ground's color there;
 * - the pixel [INWARD] pixels out is inside the picture and not shown; and
 * - that pixel is further from [ground] than [limit] less [GROUND_SLACK], so it is a piece of the product and no ground.
 *
 * The first two find shown pixels that stand beside a pixel that is not shown, whichever step took it (the flood, the
 * shadow step, the soft edge or the solid-keeping step), with no step in color between them. The last two tell the two ways
 * that happens apart: past the soft rim of a product with a sharp edge the ground comes back within a few pixels, while
 * past the cut of a pale part that went with the ground the product's own color goes on. Only photographs are measured
 * this way: a key color is chosen away from the product's colors, so no part of the product is near it, and the key has its
 * own edge mend and glass steps, which change the outline on purpose.
 *
 * What it cannot see: a uniform pale part within [STEP_LIMIT] of the ground's color, which the flood takes whole, so that
 * the outline then runs along the real edge of what is left; a fault on a long outline, which the rest of the outline
 * dilutes below [SMOOTH_OUTLINE_MOST]; and, because the line is followed [INWARD] pixels to each side, a fault or a part of
 * the product thinner than [INWARD] pixels, such as a part that fades so steeply that fewer pixels of it went with the
 * ground.
 */
internal fun smoothOutlineShare(rgb: IntArray, alpha: FloatArray, w: Int, h: Int, ground: Int, limit: Int): Double {
    val near = limit + STEP_LIMIT
    val product = limit - GROUND_SLACK
    var outline = 0
    var smooth = 0

    for (p in alpha.indices) {
        if (alpha[p] <= 0f)
            continue

        val x = p % w
        val y = p / w
        var onOutline = false
        var throughShade = false

        for (k in 0 until 4) {
            val ox = x + stepX[k]
            val oy = y + stepY[k]

            if (ox < 0 || oy < 0 || ox >= w || oy >= h || alpha[oy * w + ox] > 0f)
                continue

            onOutline = true
            val ix = x - INWARD * stepX[k]
            val iy = y - INWARD * stepY[k]
            val fx = x + INWARD * stepX[k]
            val fy = y + INWARD * stepY[k]

            if (ix < 0 || iy < 0 || ix >= w || iy >= h || fx < 0 || fy < 0 || fx >= w || fy >= h)
                continue

            val inside = iy * w + ix
            val far = fy * w + fx
            val noStep = distance(rgb[p], rgb[oy * w + ox]) <= STEP_LIMIT
            val stillGround = alpha[inside] > 0f && distance(rgb[inside], ground) <= near
            val notGround = alpha[far] <= 0f && distance(rgb[far], ground) > product

            if (noStep && stillGround && notGround)
                throughShade = true
        }

        if (onOutline)
            outline++

        if (throughShade)
            smooth++
    }

    return if (outline == 0) 0.0 else smooth.toDouble() / outline
}
