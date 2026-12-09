package io.github.clacy44.creative.studio.design.look

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.generate.LookFault
import io.github.clacy44.creative.pipeline.template.plan.rules.word

/** The fault as a person reads it, in the sentence that lists what the look saw. */
internal fun lookFaultPhrase(fault: LookFault): String = when (fault) {
    LookFault.OVER_PRODUCT -> "something is drawn over the product"
    LookFault.PICTURE_NOTCHED -> "a notch is cut into the photograph"
    LookFault.SLIVER -> "a thin sliver of a shape shows"
    LookFault.EMPTY_END -> "an end holds only the background"
}

/**
 * The studio's own sentence for a fault seen in the picture of [shape] drawn at [where] ("Vertical story 1080x1920"):
 * what a repair is told. The model's own words never go back to it; only these sentences do.
 */
internal fun lookRepairSentence(fault: LookFault, shape: AspectClass, where: String): String = when (fault) {
    LookFault.OVER_PRODUCT ->
        "${shape.word} picture ($where): seen as drawn, a shape, line, badge or logo lies over the product; " +
            "move it off the product or move the window, so that nothing is drawn over the product"
    LookFault.PICTURE_NOTCHED ->
        "${shape.word} picture ($where): seen as drawn, a small panel cuts a notch into the edge of the photograph; " +
            "remove that panel, or let it run along the whole of that edge so that the edge stays one line"
    LookFault.SLIVER ->
        "${shape.word} layout ($where): seen as drawn, a thin sliver of a shape shows between a panel and the " +
            "photograph or between two panels; remove that shape, or move it so that it shows at least one row " +
            "or column wide"
    LookFault.EMPTY_END ->
        "${shape.word} layout ($where): seen as drawn, a quarter or more at one end holds only the background and " +
            "thin lines or small ornaments; put the picture, the words or a large shape there, or let the " +
            "picture run to that edge"
}

/** One fault the look named, with the picture it was seen in. */
internal class LookSeen(
    val fault: LookFault,
    val render: LookRender
)

/** What came of a look, in the words of the event and of the stored record (outcome and reason). */
internal const val LOOK_CLEAN = "clean"
internal const val LOOK_RECORDED = "recorded"
internal const val LOOK_MENDED = "mended"
internal const val LOOK_KEPT = "kept"
internal const val LOOK_NOT_LOOKED = "notLooked"
internal const val LOOK_STOPPED = "stopped"

private val keptSentences = mapOf(
    "refused" to "It was asked for once more, but the mended layout did not pass the checks, " +
        "so the layout stays as it passed them.",
    "failed" to "It was asked for once more, but no mended layout came back, " +
        "so the layout stays as it passed the checks.",
    "limited" to "Gemini is limiting requests, so it was not asked for again; " +
        "the layout stays as it passed the checks.",
    "same" to "It was asked for once more, but the answer was the same layout, " +
        "so the layout stays as it passed the checks.",
    "changedOthers" to "It was asked for once more, but the answer also changed sizes that were not named, " +
        "so the layout stays as it passed the checks.",
    "worse" to "It was asked for once more, but the mended layout leaves out or squeezes more, " +
        "so the layout stays as it passed the checks."
)

private val notLookedSentences = mapOf(
    "limited" to "Gemini is limiting requests.",
    "render" to "The sizes could not be drawn.",
    "error" to "The look stopped on an unexpected error."
)

/**
 * The sentence of a layoutLooked event, for layout [index] looked at in [sizes] sizes: [outcome] is one of the words
 * above, [faults] what was seen (each with the name of the format it was seen in), [reason] why a layout was kept or
 * could not be looked at, and [sentence] the call's own sentence when its answer could not be used or it failed.
 */
internal fun lookedMessage(
    index: Int,
    outcome: String,
    faults: List<Pair<LookFault, String>>,
    reason: String?,
    sentence: String?,
    sizes: Int
): String {
    if (outcome == LOOK_NOT_LOOKED) {
        val because = notLookedSentences[reason]
            ?: sentence.orEmpty().trim().let { if (it.endsWith(".")) it else "$it." }

        return "Layout $index could not be looked at, so it stays as it passed the checks. $because"
    }
    if (faults.isEmpty()) return "Layout $index was looked at in $sizes sizes and no fault was seen."

    val seen = faults.joinToString("; ") { (fault, format) ->
        "${lookFaultPhrase(fault)} ($format)"
    }
    val head = "Layout $index was looked at in $sizes sizes and these faults were seen: $seen."

    return when (outcome) {
        LOOK_RECORDED ->
            "$head The studio only records what the look sees, so the layout stays as it passed the checks."
        LOOK_MENDED -> "$head It was asked for once more, and the mended layout passed every check."
        else -> "$head ${keptSentences.getValue(reason.orEmpty())}"
    }
}
