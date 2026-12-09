package io.github.clacy44.creative.pipeline.render.logo

import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.sqrt

/** One color a logo is drawn in and the share of the logo's opaque pixels that carry it. */
class InkShare(
    val color: Color,
    val share: Double
)

/**
 * The colors a logo is made of, largest share first; the shares add up to 1. The layout reads it to see whether the
 * logo can be read on its ground. [carriesGround] is true for a logo with a background of its own (a badge or a box):
 * its edge is opaque, so what it sits on does not change what a person reads in it.
 */
class LogoInk(
    val shares: List<InkShare>,
    val carriesGround: Boolean
)

/** A pixel counts as part of the logo when at least this opaque (of 255). */
private const val OPAQUE_ALPHA = 128

/**
 * A logo whose outer ring of pixels is at least this opaque carries a ground of its own; a rounded box loses a little
 * at its corners.
 */
private const val CARRIES_GROUND_RING = 0.6

/**
 * Colors are grouped by their top four bits of each channel, so the soft edge of a letter joins the color of the
 * letter.
 */
private const val BUCKET_SHIFT = 4
private const val MAX_INK_COLORS = 8

/** At most this many pixels are looked at; a larger logo is sampled on a regular grid. */
private const val MAX_INK_PIXELS = 250_000

/** The ink of [image]: its opaque pixels grouped into at most [MAX_INK_COLORS] colors, or null when it has none. */
fun logoInkOf(image: BufferedImage): LogoInk? {
    val step = max(1, ceil(sqrt(image.width.toDouble() * image.height / MAX_INK_PIXELS)).toInt())
    val sums = HashMap<Int, LongArray>() // bucket -> red, green, blue, count
    var opaque = 0L

    for (y in 0 until image.height step step) {
        for (x in 0 until image.width step step) {
            val argb = image.getRGB(x, y)

            if (argb ushr 24 < OPAQUE_ALPHA)
                continue

            val r = argb shr 16 and 0xFF
            val g = argb shr 8 and 0xFF
            val b = argb and 0xFF
            val bucket = ((r shr BUCKET_SHIFT) shl 8) or ((g shr BUCKET_SHIFT) shl 4) or (b shr BUCKET_SHIFT)
            val sum = sums.getOrPut(bucket) { LongArray(4) }
            sum[0] += r.toLong()
            sum[1] += g.toLong()
            sum[2] += b.toLong()
            sum[3]++
            opaque++
        }
    }

    if (opaque == 0L)
        return null

    val largest = sums.values.sortedByDescending { it[3] }.take(MAX_INK_COLORS)
    val kept = largest.sumOf { it[3] }.toDouble()
    val shares = largest.map {
        val color = Color((it[0] / it[3]).toInt(), (it[1] / it[3]).toInt(), (it[2] / it[3]).toInt())
        InkShare(color, it[3] / kept)
    }

    return LogoInk(shares, ringOpacity(image) >= CARRIES_GROUND_RING)
}

/** The share of the outermost ring of pixels of [image] that is opaque. */
private fun ringOpacity(image: BufferedImage): Double {
    var ring = 0
    var opaque = 0

    fun look(x: Int, y: Int) {
        ring++

        if (image.getRGB(x, y) ushr 24 >= OPAQUE_ALPHA)
            opaque++
    }

    for (x in 0 until image.width) {
        look(x = x, y = 0)
        look(x, image.height - 1)
    }

    for (y in 1 until image.height - 1) {
        look(x = 0, y = y)
        look(image.width - 1, y)
    }

    return opaque.toDouble() / ring
}

/** The ratio of contrast two colors need at least for the ink to count as seen; see [seenShare]. */
internal const val MIN_INK_CONTRAST = 3.0

/** The share of a logo's ink that must be seen for the logo to count as readable. */
internal const val MIN_SEEN_SHARE = 0.5

/**
 * The share of [ink] whose color is at least [MIN_INK_CONTRAST] away from [ground]; all of it for a logo that carries
 * its own ground.
 */
internal fun seenShare(ink: LogoInk, ground: Color): Double =
    if (ink.carriesGround) {
        1.0
    } else {
        ink.shares.filter { contrastRatio(it.color, ground) >= MIN_INK_CONTRAST }.sumOf { it.share }
    }

/** The smallest [seenShare] of [ink] over the [grounds] it may sit on. */
internal fun worstSeenShare(ink: LogoInk, grounds: List<Color>): Double = grounds.minOf { seenShare(ink, it) }

/** Whether more than half of [ink] is seen on every one of [grounds]. */
internal fun isReadable(ink: LogoInk, grounds: List<Color>): Boolean = worstSeenShare(ink, grounds) >= MIN_SEEN_SHARE
