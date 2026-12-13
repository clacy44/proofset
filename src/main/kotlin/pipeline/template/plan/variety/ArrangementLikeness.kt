package io.github.clacy44.creative.pipeline.template.plan.variety

import kotlin.math.abs

/** The most the share of the frame may differ, from 0 to 1, for two photographs to count as the same size: 0.15, about a seventh of the frame. */
const val SHARE_LIKE_WITHIN = 0.15

/** The most the middle of the words may differ on each axis, as a fraction of the frame, for the words to count as standing in the same place: 0.2, a fifth of the frame. */
const val WORDS_LIKE_WITHIN = 0.2

/** How many sizes two designs must share an arrangement at to be called the same arrangement: 9 of the 17, more than half of what a person is shown. */
const val LIKE_AT_SIZES = 9

/** What a comparison of two numbers forgives, so that a difference of exactly the limit is not lost to rounding. */
private const val ROUNDING = 1e-9

/**
 * Whether two prints of one size are one arrangement for a person: the photograph stands on the same side of the words (or behind them in both), its share of the
 * frame differs by [SHARE_LIKE_WITHIN] or less, the middle of the words differs by [WORDS_LIKE_WITHIN] or less on each axis, and the headline is on the
 * photograph in both or on the ground in both. A turned headline is not read, and neither are color, riders or the shape of a seam.
 */
fun sameAt(first: SizePrint, second: SizePrint): Boolean =
    first.edge == second.edge &&
        abs(first.share - second.share) <= SHARE_LIKE_WITHIN + ROUNDING &&
        abs(first.wordsX - second.wordsX) <= WORDS_LIKE_WITHIN + ROUNDING &&
        abs(first.wordsY - second.wordsY) <= WORDS_LIKE_WITHIN + ROUNDING &&
        first.overPhoto == second.overPhoto

/**
 * The ids of the sizes, in the order [first] has them, at which two designs are one arrangement ([sameAt]). A size that only one of them has is not compared.
 * [first] and [second] hold one print for each size, by the size's id.
 */
fun sharedSizes(first: Map<String, SizePrint>, second: Map<String, SizePrint>): List<String> =
    first.filter { (size, print) -> second[size]?.let { sameAt(print, it) } == true }.keys.toList()

/** Whether two designs are the same arrangement: they share one at [LIKE_AT_SIZES] or more sizes ([sharedSizes]). */
fun isSameArrangement(first: Map<String, SizePrint>, second: Map<String, SizePrint>): Boolean = sharedSizes(first, second).size >= LIKE_AT_SIZES

/**
 * How far apart two designs are, from 0 (one arrangement at every size) to 1 (at none): one minus the sizes they share over the sizes they both have. 1 when
 * they have no size in common, since nothing is then shared.
 */
fun arrangementDistance(first: Map<String, SizePrint>, second: Map<String, SizePrint>): Double {
    val compared = first.keys.count { it in second }

    return if (compared == 0) 1.0 else 1.0 - sharedSizes(first, second).size.toDouble() / compared
}
