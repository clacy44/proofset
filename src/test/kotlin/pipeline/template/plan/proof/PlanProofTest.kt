package io.github.clacy44.creative.pipeline.template.plan.proof

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.customFormat
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.ItemSpec
import io.github.clacy44.creative.pipeline.template.builtInTemplates
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.goodPlanFiles
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PROOF_HERO
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

@Tag("slow")
class PlanProofTest {
    private val sizes = builtInFormats().size

    @Test
    fun `every good plan passes the proof under both example campaigns, in every language, with the campaign's copy and with copy at the limits`() = runBlocking {
        for (file in goodPlanFiles)
            for (brand in exampleBrands) {
                val proof = proveTemplate(compiled(readPlan(file)), proofCampaignOf(brand))
                assertEquals(emptyList(), proof.problems, "$file ${brand.id}")
                assertTrue(proof.passed)
                assertEquals(sizes, proof.sizes)
                assertEquals(2, proof.locales)
                assertEquals(sizes * 2 * 2, proof.builds)
                assertTrue(proof.notes.size <= MAX_PROOF_NOTES)
            }
    }

    @Test
    fun `the campaign's own copy counts for what is left out or squeezed are part of the totals, and the copy at the limits accounts for the rest`() = runBlocking {
        var limitOnly = 0

        for (file in goodPlanFiles)
            for (brand in exampleBrands) {
                val proof = proveTemplate(compiled(readPlan(file)), proofCampaignOf(brand))
                assertTrue(proof.campaignDropped <= proof.dropped, "$file ${brand.id}")
                assertTrue(proof.campaignSqueezed <= proof.squeezed, "$file ${brand.id}")

                if (proof.campaignDropped < proof.dropped || proof.campaignSqueezed < proof.squeezed)
                    limitOnly++
            }

        assertTrue(limitOnly > 0, "the limit copy never left anything out or squeezed it, so the two counts could not be told apart")
        // A required legal line is not left out, so a layout that covers it fails; an optional one is left out with the
        // campaign's own copy as well as with the limit copy.
        val plan = basePlan.withShape(AspectClass.SQUARE) { it.copy(logo = PlanLogo(LogoCorner.BOTTOM_LEFT, LogoSize.LARGE)) }
        val optional = proveTemplate(compiled(plan), proofCampaignOf(larkwell))
        assertTrue(optional.campaignDropped > 0, "dropped ${optional.dropped}, campaign ${optional.campaignDropped}")
    }

    @Test
    fun `the campaign's own sizes are proved besides the presets`() = runBlocking {
        val custom = listOf(customFormat(500, 500), customFormat(250, 700))
        val proof = proveTemplate(compiled(basePlan), proofCampaignOf(migasol, custom))
        assertEquals(emptyList(), proof.problems)
        assertEquals(sizes + 2, proof.sizes)
        assertEquals((sizes + 2) * 2 * 2, proof.builds)
    }

    @Test
    fun `each of the four built-in templates passes the proof, so the overlap rules hold at the limits for them too`() = runBlocking {
        for (template in builtInTemplates())
            for (brand in exampleBrands)
                assertEquals(
                    emptyList(),
                    proveTemplate(template, proofCampaignOf(brand)).problems,
                    "${template.id} ${brand.id}"
                )
    }

