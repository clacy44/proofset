package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.FontRef
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.measureLayer
import io.github.clacy44.creative.pipeline.template.CopyVariant
import io.github.clacy44.creative.pipeline.template.ExampleBrand
import io.github.clacy44.creative.pipeline.template.Pairing
import io.github.clacy44.creative.pipeline.template.briefOf
import io.github.clacy44.creative.pipeline.template.campaignContent
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.limitCopy
import io.github.clacy44.creative.pipeline.template.localesOf
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineAccent
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import io.github.clacy44.creative.pipeline.template.under
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

private val families = listOf("diagonal", "orbit", "arch", "fullbleed")

private fun asked(plan: LayoutPlan, word: HeadlineAccent, face: AccentFace): LayoutPlan =
    plan.copy(headlineAccent = word, direction = ArtDirection(type = TypeDirection(accentFace = face)))

private fun headlineOf(document: CreativeDocument): Layer.Text =
    document.layers.filterIsInstance<Layer.Text>().single { it.slot == "headline" }

/**
 * A word in a second face sits in its line wherever the line fitted in the line's own face: at every preset size, for
 * both example brands, in both languages, with the campaign's words and with words at the limits, the headline is still
 * built and still inside its box, or the build records that the face was dropped.
 */
class TypeRunFitTest {
    private class Case(
        val brand: ExampleBrand,
        val locale: String,
        val limit: Boolean
    ) {

        val label = brand.id + " " + locale + if (limit) " limit copy" else " campaign copy"
    }

    private val cases = exampleBrands.flatMap { brand ->
        localesOf(brand).flatMap { locale -> listOf(false, true).map { Case(brand, locale, it) } }
    }

    private fun build(plan: LayoutPlan, case: Case, format: Format): BuildResult {
        val campaign = campaignContent(case.brand, CopyVariant.STUDIO, briefOf(case.brand).products.first(), case.locale)
        val content = if (case.limit) limitCopy(campaign) else campaign

        return buildDocument(compiled(plan), format, content, case.brand.tokens, exampleFonts)
    }

    @Test
    fun `a last or first word in the script or the text face is built wherever the headline fits in its own face, and stays in its box`() {
        var builds = 0
        var dropped = 0

        for (family in families)
            for (case in cases)
                for (format in builtInFormats()) {
                    val base = builtInPlan(family)!!
                    val plain = build(asked(base, HeadlineAccent.LAST_WORD, AccentFace.SAME), case, format)

                    if (plain !is BuildResult.Built)
                        continue

                    val own = measureLayer(headlineOf(plain.document), case.brand.context(case.locale)).text!!

                    for ((word, face) in listOf(HeadlineAccent.LAST_WORD to AccentFace.SCRIPT, HeadlineAccent.FIRST_WORD to AccentFace.TEXT)) {
                        val where = family + " " + format.name + " " + case.label + " " + word + " " + face
                        val result = build(asked(base, word, face), case, format)
                        val document = assertIs<BuildResult.Built>(result, where).document
                        val headline = headlineOf(document)
                        val measured = measureLayer(headline, case.brand.context(case.locale)).text!!
                        builds++

                        if (!own.overflow)
                            assertFalse(measured.overflow, "the headline overflows its box: $where")

                        assertFalse(measured.missingGlyphs, "the headline has no glyph for some of its words: $where")
                        val accent = headline.accent

                        if (accent != null && accent.font == null) {
                            dropped++
                            assertTrue(document.origin!!.accentFaceDropped, "a dropped face is recorded: $where")
                        }

                        if (accent != null && accent.font != null)
                            assertFalse(document.origin!!.accentFaceDropped, "a kept face is not a drop: $where")
                    }
                }

        assertTrue(builds > 1000, "builds: $builds")
        println("TypeRunFitTest: $builds builds, $dropped with the face dropped")
    }

    private fun russian(): ProofCampaign {
        val base = proofCampaignOf(larkwell)
        val tokens = larkwell.under(Pairing("Inter", FontRef("Inter", 600), FontRef("Inter", 400)))

        return ProofCampaign(
            tokens,
            base.fonts,
            base.locales,
            base.customFormats,
            base.copy.mapValues { (_, copy) -> copy.copy(headline = "Fresh лето") }
        )
    }

    @Test
    fun `a script face that lacks a letter of the word is dropped, the word keeps its line's face, and the proof reports the mend`() = runBlocking {
        val template = compiled(asked(builtInPlan("diagonal")!!, HeadlineAccent.LAST_WORD, AccentFace.SCRIPT))
        val proof = proveTemplate(template, russian())
        assertEquals(emptyList(), proof.problems.filter { "no glyph" in it }, "the headline is drawn in its own face")
        assertTrue(proof.mends.isNotEmpty(), "a mend for each shape the face was dropped in")
        assertTrue(proof.mends.all { it.kind == MendKind.ACCENT_FACE_DROPPED })
        assertEquals(proof.mends.size, proof.mends.map { it.shape }.distinct().size)
        assertTrue(proof.notes.any { "second face cannot set that word" in it }, proof.notes.toString())

        val built = proveTemplate(template, proofCampaignOf(migasol))
        assertEquals(emptyList(), built.mends, "a word the face can draw is set in it")
    }

    @Test
    fun `a word accent that asks for no second face keeps the line's face, and a build with no face to drop records no mend`() {
        val case = Case(migasol, "en", false)
        val format = builtInFormats().first { it.width == 1080 && it.height == 1080 }
        val document = assertIs<BuildResult.Built>(build(asked(builtInPlan("diagonal")!!, HeadlineAccent.LAST_WORD, AccentFace.SAME), case, format)).document
        assertNotNull(headlineOf(document).accent)
        assertNull(headlineOf(document).accent!!.font)
        assertFalse(document.origin!!.accentFaceDropped)
    }
}
