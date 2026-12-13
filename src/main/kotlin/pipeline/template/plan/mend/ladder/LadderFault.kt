package io.github.clacy44.creative.pipeline.template.plan.mend.ladder

import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Kind

/**
 * What a finding says is wrong with a device, as far as the ladder tells the cases apart: the words lack the contrast
 * they need or a calm ground under them ([WORDS]), the device covers the product ([COVER]) or its line crosses it
 * ([LINE]), it leaves a thin strip showing ([LEFTOVER]), or a band lies under or too near a line of words ([NEAR_WORDS]).
 */
internal enum class LadderFault {
    WORDS,
    COVER,
    LINE,
    LEFTOVER,
    EDGE,
    NEAR_WORDS
}

/** The fault the ladder mends for a finding of this kind, or null for a kind of finding that is not a device's. */
internal val Kind.ladderFault: LadderFault?
    get() = when (this) {
        Kind.WORDS_GROUND, Kind.WORDS_GROUND_CALM -> LadderFault.WORDS
        Kind.COVER -> LadderFault.COVER
        Kind.LINE -> LadderFault.LINE
        Kind.SLIVER, Kind.STUB -> LadderFault.LEFTOVER
        Kind.PLATE -> LadderFault.EDGE
        Kind.WORDS_RIDER -> LadderFault.NEAR_WORDS
        else -> null
    }

/** What a mended device does no longer, as a sentence says it: "so that it no longer covers the product". */
internal fun LadderFault.effect(): String = when (this) {
    LadderFault.WORDS -> "no longer spoils the ground under the words"
    LadderFault.COVER -> "no longer covers the product"
    LadderFault.LINE -> "no longer crosses the product"
    LadderFault.LEFTOVER -> "no longer leaves a thin strip showing"
    LadderFault.EDGE -> "has its plate wholly on the picture or wholly off it"
    LadderFault.NEAR_WORDS -> "keeps clear of the words"
}

/** What a device that every step failed to mend still does, as a sentence says it ([fades] is false for a device that has no fade). */
internal fun LadderFault.persists(fades: Boolean = true): String {
    val tried = if (fades) "moved or made fainter" else "moved"

    return when (this) {
        LadderFault.WORDS -> "spoiled the ground under the words however it was $tried"
        LadderFault.COVER -> "covered the product however it was $tried"
        LadderFault.LINE -> "crossed the product however it was $tried"
        LadderFault.LEFTOVER -> "left a thin strip showing"
        LadderFault.EDGE -> "lay across the picture's window wherever it was moved"
        LadderFault.NEAR_WORDS -> "lay under or beside the words however it was $tried"
    }
}