    @Test
    fun `a layout whose logo covers a required legal line fails with a sentence that names the size, the shape, the language, the copy and the reason`() = runBlocking {
        val plan = basePlan.withShape(AspectClass.SQUARE) { it.copy(logo = PlanLogo(LogoCorner.BOTTOM_LEFT, LogoSize.LARGE)) }
        assertEquals(emptyList(), checkPlan(plan))
        val base = proofCampaignOf(larkwell)
        val required = ProofCampaign(
            base.tokens,
            base.fonts,
            base.locales,
            base.customFormats,
            base.copy.mapValues { it.value.copy(legalRequired = true) }
        )
        val proof = proveTemplate(compiled(plan), required)
        assertFalse(proof.passed)
        assertEquals(
            "Square social 1080\u00D71080 (square, en and es-MX, campaign and limit copy): legal: the \"legal\" column lies outside the safe area and the legal line cannot be left out",
            proof.problems.first()
        )
        // The proof ran every size to the end: the later sizes' faults are told, and each fault of a size is one
        // sentence, not one for each language and copy case.
        assertEquals(sizes * 2 * 2, proof.builds)
        // Seven since the story is laid out as a square size (StoryFrame.kt): the square's four sizes (1080 by 1080,
        // the story, 300 by 250, 336 by 280) and the three strips.
        assertEquals(7, proof.problems.size, proof.problems.toString())
        assertEquals(proof.problems.distinct(), proof.problems)
        assertTrue(proof.problems.any { it.startsWith("Mobile banner 320\u00D750 (strip, en and es-MX, campaign and limit copy): legal:") }, proof.problems.toString())
        // The same layout is fine when the legal line is not required: the line is left out and the proof says so as a
        // note, not a failure.
        val optional = proveTemplate(compiled(plan), proofCampaignOf(larkwell))
        assertEquals(emptyList(), optional.problems)
        assertTrue(optional.dropped > 0, "dropped ${optional.dropped}, squeezed ${optional.squeezed}, notes ${optional.notes}")
        assertTrue(optional.notes.any { it.startsWith("At ") && " sizes the legal line is left out: " in it && "8 px" !in it }, optional.notes.toString())
        assertTrue(optional.notes.none { "legal is left out" in it }, "told once, not size by size: ${optional.notes}")
    }

    @Test
    fun `every fault is filed under the shape of its size, and the wide and strip sizes under landscape, whose colors their banners take`() = runBlocking {
        val plan = basePlan.withShape(AspectClass.SQUARE) { it.copy(logo = PlanLogo(LogoCorner.BOTTOM_LEFT, LogoSize.LARGE)) }
        val base = proofCampaignOf(larkwell)
        val required = ProofCampaign(
            base.tokens,
            base.fonts,
            base.locales,
            base.customFormats,
            base.copy.mapValues { it.value.copy(legalRequired = true) }
        )
        val proof = proveTemplate(compiled(plan), required)
        assertEquals(proof.problems, proof.faults.map { it.sentence })
        val squares = proof.faults.filter { "(square, " in it.sentence }
        val banners = proof.faults.filter { "(strip, " in it.sentence || "(wide, " in it.sentence }
        assertTrue(squares.isNotEmpty() && banners.isNotEmpty(), proof.problems.toString())
        assertEquals(setOf<AspectClass?>(AspectClass.SQUARE), squares.map { it.shape }.toSet())
        assertEquals(setOf<AspectClass?>(AspectClass.LANDSCAPE), banners.map { it.shape }.toSet())
        assertEquals(proof.faults.size, squares.size + banners.size, "every fault of this layout is in a square or a banner size")
    }

    @Test
    fun `a fault found in one language and one copy case is told for that language and that copy case only`() = runBlocking {
        val base = proofCampaignOf(larkwell)
        val copy = base.copy + ("es-MX" to base.copy.getValue("es-MX").copy(cta = "x".repeat(41)))
        val proof = proveTemplate(compiled(basePlan), ProofCampaign(base.tokens, base.fonts, base.locales, base.customFormats, copy))
        assertFalse(proof.passed)
        assertTrue(
            proof.problems.all { "cta: the button label has 41 characters; the limit is 40" in it },
            proof.problems.toString()
        )
        assertTrue(proof.problems.all { ", es-MX, campaign copy): " in it }, proof.problems.toString())
        assertEquals(sizes, proof.problems.size, "one sentence for each size")
    }

    @Test
    fun `a language the campaign has no copy for is a problem of its own`() = runBlocking {
        val base = proofCampaignOf(migasol)
        val campaign = ProofCampaign(base.tokens, base.fonts, listOf("en", "fr-CA"), emptyList(), base.copy)
        val proof = proveTemplate(compiled(basePlan), campaign)
        assertEquals(listOf("There is no copy for the language fr-CA, so the layout cannot be proved in it"), proof.problems)
        assertEquals(1, proof.locales)
    }

