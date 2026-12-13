package io.github.clacy44.creative.studio.design.look

import io.github.clacy44.creative.pipeline.generate.LookFault
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import kotlin.test.Test
import kotlin.test.assertEquals

/** The sentence of a layoutLooked event for a layout that was kept as it passed. */
class LookMessagesTest {
    @Test
    fun `a layout kept because its mended one looks like another design says so after the fault that was seen`() {
        assertEquals(
            "Layout 2 was looked at in 3 sizes and these faults were seen: a thin sliver of a shape shows (Square social 1080x1080). " +
                "It was asked for once more, but the mended layout looks like another design of this campaign, so the layout stays as it passed the checks.",
            lookedMessage(
                index = 2,
                outcome = LOOK_KEPT,
                faults = listOf(LookFault.SLIVER to "Square social 1080x1080"),
                reason = "alike",
                sentence = null,
                sizes = 3
            )
        )
    }

    @Test
    fun `a layout kept for having less to it says so, and one kept for a density names the range, in the same sentence`() {
        fun kept(density: Density?) = lookedMessage(
            index = 1,
            outcome = LOOK_KEPT,
            faults = listOf(LookFault.SLIVER to "Square social 1080x1080"),
            reason = "poorer",
            sentence = null,
            sizes = 3,
            density = density
        )
        val head = "Layout 1 was looked at in 3 sizes and these faults were seen: a thin sliver of a shape shows (Square social 1080x1080). "

        assertEquals(head + "It was asked for once more, but the mended layout has less to it than the one that passed, so the layout stays as it passed the checks.", kept(null))
        assertEquals(head + "It was asked for once more, but the mended layout is further from the Rich range than the one that passed, so the layout stays as it passed the checks.", kept(Density.RICH))
    }
}
