package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.ToneMode
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.builtInPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.planText
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofCampaign
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import java.awt.Color
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/**
 * The contrast rule for words on a tinted photograph (PlanTint.kt): they must read against the tint over black and over
 * white, the worst cases of any photograph.
 */
class PlanTintTest {
    private val tintedField: Template by lazy { assertIs<PlanResult.Ok<AcceptedPlan>>(
        acceptPlan(planText("src/main/resources/layouts/systems/tinted-field.json"), "system-tinted-field")
    ).value.template }

    private fun tokensWith(primary: Color, onPrimary: Color): BrandTokens = migasol.tokens.let {
        BrandTokens(
            it.colors + ("primary" to primary) + ("onPrimary" to onPrimary),
            it.display,
            it.text,
            it.logos,
            it.logoAspects,
            it.revision,
            it.logoInks
        )
    }

    private fun context(tokens: BrandTokens) = RenderContext(tokens, exampleFonts, { null }, Locale.ENGLISH)

    private fun documentOf(formatId: String, tokens: BrandTokens, template: Template = tintedField): CreativeDocument {
        val format = builtInFormats().single { it.id == formatId }
        val content = proofCampaignOf(migasol).copy.getValue("en")
        return assertIs<BuildResult.Built>(buildDocument(template, format, content, tokens, exampleFonts), formatId).document
    }

    private val sizes = listOf("social-square", "social-portrait", "story", "social-landscape")

    private fun problems(tokens: BrandTokens): List<String> = sizes.flatMap { tintGroundProblems(documentOf(it, tokens), context(tokens)) }

    @Test
    fun `the two extremes of a tint are the tint over black and over white, moved by the amount of the tone`() {
        assertEquals(TintExtremes(Color(51, 27, 18), Color(128, 104, 95)), tintExtremes(Color(73, 39, 26), 70))
        assertEquals(TintExtremes(Color.BLACK, Color.WHITE), tintExtremes(Color(73, 39, 26), 0), "no tint, the photograph itself")
        assertEquals(
            TintExtremes(Color(73, 39, 26), Color(73, 39, 26)),
            tintExtremes(Color(73, 39, 26), 100),
            "all tint, one color"
        )
    }

    @Test
    fun `the tinted field design draws a tinted picture with the background color as its tint, and the words of a shape lie on it`() {
        val doc = documentOf("social-square", migasol.tokens)
        val pictures = doc.layers.filterIsInstance<Layer.Image>().filter { it.tone.mode == ToneMode.TINTED }
        assertTrue(pictures.isNotEmpty(), "the positive control: the document has a tinted picture")
        assertTrue(pictures.all { it.tone.tint != null && it.tone.amount == 70 }, pictures.toString())
    }

    @Test
    fun `a dark tint under light words is accepted at every size`() {
        assertEquals(emptyList(), problems(migasol.tokens))
        assertEquals(emptyList(), problems(tokensWith(Color(40, 40, 40), Color.WHITE)))
    }

    @Test
    fun `a light tint under dark words is accepted, and under light words is refused`() {
        assertEquals(emptyList(), problems(tokensWith(Color(240, 240, 240), Color.BLACK)))
        val refused = problems(tokensWith(Color(240, 240, 240), Color.WHITE))
        assertTrue(refused.isNotEmpty())
    }

    @Test
    fun `a mid tint is refused under light words and under dark words, with the two contrast ratios and what is needed`() {
        for (words in listOf(Color.WHITE, Color.BLACK)) {
            val refused = problems(tokensWith(Color(110, 110, 110), words))
            assertTrue(refused.isNotEmpty(), "words $words")

            for (sentence in refused) {
                assertTrue("its words lie on a tinted photograph whose tint is too near their color" in sentence, sentence)
                assertTrue(Regex("contrast \\d+\\.\\d to 1 against the tint over black and \\d+\\.\\d to 1 over white and need [34]\\.\\d to 1").containsMatchIn(sentence), sentence)
            }
        }
    }

    @Test
    fun `a dark tint under dark words is refused, as a design with no tinted picture is never judged`() {
        assertTrue(problems(tokensWith(Color(40, 40, 40), Color.BLACK)).isNotEmpty())
        val arch = compiled(checkNotNull(builtInPlan("arch")))
        val doc = documentOf("social-square", migasol.tokens, arch)
        assertTrue(doc.layers.filterIsInstance<Layer.Image>().none { it.tone.mode == ToneMode.TINTED })
        assertEquals(emptyList(), tintGroundProblems(doc, context(migasol.tokens)))
    }

    @Test
    fun `the proof refuses a tint the words cannot be read on, and accepts the dark tint of the example brand`() = runBlocking {
        val ok = proveTemplate(tintedField, proofCampaignOf(migasol))
        assertEquals(emptyList(), ok.problems)
        val mid = tokensWith(Color(110, 110, 110), Color.WHITE)
        val campaign = proofCampaignOf(migasol)
        val refused = proveTemplate(
            tintedField,
            ProofCampaign(mid, campaign.fonts, campaign.locales, campaign.customFormats, campaign.copy)
        )
        assertTrue(
            refused.problems.any { "its words lie on a tinted photograph whose tint is too near their color" in it },
            refused.problems.toString()
        )
    }
}
