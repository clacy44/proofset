package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.StoryCrop
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import org.junit.jupiter.api.Tag

/**
 * The relay of the story's window for a pack the window cuts leaves a story the law of the story's rows placed alone (TallStoryFit.kt): a story
 * at the foot, or with a crop of its own, was measured by the law without the band and with that crop, which this fit does not know.
 */
@Tag("slow")
class TallStoryFitTest {
    private val brand = exampleBrands.first()
    private val formats = builtInFormats()
    private val content = brand.content(brand.products.first(), "en")

    private fun relaid(accepted: AcceptedPlan, pictures: List<LabeledFacts>) = relaidStory(accepted, formats, content, brand.tokens, exampleFonts, pictures)

    private fun AcceptedPlan.with(atFoot: Boolean, crop: StoryCrop?, rows: Int? = plan.storyRows): AcceptedPlan {
        val changed = plan.copy(storyRows = rows, storyAtFoot = atFoot, storyCrop = crop)

        return AcceptedPlan(changed, assertIs<PlanResult.Ok<Template>>(compilePlan(changed, template.id)).value)
    }

    @Test
    fun `a story laid at the foot or with a crop of its own is not relaid, and the same plan without them is`() {
        val names = listOf("strideon-1", "strideon-2", "strideon-3")
        val sets = listOf(strideon, flatStrideon, veilLab)
        val found = sets.flatMap { pictures ->
            names.map { name ->
                val plain = wordedAnswer(name, pictures, "tall-story-$name", formats, content, brand.tokens).with(atFoot = false, crop = null, rows = null)

                Triple(name, pictures, plain)
            }
        }.firstOrNull { (_, pictures, plain) -> relaid(plain, pictures) != null }

        val (name, pictures, plain) = assertNotNull(found, "positive control: some recorded answer's story is relaid when it carries no field of the law's")

        assertNotNull(relaid(plain, pictures), "control: $name is relaid")
        assertNull(relaid(plain.with(atFoot = true, crop = null), pictures), "a story at the foot is not relaid")
        assertNull(relaid(plain.with(atFoot = false, crop = StoryCrop(PictureFocus.BOTTOM, 120)), pictures), "a story with a crop of its own is not relaid")
    }
}
