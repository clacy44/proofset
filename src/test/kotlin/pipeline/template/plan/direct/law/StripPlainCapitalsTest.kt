package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.TextTransform
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.STRIP_FAMILY_NOTE
import io.github.clacy44.creative.pipeline.template.layout.STRIP_PLAIN_NOTE
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The 320x50 strip of a headline with a second face, a script word or a plate takes the set's capitals in one face, with no such contrast, before
 * it falls back to the family's own type: the smallest strip reads as the same design wherever plain capitals fit.
 */
class StripPlainCapitalsTest {
    private val brand = exampleBrands.first()
    private val mobile = builtInFormats().first { it.id == "mobile-banner" }

    private fun templateOf(face: AccentFace): List<Pair<String, Template>> = referenceDirections.map { reference ->
        val answer = reference.answer
        val direction = answer.direction.copy(type = answer.direction.type.copy(accent = AccentTarget.LAST_WORD, accentFace = face))
        val plan = mendPlan(expandDirection(direction, DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL)).plan).plan

        reference.file to assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "plain-${reference.file}")).value
    }

    private val headlines = listOf("Own the climb", "Skin simplified", "Good mornings start", "Brighter days ahead", "Start the day now")

    private class Built(val note: String?, val headline: Layer.Text)

    private fun build(template: Template, text: String): Built? {
        val content = brand.content(brand.products[0], "en").copy(headline = text)
        val document = (buildDocument(template, mobile, content, brand.tokens, exampleFonts) as? BuildResult.Built)?.document ?: return null
        val headline = document.layers.filterIsInstance<Layer.Text>().firstOrNull { it.slot == "headline" } ?: return null

        return Built(document.origin?.stripNote, headline)
    }

    private fun plainBuilds(face: AccentFace) = templateOf(face).flatMap { (_, template) -> headlines.mapNotNull { build(template, it) } }.filter { it.note == STRIP_PLAIN_NOTE }

    @Test
    fun `a headline with a script word, which the strip cannot set in the set's case, is set in capitals in one face`() {
        val plain = plainBuilds(AccentFace.SCRIPT)

        assertTrue(plain.isNotEmpty(), "positive control: some strip drops the script word for plain capitals")

        for (built in plain) {
            assertNull(built.headline.accent?.font, "no second face")
            assertNull(built.headline.accent?.plate, "no plate")
            assertTrue(built.headline.transform != TextTransform.NONE || built.headline.text == built.headline.text.uppercase(), "the set's case is kept")
        }
    }

    @Test
    fun `a headline whose accent is on a plate is set in plain capitals when the plate does not fit the strip`() {
        val all = templateOf(AccentFace.SAME).flatMap { (_, template) -> headlines.mapNotNull { build(template, it) } }

        assertTrue(all.any { it.headline.accent?.plate != null }, "positive control: some 320x50 strip carries a plate")
        for (built in all.filter { it.note == STRIP_PLAIN_NOTE }) assertNull(built.headline.accent?.plate, "no plate in the plain try")
        assertTrue(all.none { it.note == STRIP_FAMILY_NOTE && it.headline.accent?.plate != null }, "the family's type has no plate")
    }
}
