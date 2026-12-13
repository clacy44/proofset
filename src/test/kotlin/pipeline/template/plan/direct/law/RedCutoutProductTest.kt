package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.fit.cutoutPictures
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawWords
import io.github.clacy44.creative.pipeline.template.plan.fit.lawWordsMeter
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.splitExamples
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

@Tag("slow")
class RedCutoutProductTest {
    /** The height, in pixels, of the product's box in the red cut-out at each built-in size, as the build before the seam went beneath it set it (a4). */
    private val heightsBefore = mapOf(
        "social-square" to 560, "social-portrait" to 444, "story" to 397, "social-landscape" to 566, "widescreen" to 974,
        "medium-rectangle" to 145, "large-rectangle" to 163, "leaderboard" to 81, "large-leaderboard" to 81, "billboard" to 225,
        "half-page" to 220, "wide-skyscraper" to 146, "skyscraper" to 169, "mobile-banner" to 45, "large-mobile-banner" to 90,
        "web-hero" to 577, "email-banner" to 180
    )

    @Test
    fun `on the red cut-out the product's box is in no size smaller than before the seam lay beneath it`() {
        val brand = exampleBrands.first()
        val content = splitExamples.first().content("en")
        val formats = builtInFormats()
        val reference = referenceDirections.first { it.file == "ref-5-red" }
        val answer = reference.answer
        val expanded = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL)).plan
        val corrected = mendPlan(expanded).plan
        val first = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected, "law-ref-5-red"), "red").value
        val meter = lawWordsMeter(formats, exampleLocales.associateWith { content }, brand.tokens, exampleFonts, cutoutPictures(content))
        val template = fitLawWords(AcceptedPlan(corrected, first), meter).accepted.template
        val heights = formats.associate { format ->
            val built = assertIs<BuildResult.Built>(buildDocument(template, format, content, brand.tokens, exampleFonts), format.id)
            val product = layerBox(built.document.layers.filterIsInstance<Layer.Image>().first { it.slot == "product" })

            format.id to product.height
        }

        assertEquals(heightsBefore.keys, heights.keys, "every built-in size is measured")

        // Every size is read before the test fails, so that one run tells all of them. The 320 by 50 banner may draw the cut-out up to a tenth smaller than it was: the air the banner keeps round the product (the product-air
        // rule) takes the rows a 50 px banner has least of; no other size is allowed any less than it was.
        val faults = heightsBefore.mapNotNull { (id, before) ->
            val least = if (id == "mobile-banner") before * 0.9 else before - 0.5

            "$id: the product is ${heights.getValue(id)} px high, it was $before".takeIf { heights.getValue(id) < least }
        }

        assertEquals(emptyList(), faults)
    }
}
