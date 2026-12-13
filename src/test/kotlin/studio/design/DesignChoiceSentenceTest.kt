package io.github.clacy44.creative.studio.design

import kotlin.test.Test
import kotlin.test.assertEquals

/** What the design stage tells when it adopts a design: only what holds of the design among those that passed. */
class DesignChoiceSentenceTest {
    private fun design(
        index: Int,
        campaignDropped: Int = 0,
        gain: Double = 0.2249,
        measured: Boolean = true,
        alikeEarlier: Boolean = false
    ) = SavedDesign(
        layoutId = "made-$index",
        index = index,
        name = if (index == 1) "Arch Sunrise" else "Other $index",
        dropped = 0,
        squeezed = 0,
        campaignDropped = campaignDropped,
        campaignSqueezed = 0,
        richness = 0.4 + gain,
        standard = 0.4,
        gain = gain,
        measured = measured,
        alikeEarlier = alikeEarlier
    )

    private fun sentenceOf(design: SavedDesign, saved: List<SavedDesign>, first: Boolean = true) =
        choiceSentenceOf(design, "Gemini", saved, first, stopped = 0)

    private val head = "The creatives use Arch Sunrise, a design by Gemini of the 2 that passed"
    private val measure = "(richness 0.62, gain 0.22 over the standard design of its kind)"

    @Test
    fun `the richest of the fewest left out, first of the order, is told as the richest, with its richness to two decimals`() {
        val chosen = design(1)

        assertEquals(
            "The creatives use Arch Sunrise, the richest design by Gemini of the 3 that passed (richness 0.62, gain 0.22 over the standard design of its kind), among those that leave out the fewest of the campaign's words.",
            sentenceOf(chosen, listOf(chosen, design(2, gain = 0.10), design(3, campaignDropped = 3, gain = 0.30)))
        )
    }

    @Test
    fun `the arrangement sentence of a design that is still like another names both, the count and the sizes, and claims no more`() {
        assertEquals(
            "Full Trail Poster has the same arrangement as Crisp Trail Split at 14 of the 17 sizes: the photograph and the words stand in the same places there.",
            arrangementNoteOf("Full Trail Poster", "Crisp Trail Split", 14, 17)
        )
        assertEquals(
            "Warm Arc & Script has the same arrangement as Deep Scrim Corner at 9 of the 17 sizes: the photograph and the words stand in the same places there.",
            arrangementNoteOf("Warm Arc & Script", "Deep Scrim Corner", 9, 17)
        )
    }

    @Test
    fun `one design that passed is told as it was before`() {
        val only = listOf(design(1))

        assertEquals(
            "The creatives use Arch Sunrise, the first design by Gemini that passed the checks.",
            choiceSentenceOf(only.single(), "Gemini", only, first = true, stopped = 2)
        )
        assertEquals(
            "The creatives use Arch Sunrise, the one design by Gemini that passed the checks.",
            choiceSentenceOf(only.single(), "Gemini", only, first = true, stopped = 0)
        )
    }

    @Test
    fun `a design that is not the first of the order says that the design chosen first was no longer there`() {
        val chosen = design(1)

        assertEquals(
            "$head $measure. The design chosen first was no longer there.",
            sentenceOf(chosen, listOf(chosen, design(2, gain = 0.10)), first = false)
        )
    }

    @Test
    fun `a design that leaves out more words than the most complete one says how many more, for a richer layout when it is the richest`() {
        val chosen = design(1, campaignDropped = 2)

        assertEquals(
            "$head $measure. It leaves out 2 more of the campaign's words than the most complete one, for a richer layout.",
            sentenceOf(chosen, listOf(chosen, design(2, gain = 0.10)))
        )
    }

    @Test
    fun `a design that leaves out more words and is not the richest says how many more and no more`() {
        val chosen = design(1, campaignDropped = 1, gain = 0.10)

        assertEquals(
            "$head (richness 0.50, gain 0.10 over the standard design of its kind). It leaves out 1 more of the campaign's words than the most complete one.",
            sentenceOf(chosen, listOf(chosen, design(2, gain = 0.30)))
        )
    }

    @Test
    fun `a design with the fewest left out that shares a step with a richer one says that no other is richer by a full step`() {
        val chosen = design(1, gain = 0.10)

        assertEquals(
            "$head (richness 0.50, gain 0.10 over the standard design of its kind). It leaves out the fewest of the campaign's words, and no other design is richer by a full step of the measure.",
            sentenceOf(chosen, listOf(chosen, design(2, campaignDropped = 1, gain = 0.12)))
        )
    }

    @Test
    fun `that claim about a full step is left out when the design chosen first was gone, since the richer design may be it`() {
        val chosen = design(1, gain = 0.10)

        assertEquals(
            "$head (richness 0.50, gain 0.10 over the standard design of its kind). The design chosen first was no longer there. It leaves out the fewest of the campaign's words.",
            sentenceOf(chosen, listOf(chosen, design(2, campaignDropped = 1, gain = 0.12)), first = false)
        )
    }

    @Test
    fun `a design whose richness was not measured has no richness wording and says so`() {
        val chosen = design(1, measured = false, gain = 0.0)

        assertEquals(
            "$head. It leaves out the fewest of the campaign's words. Its richness could not be measured.",
            sentenceOf(chosen, listOf(chosen, design(2, campaignDropped = 1)))
        )
    }

    @Test
    fun `an unmeasured design that leaves out more words says how many more and that it was not measured`() {
        val chosen = design(1, campaignDropped = 2, measured = false, gain = 0.0)

        assertEquals(
            "$head. It leaves out 2 more of the campaign's words than the most complete one. Its richness could not be measured.",
            sentenceOf(chosen, listOf(chosen, design(2)))
        )
    }

    @Test
    fun `a design that was never measured is no richer design, so the measured one is still the richest`() {
        val chosen = design(1, gain = -0.04)

        assertEquals(
            "The creatives use Arch Sunrise, the richest design by Gemini of the 2 that passed (richness 0.36, gain -0.04 over the standard design of its kind), among those that leave out the fewest of the campaign's words.",
            sentenceOf(chosen, listOf(chosen, design(2, measured = false, gain = 0.0)))
        )
    }

    @Test
    fun `a richer design that follows because it looks like one made earlier for the campaign is told as passed over, and the claim about a full step is not made`() {
        val saved = listOf(design(2, gain = 0.30, alikeEarlier = true), design(1, gain = 0.02))
        val chosen = chooseDesign(saved).first()

        assertEquals(1, chosen.index, "the design that does not look like an earlier one leads, whatever its gain")
        assertEquals(
            "The creatives use Arch Sunrise, a design by Gemini of the 2 that passed (richness 0.42, gain 0.02 over the standard design of its kind). " +
                "It leaves out the fewest of the campaign's words; a richer design was passed over because it looks like one already made for this campaign.",
            sentenceOf(chosen, saved)
        )
    }

    @Test
    fun `an earlier look-alike that is not richer by a full step is not told as passed over, and the claim about a full step stays`() {
        val saved = listOf(design(2, gain = 0.06, alikeEarlier = true), design(1, gain = 0.02))
        val chosen = chooseDesign(saved).first()

        assertEquals(1, chosen.index)
        assertEquals(
            "The creatives use Arch Sunrise, a design by Gemini of the 2 that passed (richness 0.42, gain 0.02 over the standard design of its kind). " +
                "It leaves out the fewest of the campaign's words, and no other design is richer by a full step of the measure.",
            sentenceOf(chosen, saved)
        )
    }
}
