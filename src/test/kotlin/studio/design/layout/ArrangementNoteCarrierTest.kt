package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.studio.design.SavedDesign
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The sentence for a design's card goes from the outcome of a candidate to the design the stage chooses from, and is absent when there is none. */
class ArrangementNoteCarrierTest {
    private fun saved(index: Int, note: String? = null) = Outcome.Saved(
        layoutId = "made-$index",
        index = index,
        name = "Design $index",
        dropped = 0,
        squeezed = 0,
        campaignDropped = 0,
        campaignSqueezed = 0,
        richness = 0.6,
        standard = 0.4,
        gain = 0.2,
        measured = true,
        alikeEarlier = false,
        arrangementNote = note
    )

    private val sentence = "Design 2 has the same arrangement as Design 1 at 12 of the 17 sizes: the photograph and the words stand in the same places there."

    @Test
    fun `a saved design carries its sentence to the design the stage chooses from, and one without a sentence carries none`() {
        val ask = designAskOf(listOf(saved(1), saved(2, sentence)), budget = 600)
        val designs: Map<Int, SavedDesign> = ask.saved.associateBy { it.index }

        assertEquals(sentence, designs.getValue(2).arrangementNote)
        assertNull(designs.getValue(1).arrangementNote)
    }

    @Test
    fun `an outcome made without the field has none`() {
        assertNull(saved(1).arrangementNote)
    }
}
