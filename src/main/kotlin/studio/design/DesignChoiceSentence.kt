package io.github.clacy44.creative.studio.design

import java.util.Locale

/**
 * The sentence the design stage ends with when it adopted [design], made by [provider] (a writer's id): [saved] are the
 * designs that passed the checks, [first] is true when [design] is the first of the order [chooseDesign] made of them
 * (false when the design chosen first was gone and this one was adopted in its place), and [stopped] more were stopped.
 * Of one design that passed the sentence says how it was found. Of several it claims only what holds: that the design is
 * the richest among those that leave out the fewest of the campaign's words, when it is; otherwise it says how many more
 * words it leaves out, that no other design is richer by a full step or, where a richer design follows because it looks
 * like one already made for the campaign ([SavedDesign.alikeEarlier]), that it was passed over for that, that the
 * design chosen first was gone, and that the richness could not be measured, each when it is so.
 */
internal fun choiceSentenceOf(design: SavedDesign, provider: String, saved: List<SavedDesign>, first: Boolean, stopped: Int): String {
    val name = design.name

    return when {
        saved.size > 1 -> ofSeveral(design, provider, saved, first)
        stopped > 0 -> "The creatives use $name, the first design by $provider that passed the checks."
        else -> "The creatives use $name, the one design by $provider that passed the checks."
    }
}

/** The sentence for [design], one of several [saved] designs that passed: the claims that hold, and no other. */
private fun ofSeveral(design: SavedDesign, provider: String, saved: List<SavedDesign>, first: Boolean): String {
    val name = design.name
    val passed = saved.size
    val least = saved.minOf { it.campaignDropped }
    val close = saved.filter { it.measured && it.campaignDropped <= least + MAX_DROPPED_SLACK }
    val fewest = design.campaignDropped == least
    val richest = design.measured && close.none { it.gain > design.gain }
    val measure = "(richness ${decimals(design.richness)}, gain ${decimals(design.gain)} over the standard design of its kind)"

    if (first && fewest && richest)
        return "The creatives use $name, the richest design by $provider of the $passed that passed $measure, among those that leave out the fewest of the campaign's words."

    val more = design.campaignDropped - least
    val head = "The creatives use $name, a design by $provider of the $passed that passed" + (if (design.measured) " $measure." else ".")

    val leavesOut = if (richest)
        "It leaves out $more more of the campaign's words than the most complete one, for a richer layout."
    else
        "It leaves out $more more of the campaign's words than the most complete one."

    val passedOver = close.any { it.alikeEarlier && !design.alikeEarlier && exceedsStep(it.gain - design.gain) }

    val kept = when {
        first && design.measured && passedOver ->
            "It leaves out the fewest of the campaign's words; a richer design was passed over because it looks like one already made for this campaign."
        first && design.measured ->
            "It leaves out the fewest of the campaign's words, and no other design is richer by a full step of the measure."
        else -> "It leaves out the fewest of the campaign's words."
    }

    val sentences = listOfNotNull(
        "The design chosen first was no longer there.".takeUnless { first },
        leavesOut.takeUnless { fewest },
        kept.takeIf { fewest && !richest },
        "Its richness could not be measured.".takeUnless { design.measured }
    )

    return (listOf(head) + sentences).joinToString(" ")
}

/**
 * The one true sentence for the card of the design [name] when its arrangement is the same as that of the design [other] at
 * [shared] of the [sizes] sizes: the photograph and the words stand in the same places at each of them.
 */
internal fun arrangementNoteOf(name: String, other: String, shared: Int, sizes: Int): String =
    "$name has the same arrangement as $other at $shared of the $sizes sizes: the photograph and the words stand in the same places there."

/** [value] with two decimals, as a person reads a score. */
private fun decimals(value: Double): String = String.format(Locale.ROOT, "%.2f", value)
