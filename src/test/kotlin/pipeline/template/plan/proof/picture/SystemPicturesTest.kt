package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.ExampleProduct
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.Frac
import io.github.clacy44.creative.pipeline.template.plan.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.TypeSet
import io.github.clacy44.creative.pipeline.template.plan.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.concept.SystemSpec
import io.github.clacy44.creative.pipeline.template.plan.concept.systemSpecs
import io.github.clacy44.creative.pipeline.template.plan.concept.systemsOffered
import io.github.clacy44.creative.pipeline.template.plan.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.locatedAt
import io.github.clacy44.creative.pipeline.template.plan.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.pictureProblems
import io.github.clacy44.creative.pipeline.template.plan.rules.DesignOnFile
import io.github.clacy44.creative.pipeline.template.plan.rules.fittedFor
import io.github.clacy44.creative.pipeline.template.plan.rules.ruleSentences
import io.github.clacy44.creative.pipeline.template.plan.systemPlan
import io.github.clacy44.creative.pipeline.template.plan.systemPlanIds
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * The twin of WorkedExamplePlansTest's picture test, for the design systems: a system the model is told to keep must
 * pass the picture rules itself. Each system plan, for each example product it is offered for, fitted as the designer
 * fits a plan, has no picture problem in any size: for a product shown as a cut-out over a backdrop (the content the
 * systems are designed
 * for) every system; for one uncut photograph only the systems offered for it, those that do not need the product free ([SystemSpec.needsFreeProduct]).
 */
@Tag("slow")
class SystemPicturesTest {
    /**
     * The photograph of each example product as the studio seeds it: measured, and a scene's located where the live
     * runs located it.
     */
    private fun seededFacts(product: ExampleProduct): PictureFacts =
        measurePicture(ImageIO.read(Path.of(product.picture).toFile())).let { if (product.id == "citrus-sparkling-water") it.locatedAt(Frac(0.415, 0.32, 0.17, 0.435)) else it }

    @Test
    fun `a single uncut photograph is offered only the systems that do not need the product free, and each of those passes the picture rules with the seeded photograph of each example product, in both example brands`() {
        val offeredForOne = mutableSetOf<String>()
        for (brand in exampleBrands) for (product in brand.products) offeredForOne += systemsOffered(
            seededFacts(product).kind,
            TypeSet.entries
        ).map { it.id }
        assertEquals(
            setOf("flash-script"),
            offeredForOne,
            "the one system offered for a single photograph, as read from the plans: the others lie over the picture"
        )
        assertEquals(
            setOf("red-geometric", "tinted-field", "calm-round"),
            systemSpecs.filter { it.needsFreeProduct }.map { it.id }.toSet()
        )
        var checked = 0
        val found = mutableListOf<String>()
        val checkedSystems = mutableSetOf<String>()
        for (id in systemPlanIds) {
            val plan = checkNotNull(systemPlan(id))
            assertEquals(emptyList(), checkPlan(plan), "$id passes the plan rules")
            val design = DesignOnFile("system $id", compiled(plan, "system-$id"), plan)
            for (brand in exampleBrands) for (product in brand.products) {
                val facts = seededFacts(product)
                if (systemsOffered(facts.kind, TypeSet.entries).none { it.id == id }) continue
                for (locale in proofCampaignOf(brand).copy.keys) {
                    val pictures = listOf(LabeledFacts("product 1", "hero/${product.id}", facts))
                    val fitted = fittedFor(design, brand, pictures, locale)
                    ruleSentences(fitted, brand, pictures = pictures, locale = locale).forEach { found += "$id ${brand.id} ${product.id} $locale: $it" }
                    checked++
                    checkedSystems += id
                }
            }
        }
        assertEquals(emptyList(), found.distinct())
        assertEquals(
            offeredForOne,
            checkedSystems,
            "positive control: every system offered for a single photograph was checked against at least one product"
        )
        assertTrue(checked >= exampleBrands.sumOf { it.products.size }, "positive control: $checked checks")
    }

    /**
     * The photograph of a product the studio judges when the product is shown as a product over its backdrop, as the
     * seeded campaigns show it (DesignPicture.kt): the canvas the cut-out was cut from, kind PRODUCT, the subject the
     * place of the cut-out in it, and no ground.
     */
    private fun splitFacts(content: CreativeContent): PictureFacts {
        val cut = checkNotNull(content.product)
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

    @Test
    fun `each system plan passes the picture rules for each example product shown as a product over its backdrop, as the seeded campaigns show it, fitted as the designer fits a plan`() {
        val found = mutableListOf<String>()
        var checked = 0
        for (id in systemPlanIds) {
            val plan = checkNotNull(systemPlan(id))
            val design = DesignOnFile("system $id", compiled(plan, "system-$id"), plan)
            for (example in splitExamples) {
                val facts = splitFacts(example.content("en"))
                assertTrue(
                    systemsOffered(facts.kind, TypeSet.entries, cutOut = true).any { it.id == id },
                    "$id is offered for a product shown as a cut-out"
                )
                val pictures = listOf(LabeledFacts("product 1", "hero/${example.product.id}", facts))
                for (locale in proofCampaignOf(example.brand).copy.keys) {
                    // The content is the example's own, holding the product alone over its backdrop: the engine places
                    // the product, and the rules judge it where it is placed.
                    val content = example.content(locale)
                    val fitted = fitPlan(
                        AcceptedPlan(plan, design.template),
                        builtInFormats(),
                        content,
                        example.brand.tokens,
                        exampleFonts,
                        pictures
                    ).accepted.template
                    pictureProblems(fitted, builtInFormats(), content, example.brand.tokens, exampleFonts, pictures).forEach { found += "$id ${example.brand.id}/${example.product.id} $locale: $it" }
                    checked++
                }
            }
        }
        assertEquals(emptyList(), found.distinct())
        assertTrue(checked >= systemPlanIds.size * 2, "positive control: $checked checks")
    }
}
