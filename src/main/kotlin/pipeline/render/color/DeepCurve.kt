package io.github.clacy44.creative.pipeline.render.color

import kotlin.math.pow

/**
 * How sharp the corner is where the toe meets the contrast line, and where the line meets white: a high power is a sharp
 * corner.
 */
private const val DEEP_CORNER = 20.0

/** The toe of the deep curve: [DEEP_TOE] times the gray doubled and raised to [DEEP_TOE_POWER], so it is never 0 above black. */
private const val DEEP_TOE = 0.18
private const val DEEP_TOE_POWER = 0.35

/** The gamma that darkens the grays, and the contrast that then stretches them around [DEEP_PIVOT] (a gray of 0 to 1). */
private const val DEEP_GAMMA = 2.0
private const val DEEP_CONTRAST = 1.4
private const val DEEP_PIVOT = 0.45

/**
 * What a gray of 0 to 1 becomes in a deep tone, as a number of 0 to 1. It darkens the picture and adds contrast, but it
 * never clips to black, and it is continuous and strictly increasing, from 0 for black to 1 for white. In plain words:
 * the contrast line is the gray raised to [DEEP_GAMMA], moved away from [DEEP_PIVOT] by [DEEP_CONTRAST] and cut at 0; its
 * top is rounded off so that it reaches 1 only at white; the toe is [DEEP_TOE] times twice the gray raised to
 * [DEEP_TOE_POWER], which lifts the darkest grays out of black; and the result is the two joined by their
 * [DEEP_CORNER]th-power norm, so that the toe holds the shadows and the contrast line holds everything above the
 * midtones.
 */
internal fun deepCurve(gray: Double): Double {
    val line = (DEEP_CONTRAST * (gray.pow(DEEP_GAMMA) - DEEP_PIVOT) + DEEP_PIVOT).coerceAtLeast(0.0)
    val toe = DEEP_TOE * (2 * gray).pow(DEEP_TOE_POWER)
    val top = roundedTop(DEEP_CONTRAST * (1 - DEEP_PIVOT) + DEEP_PIVOT)

    return ((roundedTop(line) / top).pow(DEEP_CORNER) + toe.pow(DEEP_CORNER)).pow(1 / DEEP_CORNER)
}

/** [value] held under 1 by a soft corner instead of a cut: strictly increasing, and about [value] while it is well under 1. */
private fun roundedTop(value: Double): Double = value / (1 + value.pow(DEEP_CORNER)).pow(1 / DEEP_CORNER)

/** What each gray of 0 to 255 becomes in a deep tone: [deepCurve] of it, in 0 to 255. */
internal val deepLevels: IntArray = IntArray(256) { gray ->
    (deepCurve(gray / 255.0) * 255 + 0.5).toInt().coerceIn(0, 255)
}
