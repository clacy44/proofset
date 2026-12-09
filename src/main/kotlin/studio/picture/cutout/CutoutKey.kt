package io.github.clacy44.creative.studio.picture.cutout

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val KEY_SATURATION = 96
private const val KEY_LEAD = 64
private const val MEND_REACH = 4
private const val MEND_SEARCH = 9
private const val MEND_MIN_SPAN = 64
private const val MEND_OFF_LINE = 64
private const val MEND_DROP = 0.08
private const val MEND_KEEP = 0.02
private const val MEND_KEY_LIKE = 64

/**
 * The least key share (how much of a kept pixel is the key color) at which a pixel is the ground seen whole, an
 * opening or perfectly clear glass, and becomes transparent.
 */
private const val S_CLEAR = 0.85

/**
 * The least key share at which a pixel is see-through glass, not product with a little spill: from here its alpha falls
 * and its color loses the key's chroma in full.
 */
private const val S_GLASS = 0.50

/** The three key colors a generated product is shot on, by the hue a product picture must not lean to. */
internal enum class KeyHue { MAGENTA, GREEN, BLUE }

/**
 * The hue of [ground] when it is a saturated key color (its largest channel is at least [KEY_SATURATION] above its
 * smallest and one hue leads by [KEY_LEAD]), else null: a photograph's cream or white has none.
 */
internal fun keyHueOf(ground: Int): KeyHue? {
    val r = (ground shr 16) and 0xFF
    val g = (ground shr 8) and 0xFF
    val b = ground and 0xFF

    if (max(r, max(g, b)) - min(r, min(g, b)) < KEY_SATURATION)
        return null

    return when {
        r - g >= KEY_LEAD && b - g >= KEY_LEAD -> KeyHue.MAGENTA
        g - r >= KEY_LEAD && g - b >= KEY_LEAD -> KeyHue.GREEN
        b - r >= KEY_LEAD && b - g >= KEY_LEAD -> KeyHue.BLUE
        else -> null
    }
}

/**
 * Takes a saturated key color out of the edge and the body of a cut-out ([pixels], ARGB of [w] x [h], changed in
 * place): first the rim of the old ground is mended by [mendKeyEdge], then each pixel is either glass or opening
 * ([showThrough], where its key share is at least [S_GLASS]) or has its spill limited by [limitSpill]. A [ground] that
 * is no key color changes nothing. Returns the pixels that stay as glass (see-through but not gone). A pixel that is
 * the ground seen whole after the first mend is opened before the second, and the rim round it is mended again with it
 * gone, so the edge inside an opening is mended as the outer edge is. The glass is limited by [limitSpill] after the
 * backdrop is let through, so that what the share rule leaves is no lean to the key.
 */
internal fun removeKeySpill(pixels: IntArray, w: Int, h: Int, ground: Int): BooleanArray {
    if (keyHueOf(ground) == null)
        return BooleanArray(pixels.size)

    val key = intArrayOf((ground shr 16) and 0xFF, (ground shr 8) and 0xFF, ground and 0xFF)
    val z = key.indices.minByOrNull { key[it] } ?: return BooleanArray(pixels.size)
    val leading = key.indices.filter { it != z && key[it] - key[z] >= KEY_LEAD }

    mendKeyEdge(pixels, w, h, ground)
    val opened = BooleanArray(pixels.size) {
        (pixels[it] ushr 24) > 0 && keyShare(
            p = pixels[it],
            key = key,
            z = z,
            leading = leading
        ) >= S_CLEAR
    }

    if (opened.any { it }) {
        for (i in pixels.indices)
            if (opened[i])
                pixels[i] = 0

        val again = pixels.copyOf()
        mendKeyEdge(
            pixels = again,
            w = w,
            h = h,
            ground = ground
        )
        val nearOpened = dilated(
            set = opened,
            w = w,
            h = h,
            reach = MEND_REACH
        )

        for (i in pixels.indices)
            if (nearOpened[i])
                pixels[i] = again[i]
    }

    val mended = pixels.copyOf()
    limitSpill(pixels, ground)
    val glass = showThrough(pixels, mended, key, z, leading)
    val glassPixels = IntArray(pixels.size) { if (glass[it]) pixels[it] else 0 }
    limitSpill(glassPixels, ground)

    for (i in pixels.indices)
        if (glass[i])
            pixels[i] = glassPixels[i]

    return glass
}

