package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.law.DirectionCampaign
import io.github.clacy44.creative.pipeline.template.plan.direct.law.expandDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPictures
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

private val recordedJson = Json { ignoreUnknownKeys = true }

/**
 * The band of a recorded design with a straight seam stays at every size once the picture rules have judged it. The words stand at the layout's own gap from the seam, which at the story,
 * the square and the widescreen is under 3 percent of the short side (31.9, 18.0 and 32.0 px against 32.4 px at the first two); a band lies flush with the seam, so it is no nearer the words than the seam is,
 * and the rules ask of it only the clearance the drawing keeps ([PICTURE_MIN_BAND_WORDS_GAP]), not the 3 percent a ghost keeps.
 */
class BandKeptTest {
    private val brand = galleryBrands.first { it.id == "strideon" }
    private val recorded = """{"name": "Crisp Trail Split","idea": "Straight split on light surface with thin seam lines, heavy caps, and a lime last word.","direction": {"arrangement": "split","photo": {"end": "start","square": "start","upright": "top","share": "regular","tone": "none"},"seam": {"shape": "straight"},"riders": [{"kind": "band","side": "ground","color": "primary","weight": "thin"},{"kind": "outline","color": "secondary","weight": "thin"}],"ground": "surface","type": {"set": "caps","align": "start","accent": "lastWord","size": "large"},"button": {"place": "column","shape": "square","icon": "arrow","color": "accent"},"logo": {"size": "regular"},"badge": {"shape": "pill","color": "primary"}}}"""

    private val expanded = recordedJson.decodeFromString<DirectedAnswer>(recorded).let {
        mendPlan(expandDirection(it.direction, DirectionCampaign(it.name, it.idea, PlanType.FULLBLEED)).plan).plan
    }

    private val written: Template = assertIs<PlanResult.Ok<Template>>(compilePlan(expanded, "band-kept")).value

    private fun bandsOf(template: Template): Map<String, Boolean> = builtInFormats().associate { format ->
        val built = buildDocument(template, format, finishContent(false), brand.tokens, exampleFonts)
        val document = assertIs<BuildResult.Built>(built, format.id).document

        format.id to document.layers.any { it is Layer.Shape && it.visible && it.slot == "rider-1-band" }
    }

    @Test
    fun `the band lies over nothing the layout holds clear of it, not the logo, its plate, the badge or the product, at any size`() {
        val brandContent = finishContent(false)
        val failures = builtInFormats().flatMap { format ->
            val document = assertIs<BuildResult.Built>(buildDocument(written, format, brandContent, brand.tokens, exampleFonts), format.id).document
            val band = document.layers.firstOrNull { it is Layer.Shape && it.visible && it.slot == "rider-1-band" } ?: return@flatMap listOf("${format.id}: no band")
            val held = document.layers.filter { it.visible && (it is Layer.Logo || it is Layer.Badge || it.slot == "logo-plate" || it.slot == "product") }

            held.filter { layerBox(band).overlaps(layerBox(it)) }.map { "${format.id}: the band meets ${it.slot ?: it::class.simpleName}" }
        }

        assertEquals(emptyList(), failures)
    }

    @Test
    fun `the picture rules keep the band at every size, so that the finished layout draws it wherever the builder does`() {
        val drawnAsWritten = bandsOf(written)
        assertTrue(drawnAsWritten.values.all { it }, "control: the builder draws the band at every size of the plan as written: $drawnAsWritten")

        val mended = assertNotNull(mendPictures(AcceptedPlan(expanded, written), builtInFormats(), finishContent(false), brand.tokens, exampleFonts, strideon.take(1)), "the pictures are mended")
        val removed = mended.mends.filter { "the band, was taken out" in it.sentence }
        assertEquals(emptyList(), removed.map { it.sentence }, "no class loses its band to the rule on the words")

        val drawn = bandsOf(mended.accepted.template)
        assertEquals(drawnAsWritten, drawn, "the finished layout draws the band at every size: $drawn")
    }
}
