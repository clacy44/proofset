package io.github.clacy44.creative.pipeline.template.product

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowsOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowsRead
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.sizeFloor
import io.github.clacy44.creative.pipeline.template.splitExamples
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * The plan of a loud cut-out is the plain plan: the stages that fit the words and the windows read the template without the product's crossing of
 * the seam (Template.planReading), so the windows, the mends and the words are the same, and the crossing, decided last for each build, only makes
 * the product larger.
 */
@Tag("slow")
class ProductBreakoutParityTest {
    private fun productOf(run: BreakoutRun, format: Format, plain: Boolean): Box {
        val template = if (plain) run.accepted.template.planReading() else run.accepted.template

        return layerBox(run.build(format, template).layers.filterIsInstance<Layer.Image>().first { it.slot == "product" })
    }

    /** What the plan stages made, which parity says is the same with and without the crossing: the plan, the template read without it, and the mends. */
    private fun BreakoutRun.stages(): Triple<Any, Any, Any> = Triple(accepted.plan, accepted.template.copy(productBreaksOut = false), mends)

    /** The larger of the product's width and height over the artboard's, as the picture rules' size reads it. */
    private fun share(product: Box, format: Format): Double = max(product.width / format.width, product.height / format.height)

    @Test
    fun `the plan is the plain plan, and the product is in no size smaller than without the crossing`() {
        val gains = mutableListOf<Pair<String, Double>>()

        for ((file, style) in breakoutReferences) {
            val loud = breakoutRun(file, style)
            val plain = breakoutRun(file, style, plain = true)

            assertTrue(loud.accepted.template.productBreaksOut, "$file: the compiled template of the style breaks out")
            assertEquals(plain.stages(), loud.stages(), "$file: the same plan, windows, layouts, words and mends")

            gains += loud.formats.map { format ->
                val across = productOf(loud, format, plain = false)
                val usual = productOf(loud, format, plain = true)

                assertTrue(across.height >= usual.height - 0.5, "$file ${format.id}: the product is ${across.height} px high with the crossing and ${usual.height} px without")

                "$file ${format.id}" to across.height - usual.height
            }
        }

        assertTrue(gains.any { (_, gain) -> gain > 1.0 }, "positive control, the crossing makes the product larger at some size: $gains")
    }

    @Test
    fun `control, the plan-level reader given the crossing template reads another product than the plain reading`() {
        val (file, style) = breakoutReferences.first { it.first == "ref-5-red" }
        val run = breakoutRun(file, style)
        val crossing = run.accepted.template
        val content = splitExamples.first().content("en")
        val tokens = exampleBrands.first().tokens
        val shape = AspectClass.PORTRAIT
        val given = heroWindowsRead(crossing, shape, run.formats, content, tokens, exampleFonts, run.pictures)
        val plain = heroWindowsRead(crossing.planReading(), shape, run.formats, content, tokens, exampleFonts, run.pictures)
        val public = heroWindowsOf(crossing, shape, run.formats, content, tokens, exampleFonts, run.pictures)

        assertTrue(crossing.productBreaksOut && given.isNotEmpty(), "$file: the template breaks out and the portrait has a window")
        assertEquals(plain.map { it.product }, public.map { it.product }, "$file: the public reader gives the plain reading")
        assertNotEquals(plain.map { it.product }, given.map { it.product }, "$file: given the crossing, the reader finds another product box, which is what planReading protects")
        assertTrue(given.any { it.reach != null } && plain.all { it.reach == null }, "$file: the crossing reading has a reach, the plain one has none")
    }

    @Test
    fun `positive control, the portrait's product stands at 28 percent of the artboard or more with the crossing`() {
        for ((file, style) in breakoutReferences) {
            val run = breakoutRun(file, style)
            val portrait = run.formats.first { it.id == "social-portrait" }
            val shown = share(productOf(run, portrait, plain = false), portrait)
            val without = share(productOf(run, portrait, plain = true), portrait)

            assertEquals(AspectClass.PORTRAIT, aspectClassOf(portrait))
            assertTrue(shown >= 0.28, "$file: the portrait's product is ${(shown * 1000).toInt() / 10.0}% of the artboard (without the crossing ${(without * 1000).toInt() / 10.0}%), its floor is 28%")
            assertTrue(shown >= sizeFloor(AspectClass.PORTRAIT), "$file: the portrait's product is at the picture rules' floor")
        }
    }
}
