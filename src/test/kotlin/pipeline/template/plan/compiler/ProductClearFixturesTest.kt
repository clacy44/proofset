package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.exampleLocales
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.fit.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowsOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.pictureProblems
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_COVER_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.awt.geom.Area
import java.awt.geom.Rectangle2D
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.max
import kotlin.math.min
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Two plans written to prove the product's place in the clear part of its window (ProductClear.kt), kept under
 * src/test/resources/product-clear: the tall and square shapes of Red Geometric with a ground-colored corner cutting
 * the photograph at the design angle and lean bands riding the cut (the owner's reference 5), and the tall shape of
 * Calm Round with the photograph across the top, a ground-colored oval cutting its lower edge into a curve and the
 * round button straddling the curve (reference 4). Each is built with the product alone over its backdrop, as the
 * seeded campaigns show it, for both example brands.
 */
class ProductClearFixturesTest {
    private val files = listOf("red-geometric-cut", "calm-round-curve")

    private fun accepted(name: String): AcceptedPlan {
        val result = acceptPlan(Files.readString(Path.of("src/test/resources/product-clear/$name.json")), "fixture-$name")
        return assertIs<PlanResult.Ok<AcceptedPlan>>(result, name + (if (result is PlanResult.Refused) ": " + result.problems.joinToString(" | ") else "")).value
    }

    @Test
    fun `both plans pass the plan rules`() {
        for (name in files)
            assertEquals(emptyList(), checkPlan(accepted(name).plan), name)
    }

    @Test
    fun `both plans pass the picture rules for each example product shown as a product over its backdrop, fitted as the designer fits a plan, in both languages`() {
        var checked = 0

        for (name in files) {
            val accepted = accepted(name)

            for (example in splitExamples)
                for (locale in exampleLocales) {
                    val content = example.content(locale)
                    val cut = checkNotNull(content.product)
                    val facts = PictureFacts(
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
                    val pictures = listOf(LabeledFacts("product 1", cut.asset, facts))
                    val fitted = fitPlan(accepted, builtInFormats(), content, example.brand.tokens, exampleFonts, pictures).accepted.template
                    assertEquals(
                        emptyList(),
                        pictureProblems(fitted, builtInFormats(), content, example.brand.tokens, exampleFonts, pictures),
                        "$name ${example.brand.id}/${example.product.id} $locale"
                    )
                    // Positive control: the rules read the product layer's box, so they judge where the engine puts the
                    // product.
                    val windows = heroWindowsOf(
                        fitted,
                        AspectClass.TALL,
                        builtInFormats(),
                        content,
                        example.brand.tokens,
                        exampleFonts,
                        pictures
                    )
                    assertTrue(
                        windows.isNotEmpty() && windows.all { it.product != null },
                        "$name ${example.brand.id}/${example.product.id} $locale: the rules see the product layer"
                    )
                    checked++
                }
        }

        assertEquals(files.size * splitExamples.size * exampleLocales.size, checked)
    }

    @Test
    fun `the product stands at 40 percent of the window's shorter side or more in the tall and square shapes, in both brands`() {
        val shapes = mapOf(
            "red-geometric-cut" to listOf(AspectClass.TALL, AspectClass.SQUARE),
            "calm-round-curve" to listOf(AspectClass.TALL)
        )
        var checked = 0

        for ((name, wanted) in shapes) {
            val template = accepted(name).template

            for (example in splitExamples)
                for (format in builtInFormats().filter { aspectClassOf(it) in wanted }) {
                    val built = assertIs<BuildResult.Built>(
                        buildDocument(template, format, example.content("en"), example.brand.tokens, exampleFonts),
                        "$name ${format.id}"
                    )
                    val product = built.document.layers.filterIsInstance<Layer.Image>().first { it.slot == "product" }
                    val window = built.document.layers.filterIsInstance<Layer.Image>().first { it.slot == "backdrop" }
                    val shorter = min(min(window.x + window.width, format.width.toDouble()) - max(window.x, 0.0), min(window.y + window.height, format.height.toDouble()) - max(window.y, 0.0))
                    assertTrue(max(product.width, product.height) >= 0.40 * shorter - 0.5, "$name ${format.id} ${example.brand.id}/${example.product.id}: the product is ${product.width} x ${product.height} in a window whose shorter side is $shorter")
                    assertNotNull(product.asset)
                    // The product was set in the clear part, not left where it stood: no shape drawn over the picture that
                    // hides what is under it meets it.
                    val box = Area(Rectangle2D.Double(product.x, product.y, product.width, product.height))
                    built.document.layers.filterIsInstance<Layer.Shape>().filter { it.fill != null && it.opacity >= MIN_COVER_OPACITY / 100.0 && it.slot?.startsWith("panel") == true }.forEach { panel ->
                        val outline = Area(shapePath(panel.shape, Box(panel.x, panel.y, panel.width, panel.height), panel.cornerRadius, panel.points))
                        assertTrue(Area(box).apply { intersect(outline) }.isEmpty, "$name ${format.id} ${example.brand.id}/${example.product.id}: ${panel.slot} meets the product")
                    }
                    checked++
                }
        }

        assertTrue(checked >= 20, "positive control: $checked builds")
    }
}
