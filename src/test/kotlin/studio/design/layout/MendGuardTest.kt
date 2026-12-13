package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.richness.PlanRichness
import io.github.clacy44.creative.studio.design.look.poorerClause
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The guard that keeps the layout that passed when the mended one has less to it. */
class MendGuardTest {
    private fun scoreOf(gain: Double, measured: Boolean = true) = PlanScore(
        richness = PlanRichness(
            richness = 0.4 + gain,
            standard = 0.4,
            gain = gain,
            classes = emptyMap(),
            terms = emptyMap()
        ),
        millis = 1,
        measured = measured
    )

    @Test
    fun `a mended layout whose gain is lower by more than one step is poorer`() {
        assertEquals("poorer", poorerGuard(scoreOf(0.20), scoreOf(0.14))?.word)
        assertEquals("poorer", poorerGuard(scoreOf(0.05), scoreOf(-0.01))?.word)
    }

    @Test
    fun `a loss of one step or less, a gain, or a richness that is not known is not poorer`() {
        assertNull(poorerGuard(scoreOf(0.20), scoreOf(0.15)), "exactly one step is noise")
        assertNull(poorerGuard(scoreOf(0.20), scoreOf(0.30)))
        assertNull(poorerGuard(null, scoreOf(0.0)))
        assertNull(poorerGuard(scoreOf(0.2), null))
    }

    @Test
    fun `a score that was not measured is a richness that is not known, on either side`() {
        assertNull(poorerGuard(scoreOf(0.20), scoreOf(0.0, measured = false)), "measured 0.20 against a mended layout never measured")
        assertNull(poorerGuard(scoreOf(0.0, measured = false), scoreOf(-0.50)), "a layout that passed and was never measured")
        assertNull(poorerGuard(scoreOf(0.20), NOT_SCORED))
        assertNull(poorerGuard(NOT_SCORED, NOT_SCORED))
    }

    @Test
    fun `for a density the distance to its range is compared, so a layout that moves toward the range is not poorer though it has less`() {
        assertNull(poorerGuard(scoreOf(0.30), scoreOf(0.0), Density.QUIET), "from far above the quiet range to inside it")
        assertNull(poorerGuard(scoreOf(0.0), scoreOf(0.0), Density.RICH), "no change")
        assertNull(poorerGuard(scoreOf(0.0), scoreOf(0.03), Density.RICH), "toward the rich range")
        assertNull(poorerGuard(scoreOf(0.30), scoreOf(0.20), Density.RICH), "inside the range on both sides, whatever the gains")
    }

    @Test
    fun `for a density a mended layout that is further from its range by more than one step is held back, whether it is poorer or richer`() {
        assertEquals("poorer", poorerGuard(scoreOf(0.06), scoreOf(-0.01), Density.RICH)?.word)
        assertEquals("poorer", poorerGuard(scoreOf(0.0), scoreOf(0.30), Density.QUIET)?.word, "richer than a quiet design is asked to be")
        assertNull(poorerGuard(scoreOf(0.06), scoreOf(0.02), Density.RICH), "one step from the range is noise")
        assertNull(poorerGuard(null, scoreOf(0.0), Density.RICH))
        assertNull(poorerGuard(scoreOf(0.0), scoreOf(0.3, measured = false), Density.QUIET))
    }

    @Test
    fun `the sentence of a held back layout names the range of the density, and the one of no density says it has less to it`() {
        assertEquals(
            "The mended layout is further from the Rich range than the one that passed.",
            poorerGuard(scoreOf(0.06), scoreOf(-0.01), Density.RICH)?.sentence
        )
        assertEquals(
            "The mended layout is further from the Quiet range than the one that passed.",
            poorerGuard(scoreOf(0.0), scoreOf(0.30), Density.QUIET)?.sentence
        )
        assertEquals(
            "The mended layout is further from the Balanced range than the one that passed.",
            poorerGuard(scoreOf(0.04), scoreOf(0.30), Density.BALANCED)?.sentence
        )
        assertEquals("The mended layout has less to it than the one that passed.", poorerGuard(scoreOf(0.20), scoreOf(0.14))?.sentence)
        assertEquals("has less to it than the one that passed", poorerClause(null))
        assertEquals("is further from the Rich range than the one that passed", poorerClause(Density.RICH))
    }

    @Test
    fun `a mended layout that looks like another design is the alike guard, with its sentence, and one that does not has none`() {
        assertNull(alikeGuard(alike = false))
        assertEquals("alike", alikeGuard(alike = true)?.word)
        assertEquals("The mended layout looks like another design of this campaign.", alikeGuard(alike = true)?.sentence)
    }
}
