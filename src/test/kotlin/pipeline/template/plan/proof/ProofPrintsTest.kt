package io.github.clacy44.creative.pipeline.template.plan.proof

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.customFormat
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.plateAsDrawn
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PROOF_HERO
import io.github.clacy44.creative.pipeline.template.plan.variety.sizePrintOf
import io.github.clacy44.creative.studio.design.model.LayoutProofRecord
import io.github.clacy44.creative.studio.studioJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Tag

/** What the proof keeps of how a design is arranged: one print for each preset size, from builds it makes anyway. */
@Tag("slow")
class ProofPrintsTest {
    private val template = compiled(basePlan)
    private val presets = builtInFormats()

    @Test
    fun `the proof keeps one print for each preset size, from the campaign's own copy in the first language, and makes no build for it`() = runBlocking {
        val campaign = proofCampaignOf(migasol, listOf(customFormat(500, 500)))
        val proof = proveTemplate(template, campaign)
        val locale = campaign.locales.first()

        assertTrue(campaign.locales.size > 1, "positive control: the campaign has more than one language")
        assertEquals(presets.map { it.id }.toSet(), proof.prints.keys, "the 17 presets and not the campaign's own size")
        assertEquals((presets.size + 1) * campaign.locales.size * 2, proof.builds, "the builds are the sizes, the languages and the two copy cases, as before")

        for (format in presets.filter { it.id in setOf("story", "leaderboard", "social-square", "widescreen") }) {
            val content = campaign.copy.getValue(locale).copy(hero = PROOF_HERO)
            val built = assertIs<BuildResult.Built>(buildDocument(template, format, content, campaign.tokens, exampleFonts))

            assertEquals(sizePrintOf(plateAsDrawn(template, built.document, content)), proof.prints[format.id], format.id)
        }
    }

    @Test
    fun `a proof made without prints has none, and a stored proof of an older production reads as it did`() {
        val bare = PlanProof(problems = emptyList(), notes = emptyList(), builds = 0, sizes = 0, locales = 0, dropped = 0, squeezed = 0)
        val stored = """{"sizes":17,"locales":2,"builds":68,"dropped":102,"squeezed":24,"notes":["Square social 1080x1080 (square, en, campaign copy): one note"]}"""
        val record = studioJson.decodeFromString(LayoutProofRecord.serializer(), stored)

        assertEquals(emptyMap(), bare.prints)
        assertTrue(bare.passed)
        assertEquals(68, record.builds)
        assertEquals(null, record.templateDigest)
        assertEquals(1, record.notes.size)
    }
}
