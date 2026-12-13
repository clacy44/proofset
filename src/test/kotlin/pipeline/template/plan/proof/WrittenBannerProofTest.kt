package io.github.clacy44.creative.pipeline.template.plan.proof

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.plateAsDrawn
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PROOF_HERO
import java.util.Locale
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.wideRow
import io.github.clacy44.creative.pipeline.template.plan.compiler.withBanners
import io.github.clacy44.creative.pipeline.template.plan.direct.law.fallBackToFamilyBanners
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

/** What the proof says of the ground under the words (WordsGround.kt), and nothing else it says. */
private fun groundSentences(sentences: List<String>) = sentences.filter { "its words have contrast" in it }

/**
 * In a plan that writes its wide, a finding of the ground under the words at the wide sizes refuses, as it does at any
 * other size; in a plan that does not, the same kind of finding at the family's banners is a note.
 */
@Tag("slow")
class WrittenBannerProofTest {
    private fun ringed(color: Role): LayoutPlan {
        val ring = Panel(PanelShape.RING, Area(0, 0, 12, 12), color, 100, false)

        return basePlan.withBanners(wideRow(4).copy(background = Role.SURFACE, panels = listOf(ring)), null)
    }

    @Test
    fun `an ink ring behind ink words in a written wide is refused by the proof, filed under the wide, and the fallback gives the wide back to the family`() {
        runBlocking {
            val plan = ringed(Role.INK)
            val proof = proveTemplate(compiled(plan), proofCampaignOf(migasol))

            val refused = groundSentences(proof.problems)
            assertTrue(refused.isNotEmpty(), proof.problems.toString())
            assertTrue(refused.all { "wide" in it }, refused.toString())
            assertEquals(emptyList(), groundSentences(proof.notes), "a written class is not a note")
            val groundFaults = proof.faults.filter { "its words have contrast" in it.sentence }
            assertTrue(groundFaults.isNotEmpty() && groundFaults.all { it.shape == AspectClass.WIDE }, proof.faults.map { it.shape }.toString())

            val corrected = fallBackToFamilyBanners(plan, proof.faults)
            assertNull(corrected.plan.layouts.wide)
            assertEquals(listOf(MendKind.BANNER_FAMILY), corrected.mends.map { it.kind })
            assertTrue(corrected.mends.single().sentence.endsWith("the studio drew its own banner for the wide sizes."), corrected.mends.single().sentence)

            val quiet = proveTemplate(compiled(ringed(Role.SURFACE)), proofCampaignOf(migasol))
            assertEquals(emptyList(), groundSentences(quiet.problems), "the control: a ring in the ground's own color")
        }
    }

    @Test
    fun `the wide banners of the flash-script system plan, which does not write them, are never refused for the ground under their words`() {
        runBlocking {
            val template = flashScript()
            val proofs = exampleBrands.map { proveTemplate(template, proofCampaignOf(it)) }

            for (proof in proofs)
                assertEquals(emptyList(), groundSentences(proof.problems), "no refusal at the family's banners")

            for (proof in proofs) {
                val filed = proof.faults.filter { it.shape == AspectClass.WIDE || it.shape == AspectClass.STRIP }.map { it.sentence }
                assertEquals(emptyList(), groundSentences(filed))
            }
        }
    }

    /**
     * The note side, without the proof's cap: the proof keeps at most MAX_PROOF_NOTES notes, picked one shape at a time,
     * so a finding that comes after the first note of its class may be cut from the list it returns. The ground sentences
     * of one build of the website hero banner are asked for directly: they are all notes and none refuses. And where the
     * proof's own notes hold no ground sentence, the list is full: the cap is the reason.
     */
    @Test
    fun `the ground findings at the family's wide banner of flash-script are notes in a build, and the proof's list is full when it shows none`() {
        val template = flashScript()
        val format = builtInFormats().single { it.id == "web-hero" }
        val noted = exampleBrands.map { brand ->
            val campaign = proofCampaignOf(brand)
            val content = campaign.copy.getValue("en").copy(hero = PROOF_HERO)
            val built = assertIs<BuildResult.Built>(buildDocument(template, format, content, campaign.tokens, campaign.fonts))
            val context = RenderContext(campaign.tokens, campaign.fonts, { null }, Locale.forLanguageTag("en"))
            groundSentencesOf(template, plateAsDrawn(template, built.document, content), context, format)
        }
        assertEquals(emptyList(), noted.flatMap { it.refused }, "nothing refuses")
        assertTrue(noted.any { sentences -> sentences.noted.any { "its words have contrast" in it } }, noted.map { it.noted }.toString())

        runBlocking {
            for (brand in exampleBrands) {
                val proof = proveTemplate(template, proofCampaignOf(brand))
                assertTrue(groundSentences(proof.notes).isNotEmpty() || proof.notes.size == MAX_PROOF_NOTES, "${proof.notes.size} notes")
            }
        }
    }

    private fun flashScript(): Template {
        val text = Files.readString(Path.of("src/main/resources/layouts/systems/flash-script.json"))

        return assertIs<PlanResult.Ok<AcceptedPlan>>(acceptPlan(text, "system-flash-script")).value.template
    }
}