/**
 * The key share of the ARGB pixel [p] against [key] (its channels), with [z] the key's smallest channel and [leading]
 * the channels it leads z by at least [KEY_LEAD]: the smallest of the pixel's leads over z divided by the key's, and 0
 * when negative.
 */
private fun keyShare(p: Int, key: IntArray, z: Int, leading: List<Int>): Double {
    val share = leading.minOfOrNull {
        (((p shr (16 - 8 * it)) and 0xFF) - ((p shr (16 - 8 * z)) and 0xFF)).toDouble() / (key[it] - key[z])
    }

    return share?.coerceAtLeast(0.0) ?: 0.0
}

/**
 * Lets the backdrop show through the pixels of [pixels] whose key share is [S_GLASS] or more, taking the place of
 * [limitSpill] for them ([mended] is the picture as it was before the spill was limited, ARGB of the same size;
 * [pixels] is changed in place). The key share of a pixel is [keyShare] against the key's channels [key]: z is the
 * key's smallest channel and, for each other channel i where the key leads z by at least [KEY_LEAD], the pixel's lead
 * (p_i - p_z) is divided by the key's lead (k_i - k_z); the share is the smallest of those ratios, and 0 when negative.
 * From [S_CLEAR] the pixel is the ground seen whole and is dropped; between the two, its alpha is scaled by how far the
 * share is below [S_CLEAR] (a full alpha at [S_GLASS], none at [S_CLEAR]) and each channel loses share * (k_i - k_z),
 * so the key's chroma is gone and the neutral glass with its highlights is left. Returns the pixels that were left as
 * glass.
 */
private fun showThrough(pixels: IntArray, mended: IntArray, key: IntArray, z: Int, leading: List<Int>): BooleanArray {
    val glass = BooleanArray(pixels.size)
    val channel = IntArray(3)

    for (i in mended.indices) {
        val p = mended[i]
        val alpha = p ushr 24

        if (alpha == 0)
            continue

        for (k in 0 until 3)
            channel[k] = (p shr (16 - 8 * k)) and 0xFF

        val share = keyShare(p, key, z, leading)

        if (share < S_GLASS)
            continue

        val scaled = if (share >= S_CLEAR) 0 else (alpha * (S_CLEAR - share) / (S_CLEAR - S_GLASS)).roundToInt()

        if (scaled == 0) {
            pixels[i] = 0
            continue
        }

        var rgb = 0

        for (k in 0 until 3)
            rgb = (rgb shl 8) or (channel[k] - share * (key[k] - key[z])).roundToInt().coerceIn(0, 255)

        pixels[i] = (scaled shl 24) or rgb
        glass[i] = true
    }

    return glass
}

/**
 * Mends the edge of a cut-out that was keyed from a saturated [ground]: the soft edge's alpha ramp reaches 1 after a
 * small step, so with a key far from the product's colors a pixel that is half key is still opaque and shows as a rim.
 * Within [MEND_REACH] of the transparent part, a pixel that lies on the line between the key and the product's color
 * just inside it (the nearest pixel that is not near the edge, taken with its neighbors) is given the alpha that line
 * says (the share of the way from the key to the product) and that product color, which a unmixed color at a small
 * share is too noisy to give; a pixel within [MEND_KEY_LIKE] of the key in every channel is the key itself and is
 * dropped. A pixel that is not on that line (within [MEND_OFF_LINE] in every channel), as an orange band at the edge of
 * a dark body is not, is left alone, and so is one that is no more than [MEND_KEEP] more transparent than it was. The
 * edge only ever loses alpha.
 */
