package io.github.clacy44.creative.pipeline.render.color

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/** [limit], a contrast a sentence asks for, as the sentence writes it: to [decimals] places. */
internal fun limitRatio(limit: Double, decimals: Int): String = String.format(Locale.ROOT, "%.${decimals}f", limit)

/**
 * [measured], a contrast that misses its [limit] (under it where the limit is a floor, over it where the limit is a ceiling), as a
 * sentence writes it: to [decimals] places, so that a value that misses never reads as equal to the limit. Where the value rounded to
 * [decimals] places reads equal to the limit (or past it), it is written with one more place, rounded toward the side it misses on:
 * down under a floor, up over a ceiling. 2.9964 against 3.0 reads 2.99 and not 3.0; 1.6004 over 1.6 reads 1.61 and not 1.6. A value that
 * is the limit itself is written as it rounds.
 */
internal fun missedRatio(measured: Double, limit: Double, decimals: Int): String {
    val plain = String.format(Locale.ROOT, "%.${decimals}f", measured)
    val reads = BigDecimal(plain)
    val bound = BigDecimal.valueOf(limit)

    val readsEqual = when {
        measured < limit -> reads >= bound
        measured > limit -> reads <= bound
        else -> false
    }

    if (!readsEqual)
        return plain

    val toward = if (measured < limit) RoundingMode.FLOOR else RoundingMode.CEILING

    return BigDecimal.valueOf(measured).setScale(decimals + 1, toward).toPlainString()
}
