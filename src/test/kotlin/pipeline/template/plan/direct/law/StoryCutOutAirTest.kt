package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.safeAreaOf
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.plateEdgeFloor
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.fit.cutoutPictures
import io.github.clacy44.creative.pipeline.template.plan.fit.fitLawWords
import io.github.clacy44.creative.pipeline.template.plan.fit.lawWordsMeter
import io.github.clacy44.creative.pipeline.template.plan.mend.mendPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PICTURE_MIN_MARGIN
import io.github.clacy44.creative.pipeline.template.splitExamples
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * A cut-out in a directed story stands in the rows from the head band's line plus the air (the floor the logo's plate keeps from a band) to the window's foot less the picture rules' margin, and keeps the same air
 * from the foot band's line: for the four references with the cut-out product, at the campaign's copy.
 */
@Tag("slow")
class StoryCutOutAirTest {
    private val story = builtInFormats().first { it.safeArea != null }
    private val brand = exampleBrands.first()
    private val content = splitExamples.first().content("en")
    private val air = plateEdgeFloor(min(story.width, story.height).toDouble())

    private class Placed(val file: String, val atFoot: Boolean, val product: Layer.Image, val window: Layer.Image)

    private fun familyOf(file: String): PlanType = when (file) {
        "ref-4-curve" -> PlanType.ORBIT
        "ref-2-navy" -> PlanType.FULLBLEED
        else -> PlanType.DIAGONAL
    }

    private val placed: List<Placed> by lazy {
        val formats = builtInFormats()

        referenceDirections.map { reference ->
            val answer = reference.answer
            val expanded = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, familyOf(reference.file))).plan
            val corrected = mendPlan(expanded).plan
            val first = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected, "air-" + reference.file), reference.file).value
            val meter = lawWordsMeter(formats, exampleLocales.associateWith { content }, brand.tokens, exampleFonts, cutoutPictures(content))
            val fit = fitLawWords(AcceptedPlan(corrected, first), meter)
            val built = assertIs<BuildResult.Built>(buildDocument(fit.accepted.template, story, content, brand.tokens, exampleFonts), reference.file)
            val images = built.document.layers.filterIsInstance<Layer.Image>()

            Placed(reference.file, fit.accepted.plan.storyAtFoot, images.first { it.slot == "product" }, images.first { it.slot == "backdrop" })
        }
    }

    @Test
    fun `a cut-out in the story keeps the air from the head band's line, and its foot stays above the window's foot less the picture rules' margin and above the foot band's line less the air`() {
        val head = checkNotNull(story.safeArea).top
        val foot = story.height - checkNotNull(story.safeArea).bottom
        // Where the rows leave the product less than its least share of the window (a window of the story at the foot that the plate and the wedge narrow, or one of four rows) the story keeps the product where it
        // stood before, partly in the rows the apps cover: that fallback is not this rule's, and is told apart by its foot standing on the band's line or its top above the head band.
        val stands = placed.filter { laid -> layerBox(laid.product).let { it.y >= head - 0.5 && it.y + it.height < foot - 0.5 } }
        val faults = stands.flatMap { laid ->
            val product = layerBox(laid.product)
            val window = layerBox(laid.window)
            val bottom = product.y + product.height

            listOfNotNull(
                "${laid.file}: the product's top is at ${product.y}, under ${head + air}".takeIf { product.y < head + air - 0.5 },
                "${laid.file}: the product's foot is at ${bottom}, past the window's foot less the margin ${window.y + window.height - PICTURE_MIN_MARGIN * window.height}".takeIf { bottom > window.y + window.height - PICTURE_MIN_MARGIN * window.height + 0.5 },
                "${laid.file}: the product's foot is at ${bottom}, past ${foot - air}".takeIf { bottom > foot - air + 0.5 }
            )
        }

        assertTrue(placed.size == referenceDirections.size, "positive control: every reference is built")
        assertTrue(stands.size >= 2, "positive control: some stories stand their product in the rows: ${stands.map { it.file }}")
        assertEquals(emptyList(), faults)
    }

    @Test
    fun `a cut-out in a story laid at the foot stands above the foot band with the air`() {
        val foot = story.height - checkNotNull(story.safeArea).bottom
        val atFoot = placed.filter { it.atFoot && layerBox(it.product).let { box -> box.y + box.height < foot - 0.5 } }

        assertTrue(atFoot.isNotEmpty(), "positive control: some reference's story is at the foot with its product in the rows: ${placed.map { it.file + " " + it.atFoot }}")
        assertEquals(emptyList(), atFoot.filter { layerBox(it.product).let { box -> box.y + box.height > foot - air + 0.5 } }.map { it.file })
    }
}
