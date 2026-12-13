package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * The fit of the words does not charge the badge to the photograph: on the recorded Strideon answer the portrait's badge, a
 * ribbon of three cells by one at the window's corner, lies over a sliver of product 2 at the smaller photographs (0.7 percent at six
 * cells, 3.5 percent at five), more than the product guard allows as against the seven the laws wrote. The ladder moves or leaves
 * out a badge that covers; the words' share is therefore decided without it, and the portrait gives the photograph the five cells at
 * which its headline reaches its size, as it did with the box of two cells by two.
 */
@Tag("slow")
class LawWordsBadgeGuardTest {
    private val brand = exampleBrands.first()
    private val formats = builtInFormats()
    private val content = brand.content(brand.products.first(), "en")

    @Test
    fun `a badge at the window's corner does not keep the portrait's photograph at the laws' seven cells`() {
        val answer = directedAnswerOf("/known-products/strideon-1.json")
        val campaign = DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL, PictureKind.SCENE)
        val corrected = mendPlan(expandDirection(answer.direction, campaign).plan).plan
        val first = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected, "badge-guard")).value
        val meter = lawWordsMeter(formats, mapOf("en" to content), brand.tokens, exampleFonts, strideon)
        val fit = fitLawWords(AcceptedPlan(corrected, first), meter)
        val line = assertNotNull(fit.lines.firstOrNull { it.shape == AspectClass.PORTRAIT })

        assertTrue(corrected.layouts.portrait.badge != null, "positive control: the portrait has a badge")
        assertEquals(7, line.given)
        assertEquals(5, line.chosen, "the portrait's photograph is the five cells at which the headline reaches its size")
        assertEquals(emptyList(), line.refused, "no share is refused for what the badge covers")
        assertTrue(checkNotNull(line.worst[line.chosen]).second >= WORDS_REACH, line.worst.toString())
        assertTrue(fit.mends.any { it.shape == AspectClass.PORTRAIT && "gives the photograph 5 cells, not 7" in it.sentence }, fit.mends.toString())
    }
}
