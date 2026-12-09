package io.github.clacy44.creative.studio.picture.cutout

import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measurePicture
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val BORDER_SHARE = 0.03
private const val BORDER_MIN = 2
private const val SPREAD_PERCENTILE = 0.95
internal const val STEP_LIMIT = 8
private const val SHADOW_BRIGHTER = 6
private const val SHADOW_MIN_GROUND = 40
private const val SHADOW_OFFSET = 8.0
private const val SHADOW_MIN_RATIO = 0.35
private const val SHADOW_MAX_SPREAD = 0.12
private const val EDGE_REACH = 3
private const val EDGE_DEAD_ZONE = 4
private const val EDGE_RAMP = 24.0
private const val SPECKLE_SHARE = 0.005
private const val MAIN_SHARE = 0.9
private const val TRIM_MARGIN = 2
internal const val SOLID = 0.5f
internal val stepX = intArrayOf(-1, 1, 0, 0)
internal val stepY = intArrayOf(0, 0, -1, 1)

/** A box of pixels: its top-left corner and its size. */
internal class PixelBox(
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int
)

/** The red, green and blue of [argb] laid over white, as 0xRRGGBB. */
internal fun flatOnWhite(argb: Int): Int {
    val a = argb ushr 24

    if (a == 255)
        return argb and 0xFFFFFF

    fun over(channel: Int) = ((channel * a + 255 * (255 - a)) / 255.0).roundToInt()

    return (over((argb shr 16) and 0xFF) shl 16) or (over((argb shr 8) and 0xFF) shl 8) or over(argb and 0xFF)
}