    @Test
    fun `an engine that stops on a template is a problem in a sentence and not an exception`() = runBlocking {
        val template = compiled(basePlan)
        val broken = template.copy(layouts = template.layouts.mapValues { (_, layout) ->
            layout.copy(stacks = layout.stacks.map { stack ->
                stack.copy(items = stack.items.map { item: ItemSpec -> if (item.slot == "headline") item.copy(style = item.style.copy(maxLines = 0, maxSize = "1e1u")) else item })
            })
        })
        val proof = proveTemplate(broken, proofCampaignOf(migasol))
        assertFalse(proof.passed)
        assertTrue(proof.problems.all { it.contains("(") && it.contains("copy)") }, proof.problems.toString())
    }

    /**
     * A map of copy that runs [cancel] when it is read for the third time, and counts the reads: one read is one build.
     */
    private class CancellingCopy(
        private val inner: Map<String, CreativeContent>,
        private val cancel: () -> Unit
    ) : Map<String, CreativeContent> by inner {

        val reads = AtomicInteger()

        override fun get(key: String): CreativeContent? {
            if (reads.incrementAndGet() == 3)
                cancel()

            return inner[key]
        }
    }

    @Test
    fun `cancelling stops the proof between builds, within one build of the cancel`() = runBlocking {
        val base = proofCampaignOf(migasol)
        var job: Deferred<PlanProof>? = null
        val copy = CancellingCopy(base.copy) { job?.cancel() }
        job = async(Dispatchers.Default, start = CoroutineStart.LAZY) {
            proveTemplate(compiled(basePlan), ProofCampaign(base.tokens, base.fonts, base.locales, base.customFormats, copy))
        }
        assertFailsWith<CancellationException> { job.await() }
        assertEquals(3, copy.reads.get(), "the proof built again after the cancel, or did not reach it")
    }

    @Test
    fun `a legal line that only the copy at the limits leaves out is told in a sentence of its own, and one the campaign's copy leaves out is told once`() = runBlocking {
        var limitOnly = 0

        // The campaign in every locale of the brand, and the same campaign in English alone: a size one locale's copy leaves the line out at is the campaign's own, so the second one is where the copy at the limits alone can leave it out.
        for (file in goodPlanFiles)
            for (brand in exampleBrands)
                for (englishOnly in listOf(false, true)) {
                    val template = compiled(readPlan(file))
                    val whole = proofCampaignOf(brand)

                    val campaign = if (!englishOnly) whole else
                        ProofCampaign(whole.tokens, whole.fonts, listOf("en"), whole.customFormats, mapOf("en" to whole.copy.getValue("en")))

                    val copies = campaign.copy.values.map { it.copy(hero = PROOF_HERO) }
                    val proof = proveTemplate(template, campaign)

                    fun leaves(content: CreativeContent, format: Format) =
                        (buildDocument(template, format, content, campaign.tokens, campaign.fonts) as? BuildResult.Built)
                            ?.document?.origin?.dropped.orEmpty().any { it.slot == "legal" }

                    // The proof builds every locale, so a size is the campaign's own when any locale's campaign copy leaves the line out there.
                    val formats = builtInFormats()
                    val only = formats.filter { format ->
                        copies.any { leaves(limitCopy(it), format) } && copies.none { leaves(it, format) }
                    }
                    limitOnly += only.size

                    if (only.isNotEmpty())
                        assertTrue(proof.notes.any { "sizes the legal line is left out with copy at the limits: " in it && it.startsWith("At ${only.size} of ${formats.size} ") }, "$file ${brand.id}: only=${only.map { it.id }} ${proof.notes}")
                    else
                        assertTrue(proof.notes.none { "with copy at the limits" in it }, "$file ${brand.id}: ${proof.notes}")
                }

        println("LIMIT-ONLY legal sizes over the good plans: $limitOnly")
        assertTrue(limitOnly > 0, "no size is left without its legal line by the copy at the limits alone, so the sentence has not been exercised")
    }
}
