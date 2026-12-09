package io.github.clacy44.creative.pipeline.template.plan.proof

import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.BannerBadge
import io.github.clacy44.creative.pipeline.template.plan.model.BannerDevices
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PlanBanners
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.systemPlan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * The proof measures the badge's words as it measures the headline's and the button's (PlanProof.kt, the Layer.Badge
 * branch: "badge: the badge words do not fit"). The engine never hands the proof a badge whose words do not fit: it
 * leaves such a badge out and says so (LayoutEngine.kt, "too small for its words"), so the sentence is a guard that
 * stands behind that rule, and what is measured here is what a person is told when a pill badge cannot carry its words.
 */
class BadgeFitProofTest {
    private val rule = Panel(PanelShape.RULE, Area(10, 0, 1, 12), Role.ACCENT, 100, false)

    private val pill = compiled(
        checkNotNull(systemPlan("flash-script"))
            .copy(banners = PlanBanners(wide = BannerDevices(listOf(rule), badge = BannerBadge.PILL))),
        "pill-badge"
    )

    private fun proof(words: List<String>) = runBlocking {
        val brand = exampleBrands.first()
        val base = proofCampaignOf(brand)
        proveTemplate(
            pill,
            ProofCampaign(
                base.tokens,
                base.fonts,
                base.locales,
                base.customFormats,
                base.copy.mapValues { it.value.copy(badge = words) }
            )
        )
    }

    @Test
    fun `a pill badge with short words is proved with no badge sentence, at every size`() {
        val proof = proof(listOf("SALE"))
        assertEquals(emptyList(), proof.problems.filter { it.contains("badge") }, proof.problems.toString())
    }

    @Test
    fun `a pill badge with words too long for it is never a problem of the proof, because the engine leaves the badge out and the proof says so in its notes`() {
        val long = proof(listOf("WWWWWWWWWWWWWWWWWWWWWWWW", "WWWWWWWWWWWWWWWWWWWWWWWW", "WWWWWWWWWWWWWWWWWWWWWWWW"))
        assertFalse(long.problems.any { it.contains("the badge words do not fit") }, long.problems.toString())
        assertTrue(long.dropped > 0, "positive control: the badges were left out at some sizes (${long.dropped})")
        assertTrue(long.notes.any { it.contains("badge") }, long.notes.toString())
        val short = proof(listOf("SALE"))
        assertTrue(
            long.dropped > short.dropped,
            "more badges are left out for long words (${long.dropped}) than for a short one (${short.dropped})"
        )
    }
}