/** The largest difference in one color channel, the measure [measurePicture] uses. */
internal fun distance(a: Int, b: Int): Int =
    max(
        abs(((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)),
        max(abs(((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)), abs((a and 0xFF) - (b and 0xFF)))
    )

/** The 95th percentile of the distance from [ground] over the border band: how far the ground itself wanders. */
internal fun spreadOfBorder(rgb: IntArray, w: Int, h: Int, ground: Int): Int {
    val bandCols = max(BORDER_MIN, ceil(BORDER_SHARE * w).toInt())
    val bandRows = max(BORDER_MIN, ceil(BORDER_SHARE * h).toInt())
    val counts = IntArray(256)
    var total = 0

    for (y in 0 until h) {
        val inRows = y < bandRows || y >= h - bandRows

        for (x in 0 until w) {
            if (!inRows && x >= bandCols && x < w - bandCols)
                continue

            counts[distance(rgb[y * w + x], ground)]++
            total++
        }
    }

    var seen = 0

    for (d in counts.indices) {
        seen += counts[d]

        if (seen >= SPREAD_PERCENTILE * total)
            return d
    }

    return 255
}

/**
 * Breadth-first search from [queue]'s first [seeded] entries over the four neighbors; a pixel joins [member] from a
 * pixel already in it when [joins] (the pixel, the pixel it joins from) says so. Returns nothing: [member] is the
 * answer.
 */
internal inline fun flood(
    w: Int,
    h: Int,
    member: BooleanArray,
    queue: IntArray,
    seeded: Int,
    joins: (Int, Int) -> Boolean
) {
    var head = 0
    var tail = seeded

    while (head < tail) {
        val from = queue[head++]
        val x = from % w
        val y = from / w

        for (k in 0 until 4) {
            val nx = x + stepX[k]
            val ny = y + stepY[k]

            if (nx < 0 || ny < 0 || nx >= w || ny >= h)
                continue

            val p = ny * w + nx

            if (member[p] || !joins(p, from))
                continue

            member[p] = true
            queue[tail++] = p
        }
    }
}

/**
 * The ground: what the outermost pixels reach through pixels within [limit] of [ground], without a step between
 * neighbors of more than [STEP_LIMIT].
 */
internal fun groundRegion(rgb: IntArray, w: Int, h: Int, ground: Int, limit: Int): BooleanArray {
    val member = BooleanArray(rgb.size)
    val queue = IntArray(rgb.size)
    var seeded = 0

    for (y in 0 until h) {
        for (x in 0 until w) {
            if (y != 0 && y != h - 1 && x != 0 && x != w - 1)
                continue

            val p = y * w + x

            if (distance(rgb[p], ground) > limit)
                continue

            member[p] = true
            queue[seeded++] = p
        }
    }

    flood(w, h, member, queue, seeded) { p, from ->
        distance(rgb[p], ground) <= limit && distance(rgb[p], rgb[from]) <= STEP_LIMIT
    }

    return member
}

/**
 * Adds to [removed] the cast shadow of the product: from the ground outwards, below the row [fromRow] (the middle of
 * the product), pixels that are a darker shade of [ground] and do not step away from their neighbor.
 */
internal fun shadowRegion(rgb: IntArray, w: Int, h: Int, ground: Int, removed: BooleanArray, fromRow: Double) {
    val queue = IntArray(rgb.size)
    var seeded = 0

    for (p in removed.indices)
        if (removed[p])
            queue[seeded++] = p

    val shade = ShadeOf(ground)
    flood(
        w = w,
        h = h,
        member = removed,
        queue = queue,
        seeded = seeded
    ) { p, from ->
        p / w >= fromRow && distance(rgb[p], rgb[from]) <= STEP_LIMIT && shade.looksLike(rgb[p])
    }
}

/**
 * The test of "a darker shade of the ground": every channel at most a little brighter, and all the channels dimmed by
 * one factor.
 */
private class ShadeOf(private val ground: Int) {
    private val ratios = DoubleArray(3)

    fun looksLike(p: Int): Boolean {
        var counted = 0

        for (shift in intArrayOf(16, 8, 0)) {
            val g = (ground shr shift) and 0xFF
            val c = (p shr shift) and 0xFF

            if (c > g + SHADOW_BRIGHTER)
                return false

            if (g >= SHADOW_MIN_GROUND)
                ratios[counted++] = (c + SHADOW_OFFSET) / (g + SHADOW_OFFSET)
        }

        if (counted == 0)
            return false

        val mean = (0 until counted).sumOf { ratios[it] } / counted

        return mean >= SHADOW_MIN_RATIO && (0 until counted).all { abs(ratios[it] - mean) <= SHADOW_MAX_SPREAD }
    }
}

/**
 * The alpha of every pixel: 0 for the removed ground and shadow, 1 for what is far from them, and for a pixel within
 * [EDGE_REACH] of them how far its color is from the removed pixels around it. The mean of those pixels is kept in
 * [under] for each soft pixel, to take it out of the color. A soft pixel that is brighter than the ground and no
 * further from it than [limit] is the light ring of a sharpened photograph and gets 0.
 */
internal fun softEdge(
    rgb: IntArray,
    w: Int,
    h: Int,
    removed: BooleanArray,
    under: MutableMap<Int, Int>,
    limit: Int
): FloatArray {
    val near = dilated(
        set = removed,
        w = w,
        h = h,
        reach = EDGE_REACH
    )
    val alpha = FloatArray(rgb.size) { if (removed[it]) 0f else 1f }

    for (p in rgb.indices) {
        if (removed[p] || !near[p])
            continue

        val x = p % w
        val y = p / w
        var r = 0
        var g = 0
        var b = 0
        var count = 0

        for (yy in max(0, y - EDGE_REACH)..min(h - 1, y + EDGE_REACH)) {
            for (xx in max(0, x - EDGE_REACH)..min(w - 1, x + EDGE_REACH)) {
                val q = yy * w + xx

                if (!removed[q])
                    continue

                r += (rgb[q] shr 16) and 0xFF
                g += (rgb[q] shr 8) and 0xFF
                b += rgb[q] and 0xFF
                count++
            }
        }

        val red = (r.toDouble() / count).roundToInt()
        val green = (g.toDouble() / count).roundToInt()
        val blue = (b.toDouble() / count).roundToInt()
        val mean = (red shl 16) or (green shl 8) or blue
        under[p] = mean

        // A soft pixel within [limit] of the ground and brighter than it in every color cannot be a mix of the ground
        // and the product: it is the light ring a sharpened photograph has.
        val ring = distance(rgb[p], mean) <= limit && brighterThan(rgb[p], mean)
        alpha[p] = if (ring) 0f else ((distance(rgb[p], mean) - EDGE_DEAD_ZONE) / EDGE_RAMP).toFloat().coerceIn(0f, 1f)
    }

    return alpha
}

/**
 * [set] grown by [reach] pixels in every direction (a square), by one pass along the rows and one along the columns.
 */
internal fun dilated(set: BooleanArray, w: Int, h: Int, reach: Int): BooleanArray {
    val across = BooleanArray(set.size)

    for (y in 0 until h)
        for (x in 0 until w)
            across[y * w + x] = (max(0, x - reach)..min(w - 1, x + reach)).any { set[y * w + it] }

    val grown = BooleanArray(set.size)

    for (x in 0 until w)
        for (y in 0 until h)
            grown[y * w + x] = (max(0, y - reach)..min(h - 1, y + reach)).any { across[it * w + x] }

    return grown
}

/**
 * Keeps the one thing the picture shows: the 8-connected groups of solid pixels smaller than [SPECKLE_SHARE] of the
 * largest are dropped (with the soft pixels that only they carried). Returns false when the largest group holds less
 * than [MAIN_SHARE] of what remains: the picture shows more than one thing. A picture with no solid pixel at all
 * returns true and is left for the caller's box check. When [solid] is given (a key color), it says which pixels count
 * as solid: those solid before the edge mend that are still shown, and see-through glass.
 */
internal fun keepMainThing(alpha: FloatArray, w: Int, h: Int, solid: BooleanArray? = null): Boolean {
    fun solidAt(p: Int) = solid?.get(p) ?: (alpha[p] >= SOLID)

    val label = IntArray(alpha.size) { -1 }
    val sizes = ArrayList<Int>()
    val queue = IntArray(alpha.size)

    for (start in alpha.indices) {
        if (!solidAt(start) || label[start] >= 0)
            continue

        val id = sizes.size
        label[start] = id
        var head = 0
        var tail = 0
        queue[tail++] = start

        while (head < tail) {
            val from = queue[head++]
            val x = from % w
            val y = from / w

            for (yy in max(0, y - 1)..min(h - 1, y + 1)) {
                for (xx in max(0, x - 1)..min(w - 1, x + 1)) {
                    val q = yy * w + xx

                    if (!solidAt(q) || label[q] >= 0)
                        continue

                    label[q] = id
                    queue[tail++] = q
                }
            }
        }

        sizes.add(tail)
    }

    val largest = sizes.maxOrNull() ?: return true
    val kept = sizes.map { it >= SPECKLE_SHARE * largest }

    if (largest < MAIN_SHARE * sizes.filterIndexed { i, _ -> kept[i] }.sum())
        return false

    val solid = BooleanArray(alpha.size) { label[it] >= 0 && kept[label[it]] }
    val reach = dilated(
        set = solid,
        w = w,
        h = h,
        reach = 2
    )

    for (p in alpha.indices)
        if (alpha[p] > 0f && !(solid[p] || (alpha[p] < SOLID && reach[p])))
            alpha[p] = 0f

    return true
}

/** The box of the solid pixels, or null when there are none. */
internal fun solidBox(alpha: FloatArray, w: Int, h: Int): PixelBox? = boxOf(
    alpha = alpha,
    w = w,
    h = h,
    least = SOLID.toDouble(),
    margin = 0
)

/**
 * The box of the pixels with an alpha of at least [least], widened by [TRIM_MARGIN] and kept inside the picture, or
 * null when there are none.
 */
internal fun trimBox(alpha: FloatArray, w: Int, h: Int, least: Double): PixelBox? = boxOf(
    alpha = alpha,
    w = w,
    h = h,
    least = least,
    margin = TRIM_MARGIN
)

private fun boxOf(alpha: FloatArray, w: Int, h: Int, least: Double, margin: Int): PixelBox? {
    var x0 = w
    var y0 = h
    var x1 = -1
    var y1 = -1

    for (y in 0 until h) {
        for (x in 0 until w) {
            if (alpha[y * w + x] < least)
                continue

            x0 = min(x0, x)
            x1 = max(x1, x)
            y0 = min(y0, y)
            y1 = max(y1, y)
        }
    }

    if (x1 < 0)
        return null

    val left = max(0, x0 - margin)
    val top = max(0, y0 - margin)

    return PixelBox(
        x = left,
        y = top,
        width = min(w - 1, x1 + margin) - left + 1,
        height = min(h - 1, y1 + margin) - top + 1
    )
}

/** True when no channel of [p] is below that of [other] and one is above it. */
private fun brighterThan(p: Int, other: Int): Boolean {
    val differences = intArrayOf(16, 8, 0).map { ((p shr it) and 0xFF) - ((other shr it) and 0xFF) }
    return differences.all { it >= 0 } && differences.any { it > 0 }
}
