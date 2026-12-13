package io.github.clacy44.creative.studio.design

import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.richness.band
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The order the designs that passed are tried in: the designs that leave out the fewest of the campaign's own words
 * (within two items) come first and the richest of them leads, by the gain over the standard design of its plan type
 * (gains in the same step are a tie), and a design whose richness was not measured follows the measured ones among them.
 */
class DesignStepTest {
    private fun design(
        index: Int,
        campaignDropped: Int = 0,
        campaignSqueezed: Int = 0,
        gain: Double = 0.0,
        dropped: Int = campaignDropped,
        measured: Boolean = true,
        alikeEarlier: Boolean = false
    ) = SavedDesign(
        layoutId = "made-$index",
        index = index,
        name = "Design $index",
        dropped = dropped,
        squeezed = campaignSqueezed,
        campaignDropped = campaignDropped,
        campaignSqueezed = campaignSqueezed,
        richness = 0.40 + gain,
        standard = 0.40,
        gain = gain,
        measured = measured,
        alikeEarlier = alikeEarlier
    )

    private fun order(vararg designs: SavedDesign, band: ClosedFloatingPointRange<Double>? = null): List<Int> =
        chooseDesign(designs.toList(), band).map { it.index }

    @Test
    fun `the richest design leads among designs that leave out as many of the campaign's words`() {
        assertEquals(listOf(2, 3, 1), order(design(1, gain = 0.02), design(2, gain = 0.30), design(3, gain = 0.15)))
    }

    @Test
    fun `a richer design that leaves out two more items still wins, and one that leaves out three more loses`() {
        assertEquals(
            listOf(2, 1),
            order(design(1, campaignDropped = 0, gain = 0.05), design(2, campaignDropped = 2, gain = 0.30)),
            "two items more is inside the slack"
        )
        assertEquals(
            listOf(1, 2),
            order(design(1, campaignDropped = 0, gain = 0.05), design(2, campaignDropped = 3, gain = 0.30)),
            "three items more is never preferred for being richer"
        )
    }

    @Test
    fun `the designs outside the slack follow the others, fewest left out first, then fewest squeezed, then the richest`() {
        val ordered = order(
            design(2, campaignDropped = 5, campaignSqueezed = 1, gain = 0.40),
            design(3, campaignDropped = 4, gain = 0.01),
            design(4, campaignDropped = 5, campaignSqueezed = 0, gain = 0.01),
            design(5, campaignDropped = 5, campaignSqueezed = 0, gain = 0.20),
            design(1, campaignDropped = 0, gain = 0.01)
        )

        assertEquals(listOf(1, 3, 5, 4, 2), ordered)
    }

    @Test
    fun `gains in the same step are a tie that fewer left out, then fewer squeezed, then the lowest number settle`() {
        assertEquals(
            listOf(2, 1),
            order(design(1, campaignDropped = 1, gain = 0.12), design(2, campaignDropped = 0, gain = 0.10)),
            "0.12 and 0.10 are in the same step, so the one that leaves out fewer leads"
        )
        assertEquals(
            listOf(2, 1),
            order(design(1, campaignSqueezed = 3, gain = 0.12), design(2, campaignSqueezed = 1, gain = 0.10))
        )
        assertEquals(listOf(1, 2, 3), order(design(3, gain = 0.11), design(1, gain = 0.10), design(2, gain = 0.12)))
    }

    @Test
    fun `a step is counted exactly, whatever the rounding of the sum`() {
        assertEquals(listOf(2, 1), order(design(1, gain = 0.14), design(2, gain = 0.15)))
        assertEquals(listOf(1, 2), order(design(1, gain = 0.10), design(2, gain = 0.14)), "0.10 and 0.14 are a tie")
        assertEquals(listOf(2, 1), order(design(1, gain = -0.04), design(2, gain = 0.01)), "a gain below nothing is below a step")
    }

    @Test
    fun `the campaign's counts decide and not the proof's, which counts the copy at the limits too`() {
        assertEquals(
            listOf(2, 1),
            order(design(1, campaignDropped = 3, dropped = 0), design(2, campaignDropped = 0, dropped = 40)),
            "the design that leaves out fewer of the campaign's own words leads, though the proof counts more"
        )
    }

