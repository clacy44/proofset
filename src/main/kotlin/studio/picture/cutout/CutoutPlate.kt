package io.github.clacy44.creative.studio.picture.cutout

import java.awt.image.BufferedImage
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val PLATE_GLOW = 6
private const val PLATE_FADE_LEAST = 5
private const val PLATE_SMOOTH = 32

/**
 * The ARGB pixel of the product at a pixel of color [c] and alpha [a], with the color of [below] (the ground that
 * shows through) taken out.
 */
internal fun colorOf(c: Int, below: Int?, a: Float): Int {
    fun channel(shift: Int): Int {
        val seen = (c shr shift) and 0xFF

        if (below == null || a >= 1f)
            return seen

        val under = (below shr shift) and 0xFF

        return ((seen - (1 - a) * under) / a).roundToInt().coerceIn(0, 255)
    }

    return ((a * 255).roundToInt() shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}

/**
 * The source with the product and its shadow drawn over with the ground. The pixels to draw are [filled], the fading
 * edge of the shadow (pixels of [groundOnly] below row [fromRow] that are slightly darker than [ground] and reached
 * from [filled] without a step), and [PLATE_GLOW] pixels more on each side of every run, which hold the light edge of
 * the product. Each horizontal run takes a straight line between the nearest pixels left and right of it, or copies the
 * one side that exists at the edge of the picture (the color of [ground] for a row that is all run); the rows are then
 * averaged along each column of the filled area, so that the noise of the ground does not draw lines in it.
 */
internal fun plateOf(
    rgb: IntArray,
    w: Int,
    h: Int,
    ground: Int,
    filled: BooleanArray,
    groundOnly: BooleanArray,
    fromRow: Double
): BufferedImage {
    val fading = filled.copyOf()
    val queue = IntArray(rgb.size)
    var seeded = 0

    for (p in filled.indices)
        if (filled[p])
            queue[seeded++] = p

    flood(
        w = w,
        h = h,
        member = fading,
        queue = queue,
        seeded = seeded
    ) { p, from ->
        groundOnly[p] && p / w >= fromRow && distance(rgb[p], ground) >= PLATE_FADE_LEAST &&
            darkerThan(rgb[p], ground) && distance(rgb[p], rgb[from]) <= STEP_LIMIT
    }

    val drawn = BooleanArray(rgb.size)

    for (y in 0 until h) {
        var previous = Int.MIN_VALUE / 2

        for (x in 0 until w) {
            if (fading[y * w + x])
                previous = x

            if (x - previous <= PLATE_GLOW)
                drawn[y * w + x] = true
        }

        var next = Int.MAX_VALUE / 2

        for (x in w - 1 downTo 0) {
            if (fading[y * w + x])
                next = x

            if (next - x <= PLATE_GLOW)
                drawn[y * w + x] = true
        }
    }

    val pixels = IntArray(rgb.size)

    for (y in 0 until h) {
        var x = 0

        while (x < w) {
            val p = y * w + x

            if (!drawn[p]) {
                pixels[p] = rgb[p]
                x++
                continue
            }

            var end = x

            while (end < w && drawn[y * w + end])
                end++

            val left = if (x > 0) rgb[y * w + x - 1] else null
            val right = if (end < w) rgb[y * w + end] else null

            for (i in x until end)
                pixels[y * w + i] = when {
                    left != null && right != null -> blend(left, right, (i - x + 1).toDouble() / (end - x + 1))
                    left != null -> left
                    right != null -> right
                    else -> ground
                }

            x = end
        }
    }

    averageDown(
        pixels = pixels,
        w = w,
        h = h,
        area = drawn
    )

    val plate = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
    plate.setRGB(0, 0, w, h, pixels, 0, w)

    return plate
}

/** True when every channel of [p] is at most that of [ground]. */
private fun darkerThan(p: Int, ground: Int): Boolean {
    val red = ((p shr 16) and 0xFF) <= ((ground shr 16) and 0xFF)
    val green = ((p shr 8) and 0xFF) <= ((ground shr 8) and 0xFF)
    val blue = (p and 0xFF) <= (ground and 0xFF)

    return red && green && blue
}

/**
 * Replaces each pixel of [area] by the mean of the [PLATE_SMOOTH] pixels above and below it that belong to the same
 * column's run of [area].
 */
private fun averageDown(pixels: IntArray, w: Int, h: Int, area: BooleanArray) {
    val before = pixels.copyOf()

    for (x in 0 until w) {
        var y = 0

        while (y < h) {
            if (!area[y * w + x]) {
                y++
                continue
            }

            var end = y

            while (end < h && area[end * w + x])
                end++

            for (i in y until end) {
                val from = max(y, i - PLATE_SMOOTH)
                val to = min(end - 1, i + PLATE_SMOOTH)
                var r = 0
                var g = 0
                var b = 0

                for (j in from..to) {
                    r += (before[j * w + x] shr 16) and 0xFF
                    g += (before[j * w + x] shr 8) and 0xFF
                    b += before[j * w + x] and 0xFF
                }

                val n = to - from + 1
                val red = (r.toDouble() / n).roundToInt()
                val green = (g.toDouble() / n).roundToInt()
                val blue = (b.toDouble() / n).roundToInt()
                pixels[i * w + x] = (red shl 16) or (green shl 8) or blue
            }

            y = end
        }
    }
}

/** The color [share] of the way from [from] to [to], channel by channel. */
private fun blend(from: Int, to: Int, share: Double): Int {
    fun channel(shift: Int): Int {
        val a = (from shr shift) and 0xFF
        val b = (to shr shift) and 0xFF
        return (a + (b - a) * share).roundToInt().coerceIn(0, 255)
    }

    return (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
}
