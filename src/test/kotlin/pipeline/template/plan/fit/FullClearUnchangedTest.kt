package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The clearing of the full photographs changes nothing where it has nothing to clear: no located scene, no full arrangement, a pack shot. */
class FullClearUnchangedTest {
    private val brand = exampleBrands.first()
    private val content = brand.content(brand.products.first(), "en")
    private val formats = builtInFormats()
    private val answer = pepperBlackout()

    private val located = LabeledFacts("product 1", "hero/scene", PictureFacts(2048, 2048, PictureKind.SCENE, Frac(0.44, 0.26, 0.12, 0.42), null))
    private val unlocated = LabeledFacts("product 1", "hero/scene", PictureFacts(2048, 2048, PictureKind.SCENE, null, null))
    private val packShot = LabeledFacts("product 1", "hero/pack", PictureFacts(2048, 2048, PictureKind.PACK_SHOT, Frac(0.3, 0.2, 0.4, 0.6), null))

    private fun acceptedOf(arrangement: Arrangement): AcceptedPlan {
        val direction = answer.direction.copy(arrangement = arrangement)
        val plan = expandDirection(direction, DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL, PictureKind.SCENE)).plan
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "full-clear-unchanged")).value

        return AcceptedPlan(plan, template)
    }

    private fun cleared(accepted: AcceptedPlan, pictures: List<LabeledFacts>) =
        clearFullPhotographs(accepted, formats, content, brand.tokens, exampleFonts, pictures)

    @Test
    fun `a plan with no picture, or no located scene, comes back as it was with no mends`() {
        val accepted = acceptedOf(Arrangement.FULL)

        for (pictures in listOf(emptyList(), listOf(unlocated))) {
            val result = cleared(accepted, pictures)

            assertSame(accepted, result.accepted)
            assertEquals(emptyList(), result.mends)
            assertEquals(emptyList(), result.shapes)
        }
    }

    @Test
    fun `a campaign with a pack shot among its pictures, and a direction that is not a full photograph, come back as they were`() {
        val full = acceptedOf(Arrangement.FULL)
        val split = acceptedOf(Arrangement.SPLIT)

        assertEquals(emptyList(), cleared(full, listOf(packShot, located)).mends)
        assertEquals(emptyList(), cleared(split, listOf(located)).mends)
        assertSame(split, cleared(split, listOf(located)).accepted)
    }

    @Test
    fun `positive control, the same full plan with a located scene is changed`() {
        val result = cleared(acceptedOf(Arrangement.FULL), listOf(located))

        assertTrue(result.mends.isNotEmpty(), "the located product at the middle of the frame is covered by the scrim, so some class is cleared")
    }
}