    @Test
    fun `with a band the gain nearest to it leads, a gain inside it is nearest, and a tie in steps is settled as before`() {
        val band = 0.15..0.25

        assertEquals(
            listOf(2, 3, 1),
            order(design(1, gain = 0.02), design(2, gain = 0.18), design(3, gain = 0.30), band = band)
        )
        assertEquals(
            listOf(2, 1),
            order(design(1, campaignDropped = 1, gain = 0.20), design(2, campaignDropped = 0, gain = 0.22), band = band),
            "both inside the band: the one that leaves out fewer leads"
        )
        assertEquals(
            listOf(1, 2),
            order(design(1, campaignDropped = 0, gain = 0.02), design(2, campaignDropped = 3, gain = 0.20), band = band),
            "a design that leaves out three more is not preferred for being in the band"
        )
    }

    @Test
    fun `with the band of a density the designs nearest to it lead, and a design in the band that looks like one made earlier follows the others of its group`() {
        val rich = Density.RICH.band

        assertEquals(
            listOf(3, 2, 1),
            order(design(1, gain = 0.30, alikeEarlier = true), design(2, gain = -0.10), design(3, gain = 0.06), band = rich),
            "the design in the rich band that looks like an earlier one still follows the two that do not"
        )
        assertEquals(
            listOf(2, 1, 3),
            order(
                design(1, gain = 0.30, alikeEarlier = true),
                design(2, gain = 0.30),
                design(3, gain = 0.30, alikeEarlier = true),
                band = rich
            ),
            "alike designs keep their own order after the others"
        )
        assertEquals(
            listOf(3, 2),
            order(design(2, gain = 0.20), design(3, gain = 0.0), band = Density.QUIET.band),
            "the quiet band is the one that the lower gain is nearest to"
        )
    }

    @Test
    fun `a design whose richness was not measured follows the measured ones of the close group, whatever their gain`() {
        assertEquals(
            listOf(2, 1),
            order(design(1, measured = false), design(2, gain = -0.04)),
            "a measured gain of -0.04 is below nothing, and still above a gain that was never measured"
        )
        assertEquals(
            listOf(2, 3, 1),
            order(design(1, measured = false), design(2, gain = -0.04), design(3, campaignDropped = 1, gain = -0.30))
        )
        assertEquals(
            listOf(2, 1),
            order(design(1, measured = false), design(2, gain = -0.04), band = 0.0..0.10),
            "with a band as well: the unmeasured gain of nothing is not inside it"
        )
        assertEquals(
            listOf(4, 2, 3, 1),
            order(
                design(1, campaignDropped = 1, campaignSqueezed = 2, measured = false),
                design(2, measured = false),
                design(3, measured = false),
                design(4, gain = -0.30)
            ),
            "among the unmeasured the fewest left out, the fewest squeezed and the lowest number settle, as before"
        )
    }

    @Test
    fun `a design whose richness was not measured stays ahead of the designs outside the slack`() {
        assertEquals(
            listOf(1, 2),
            order(design(1, measured = false), design(2, campaignDropped = 3, gain = 0.40))
        )
    }

    @Test
    fun `no designs are no order`() {
        assertEquals(emptyList(), chooseDesign(emptyList()))
    }

    @Test
    fun `a difference of two gains is more than a step only when it is more than five hundredths in thousandths`() {
        assertFalse(exceedsStep(0.2 - 0.15), "0.2 less 0.15 is a step, not more than one")
        assertFalse(exceedsStep(0.05))
        assertTrue(exceedsStep(0.051))
        assertFalse(exceedsStep(-0.3))
    }

    @Test
    fun `a design that looks like one made earlier for the campaign follows the others of its group, whatever its gain`() {
        assertEquals(listOf(2, 3, 1), order(design(1, gain = 0.30, alikeEarlier = true), design(2, gain = 0.02), design(3, gain = 0.01)))
    }

    @Test
    fun `among designs that look like earlier ones the measured lead and then the richest, and an unmeasured one that does not look like one leads them`() {
        assertEquals(
            listOf(2, 3, 1),
            order(
                design(1, gain = 0.30, measured = false, alikeEarlier = true),
                design(2, gain = 0.02, alikeEarlier = true),
                design(3, gain = 0.01, alikeEarlier = true)
            )
        )
        assertEquals(listOf(2, 1), order(design(1, gain = 0.30, alikeEarlier = true), design(2, measured = false)))
    }

    @Test
    fun `a design outside the slack stays behind the group whether or not it looks like an earlier one`() {
        assertEquals(listOf(1, 2), order(design(1, campaignDropped = 0, alikeEarlier = true), design(2, campaignDropped = 5, gain = 0.40)))
    }
}
