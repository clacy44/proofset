package io.github.clacy44.creative.pipeline.check.document

import io.github.clacy44.creative.pipeline.check.CheckOutcome
import io.github.clacy44.creative.pipeline.check.Status
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.DroppedSlot
import io.github.clacy44.creative.pipeline.document.slotSentenceName
import io.github.clacy44.creative.pipeline.template.layout.seam.STROKE_MOVED
import io.github.clacy44.creative.pipeline.template.layout.seam.isMovedStroke

/** The slots of a device of the seam are written "rider-N" (with a part after it for an outline's own piece): a person is not told these ids. */
private val deviceSlot = Regex("rider-\\d+(-.*)?")

/** Whether [this] entry is one of a device of the seam. */
private fun DroppedSlot.isDevice(): Boolean = deviceSlot.matches(slot)

/**
 * The sentence that tells a person what the layout left out for [dropped]: the slot in plain words and the reason, "The eyebrow was left out: no room." For a device of the seam the reason
 * already names it ("the seam's band was left out: it would lie over the badge or the logo") and is the sentence alone, with no slot id and no word "layer".
 */
internal fun leftOutSentence(dropped: DroppedSlot): String =
    if (dropped.isDevice())
        "${dropped.reason.capitalized()}."
    else
        "${slotSentenceName(dropped.slot).capitalized()} was left out: ${dropped.reason}."

/** The sentence that tells a person a corner stroke was moved ([dropped] is its entry): it is told once, as what the layout adjusted. */
internal fun strokeMovedSentence(dropped: DroppedSlot): String {
    val corners = dropped.reason.removePrefix(STROKE_MOVED).substringBefore(":")

    return "A corner stroke was moved from the $corners, where the words, the logo, the badge and the product do not stand."
}

/** The sentences for the corner strokes that [document] moved, in the order its origin lists them. */
internal fun strokeMovedSentences(document: CreativeDocument): List<String> =
    document.origin?.dropped.orEmpty().filter { it.isMovedStroke() }.map { strokeMovedSentence(it) }

/** One information outcome for each slot the layout left out (a moved stroke is not one), or a pass when nothing was. */
internal fun leftOutOutcomes(document: CreativeDocument): List<CheckOutcome> =
    document.origin?.dropped.orEmpty().filter { !it.isMovedStroke() }.map { dropped ->
        CheckOutcome(
            check = "layout_dropped",
            status = Status.INFO,
            message = leftOutSentence(dropped),
            layerId = dropped.slot
        )
    }