internal fun mendKeyEdge(pixels: IntArray, w: Int, h: Int, ground: Int) {
    val gone = BooleanArray(pixels.size) { (pixels[it] ushr 24) < 128 }
    val near = dilated(
        set = gone,
        w = w,
        h = h,
        reach = MEND_REACH
    )
    val inside = BooleanArray(pixels.size) { !near[it] && (pixels[it] ushr 24) == 255 }
    val source = pixels.copyOf()
    val key = doubleArrayOf(
        ((ground shr 16) and 0xFF).toDouble(),
        ((ground shr 8) and 0xFF).toDouble(),
        (ground and 0xFF).toDouble()
    )
    val product = DoubleArray(3)
    val span = DoubleArray(3)
    val color = DoubleArray(3)

    for (p in pixels.indices) {
        val argb = source[p]
        val alpha = (argb ushr 24) / 255.0

        if (alpha == 0.0 || !near[p])
            continue

        val found = insideColor(
            pixels = source,
            inside = inside,
            w = w,
            h = h,
            x = p % w,
            y = p / w,
            into = product
        )

        if (!found)
            continue

        var span2 = 0.0

        for (k in 0 until 3) {
            span[k] = product[k] - key[k]
            span2 += span[k] * span[k]
            color[k] = alpha * ((argb shr (16 - 8 * k)) and 0xFF) + (1 - alpha) * key[k]
        }

        if (span2 < MEND_MIN_SPAN * MEND_MIN_SPAN)
            continue

        val onLine = ((0 until 3).sumOf { (color[it] - key[it]) * span[it] } / span2).coerceIn(0.0, 1.0)
        val keyLike = (0 until 3).all { abs(color[it] - key[it]) <= MEND_KEY_LIKE }

        if (!keyLike && (0 until 3).any { abs((color[it] - key[it]) - onLine * span[it]) > MEND_OFF_LINE })
            continue

        if (keyLike || onLine < MEND_DROP) {
            pixels[p] = 0
            continue
        }

        if (onLine > alpha - MEND_KEEP)
            continue

        var rgb = 0

        for (k in 0 until 3)
            rgb = (rgb shl 8) or product[k].roundToInt()

        pixels[p] = ((onLine * 255).roundToInt() shl 24) or rgb
    }
}

/**
 * Puts into [into] the mean color of the [inside] pixels in the 3 x 3 around the one nearest to ([x], [y]) within
 * [MEND_SEARCH]; false when there is none.
 */
private fun insideColor(
    pixels: IntArray,
    inside: BooleanArray,
    w: Int,
    h: Int,
    x: Int,
    y: Int,
    into: DoubleArray
): Boolean {
    var best = -1
    var bestDistance = Int.MAX_VALUE

    for (yy in max(0, y - MEND_SEARCH)..min(h - 1, y + MEND_SEARCH)) {
        for (xx in max(0, x - MEND_SEARCH)..min(w - 1, x + MEND_SEARCH)) {
            if (!inside[yy * w + xx])
                continue

            val d = (xx - x) * (xx - x) + (yy - y) * (yy - y)

            if (d < bestDistance) {
                bestDistance = d
                best = yy * w + xx
            }
        }
    }

    if (best < 0)
        return false

    into.fill(0.0)
    var count = 0

    for (yy in max(0, best / w - 1)..min(h - 1, best / w + 1)) {
        for (xx in max(0, best % w - 1)..min(w - 1, best % w + 1)) {
            if (!inside[yy * w + xx])
                continue

            for (k in 0 until 3)
                into[k] += (pixels[yy * w + xx] shr (16 - 8 * k)) and 0xFF

            count++
        }
    }

    for (k in 0 until 3)
        into[k] /= count

    return true
}

/**
 * Takes the key color's spill out of the cut-out's [pixels] (ARGB, changed in place), after the soft edge's color
 * clean-up: when [ground] is a saturated key color, every pixel that stays (alpha above 0) is limited so that it
 * cannot lean to the key's hue (magenta: the pixel moves along the key's own red and blue lead over green until one of
 * its two leads is gone, so red and blue fall in the key's proportion and a lead over green that the key lacks is not
 * invented; green: green is at most the larger of red and blue; blue: blue is at most the larger of red and green).
 * Colors of other hues, such as an orange on magenta, are not touched, and a [ground] that is no key color changes
 * nothing.
 */
internal fun limitSpill(pixels: IntArray, ground: Int) {
    val hue = keyHueOf(ground) ?: return

    for (i in pixels.indices) {
        val p = pixels[i]

        if ((p ushr 24) == 0)
            continue

        var r = (p shr 16) and 0xFF
        var g = (p shr 8) and 0xFF
        var b = p and 0xFF

        when (hue) {
            KeyHue.MAGENTA -> {
                val kr = ((ground shr 16) and 0xFF) - ((ground shr 8) and 0xFF)
                val kb = (ground and 0xFF) - ((ground shr 8) and 0xFF)
                val s = min((r - g).toDouble() / kr, (b - g).toDouble() / kb)

                if (s > 0) {
                    r = (r - s * kr).roundToInt().coerceIn(0, 255)
                    b = (b - s * kb).roundToInt().coerceIn(0, 255)
                }
            }
            KeyHue.GREEN -> g = min(g, max(r, b))
            KeyHue.BLUE -> b = min(b, max(r, g))
        }

        pixels[i] = (p and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
    }
}
