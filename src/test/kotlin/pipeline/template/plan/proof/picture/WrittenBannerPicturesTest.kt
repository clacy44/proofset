package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.SplitExample
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.splitExamples
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.stripRow
import io.github.clacy44.creative.pipeline.template.plan.compiler.wideRow
import io.github.clacy44.creative.pipeline.template.plan.compiler.withBanners
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * The product as the seeded campaigns show it (a cut-out over its backdrop): the canvas it was cut from, kind PRODUCT,
 * the subject the place of the cut-out in it, and no ground (as the designer judges it, DesignPicture.kt).
 */
private fun factsOf(example: SplitExample): PictureFacts {
    val cut = checkNotNull(example.content("en").product)

    return PictureFacts(
        cut.canvasWidth,
        cut.canvasHeight,
        PictureKind.PRODUCT,
        Frac(
            cut.x.toDouble() / cut.canvasWidth,
            cut.y.toDouble() / cut.canvasHeight,
            cut.width.toDouble() / cut.canvasWidth,
            cut.height.toDouble() / cut.canvasHeight
        ),
        null
    )
}

/**
 * The size check of the picture rules at the banners (check 11): it measures the wide and the strip when the plan writes
 * them and never when it does not, with the floor it has for the other shapes, by the larger of the two shares.
 */
@Tag("slow")
class WrittenBannerPicturesTest {
    private val example = splitExamples.first { it.brand === exampleBrands.first() }

    private fun measured(plan: LayoutPlan, example: SplitExample = this.example) = measurePictureRules(
        compiled(plan),
        builtInFormats(),
        example.content("en"),
        example.brand.tokens,
        exampleFonts,
        listOf(LabeledFacts("product 1", "hero/${example.product.id}", factsOf(example)))
    )

    @Test
    fun `the picture rules measure the wide and the strip of a plan that writes them, and never the family's`() {
        val written = measured(basePlan.withBanners(wideRow(4), stripRow(2))).heroes
        val sizes = builtInFormats().groupBy { aspectClassOf(it) }

        for (shape in listOf(AspectClass.WIDE, AspectClass.STRIP))
            assertEquals(sizes.getValue(shape).size, written.count { it.shape == shape }, shape.name)

        val family = measured(basePlan).heroes
        assertEquals(emptySet(), family.map { it.shape }.toSet() - planShapes.toSet(), "the family's banners are not measured")
        assertTrue(family.isNotEmpty(), "positive control: the five shapes are")

        val onlyStrip = measured(basePlan.withBanners(null, stripRow(2))).heroes.map { it.shape }.toSet()
        assertTrue(AspectClass.STRIP in onlyStrip && AspectClass.WIDE !in onlyStrip, onlyStrip.toString())
    }

    @Test
    fun `a written banner whose picture window is too small draws the product under the floor, which is found, and an unwritten one is not measured at all`() {
        val small = wideRow(4).let { it.copy(picture = checkNotNull(it.picture).copy(area = Area(9, 10, 3, 2))) }
        val template = compiled(basePlan.withBanners(small, null))
        val findings = pictureFindings(
            template,
            builtInFormats(),
            example.content("en"),
            example.brand.tokens,
            exampleFonts,
            listOf(LabeledFacts("product 1", "hero/${example.product.id}", factsOf(example)))
        )
        val sizeFindings = findings.filter { it.kind == Kind.SIZE && it.shape == AspectClass.WIDE }
        assertTrue(sizeFindings.isNotEmpty(), findings.map { it.sentence }.toString())
        assertTrue("it needs at least 28%" in sizeFindings.first().sentence, sizeFindings.first().sentence)
        assertEquals(0.28, sizeFloor(AspectClass.WIDE))
        assertEquals(0.28, sizeFloor(AspectClass.STRIP))

        val family = pictureFindings(
            compiled(basePlan),
            builtInFormats(),
            example.content("en"),
            example.brand.tokens,
            exampleFonts,
            listOf(LabeledFacts("product 1", "hero/${example.product.id}", factsOf(example)))
        )
        assertEquals(emptyList(), family.filter { it.shape == AspectClass.WIDE || it.shape == AspectClass.STRIP }.map { it.sentence })
    }

    @Test
    fun `the rows of the wide table at 3, 4 and 5 cells and of the strip table at 2 draw the product at the floor or more, in both example brands, so the strip needs no floor of its own`() {
        val lines = mutableListOf<String>()

        for (brand in exampleBrands) {
            val product = splitExamples.first { it.brand === brand }

            for ((shape, row) in listOf(AspectClass.WIDE to ::wideRow, AspectClass.STRIP to ::stripRow)) {
                val cells = if (shape == AspectClass.WIDE) listOf(3, 4, 5) else listOf(2)

                for (p in cells) {
                    val layout = row(p, null, emptyList())
                    val plan = if (shape == AspectClass.WIDE) basePlan.withBanners(layout, null) else basePlan.withBanners(null, layout)
                    val heroes = measured(plan, product).heroes.filter { it.shape == shape }
                    assertTrue(heroes.size >= 2, "${brand.id} ${shape.word} P=$p: at least two sizes build")
                    val least = heroes.minBy { it.size }
                    assertTrue(least.size >= PICTURE_MIN_SIZE, "${brand.id} ${shape.word} P=$p: ${least.size} at ${least.where} meets the floor of the other shapes")
                    val sizes = heroes.joinToString { "${it.where} ${String.format(Locale.ROOT, "%.3f", it.size)}" }
                    lines += "${brand.id} ${shape.word} P=$p: least ${String.format(Locale.ROOT, "%.3f", least.size)} at ${least.where}; $sizes"
                }
            }
        }

        Files.createDirectories(Path.of("build"))
        Files.writeString(Path.of("build/banner-picture-sizes.txt"), lines.joinToString("\n") + "\n")
    }
}
