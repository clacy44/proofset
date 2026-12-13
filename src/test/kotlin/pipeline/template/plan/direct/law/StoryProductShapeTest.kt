package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.CreativeContent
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
import io.github.clacy44.creative.pipeline.template.product.ProductCut
import io.github.clacy44.creative.pipeline.template.splitExamples
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * The story's rules are read with the first product's cut-out, and each product's story is then drawn with its own: where a second product's cut-out has another shape than the first's, its product
 * still stands whole between the band the apps cover at the head and the one at the foot, as the first's does, for the four references with the cut-out product.
 */
@Tag("slow")
class StoryProductShapeTest {
    private val story = builtInFormats().first { it.safeArea != null }
    private val brand = exampleBrands.first()
    private val first = splitExamples.first().content("en").copy(product = cutOf(509, 1281))

    /** The first product's story as the rules read it, and the story of a product with its own cut-out in the same template. */
    private class Reference(val file: String, val template: Template)

    private fun cutOf(width: Int, height: Int) = ProductCut("cutout/shape-$width-$height", CANVAS, CANVAS, CANVAS_MARGIN, CANVAS_MARGIN, width, height)

    private fun familyOf(file: String): PlanType = when (file) {
        "ref-4-curve" -> PlanType.ORBIT
        "ref-2-navy" -> PlanType.FULLBLEED
        else -> PlanType.DIAGONAL
    }

    private val references: List<Reference> by lazy {
        val formats = builtInFormats()

        referenceDirections.map { reference ->
            val answer = reference.answer
            val expanded = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, familyOf(reference.file))).plan
            val corrected = mendPlan(expanded).plan
            val compiled = assertIs<PlanResult.Ok<Template>>(compilePlan(corrected, "shape-" + reference.file), reference.file).value
            val meter = lawWordsMeter(formats, exampleLocales.associateWith { first }, brand.tokens, exampleFonts, cutoutPictures(first))

            Reference(reference.file, fitLawWords(AcceptedPlan(corrected, compiled), meter).accepted.template)
        }
    }

    /** The product's box in the story of [reference] drawn with [content]. */
    private fun productIn(reference: Reference, content: CreativeContent): Layer.Image {
        val built = assertIs<BuildResult.Built>(buildDocument(reference.template, story, content, brand.tokens, exampleFonts), reference.file)

        return built.document.layers.filterIsInstance<Layer.Image>().first { it.slot == "product" }
    }

    @Test
    fun `a second product of another shape than the first stands whole between the bands where the first does`() {
        val head = checkNotNull(story.safeArea).top
        val foot = story.height - checkNotNull(story.safeArea).bottom
        val whole = { box: Box -> box.y >= head - 0.5 && box.y + box.height <= foot + 0.5 }
        val standing = references.filter { whole(layerBox(productIn(it, first))) }
        val faults = standing.flatMap { reference ->
            SHAPES.mapNotNull { (width, height) ->
                val box = layerBox(productIn(reference, first.copy(product = cutOf(width, height))))

                "${reference.file}: a cut-out of ${width}x$height stands at y ${box.y} to ${box.y + box.height}, the bands end at $head and begin at $foot".takeUnless { whole(box) }
            }
        }

        assertTrue(standing.isNotEmpty(), "positive control: the first product stands whole in some reference: ${references.map { it.file }}")
        assertEquals(emptyList(), faults)
    }
}

/** The side of the canvas a cut-out is set in. */
private const val CANVAS = 1254

/** The room round a cut-out on its canvas. */
private const val CANVAS_MARGIN = 100

/** Widths and heights of cut-outs: a can, a bar standing, a box, a bottle, a flat pack (a square is not one: where a window's clear part is narrow a wide product is drawn small, and that is not this rule's). */
private val SHAPES = listOf(509 to 1281, 510 to 1045, 600 to 1000, 400 to 900, 900 to 600)
