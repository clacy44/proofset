package io.github.clacy44.creative.pipeline.template.plan.proof

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import java.awt.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** What a proof says when it has built nothing, and what it says of an engine that stops. */
class PlanProofRefusalTest {
    @Test
    fun `a proof that built nothing because the campaign has no language does not pass`() = runBlocking {
        val base = proofCampaignOf(migasol)
        val proof = proveTemplate(
            compiled(basePlan),
            ProofCampaign(base.tokens, base.fonts, emptyList(), emptyList(), emptyMap())
        )
        assertFalse(proof.passed)
        assertEquals(0, proof.builds)
        assertEquals(listOf("The campaign has no language to prove the layout in"), proof.problems)
    }

    @Test
    fun `a campaign whose copy has none of its languages says so for each language and does not add the empty sentence`() = runBlocking {
        val base = proofCampaignOf(larkwell)
        val proof = proveTemplate(
            compiled(basePlan),
            ProofCampaign(base.tokens, base.fonts, listOf("fr-CA"), emptyList(), emptyMap())
        )
        assertFalse(proof.passed)
        assertEquals(
            listOf("There is no copy for the language fr-CA, so the layout cannot be proved in it"),
            proof.problems
        )
    }

    /** Colors that cannot be read: the engine stops with an exception that no layout is to blame for. */
    private class UnreadableColors : Map<String, Color> by emptyMap() {
        override fun get(key: String): Color = throw UnsupportedOperationException("secret detail of the engine")
    }

    @Test
    fun `an engine that throws is a fixed sentence for the person and the exception is kept apart for a log`() = runBlocking {
        val base = proofCampaignOf(migasol)
        val tokens = BrandTokens(
            UnreadableColors(),
            base.tokens.display,
            base.tokens.text,
            base.tokens.logos,
            base.tokens.logoAspects,
            base.tokens.revision
        )
        val proof = proveTemplate(
            compiled(basePlan),
            ProofCampaign(tokens, base.fonts, base.locales, emptyList(), base.copy)
        )
        assertFalse(proof.passed)
        assertTrue(proof.problems.isNotEmpty())
        for (problem in proof.problems) {
            assertTrue(problem.endsWith(": the layout engine stopped before it could build this size"), problem)
            assertFalse("secret detail" in problem, problem)
            assertFalse("Exception" in problem, problem)
        }
        assertEquals(
            builtInFormats().size,
            proof.problems.size,
            "one sentence for each size, whatever the language and the copy"
        )
        assertTrue(
            proof.engineErrors.isNotEmpty() && proof.engineErrors.size <= MAX_PROOF_NOTES,
            proof.engineErrors.toString()
        )
        assertTrue(
            proof.engineErrors.all { it.endsWith("UnsupportedOperationException: secret detail of the engine") },
            proof.engineErrors.toString()
        )
    }
}
