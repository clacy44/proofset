package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanForm
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.fit.strideon
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroSubject
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The corners of a design's button, and of its logo's plate where the button gives them, are the design's own at every size, the strips and the smallest sizes included. */
class DesignCornersTest {
    private val brand = galleryBrands.first { it.id == "strideon" }
    private val content = brand.content(brand.productIds.first(), brand.locales.first()).copy(heroSubject = strideon.first().facts.heroSubject())

    private fun templateOf(name: String): Template {
        val stored = Files.readString(Path.of("src/test/resources/layout-live/$name.json"))
        val plan = assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(stored, PlanForm.STORED)).value

        return assertIs<PlanResult.Ok<Template>>(compilePlan(plan, name)).value
    }

    @Test
    fun `a design's button has the corners the design gives it at all 17 sizes, and a square design's plate is square with it`() {
        val faults = mutableListOf<String>()
        var sizes = 0

        for ((name, share) in listOf("live-strideon-diagonal-surge" to 0.0, "live-strideon-full-trail-poster" to 0.5)) {
            val template = templateOf(name)

            for (format in builtInFormats()) {
                val document = (buildDocumentFinished(template, format, content, brand.tokens, exampleFonts) as? BuildResult.Built)?.document ?: continue
                val button = document.layers.firstOrNull { it.slot == "cta" } as? Layer.Cta ?: continue
                sizes++

                if (kotlin.math.abs(button.cornerRadius / button.height - share) > 0.01)
                    faults += "$name ${format.id}: the button's corners are ${button.cornerRadius / button.height} of its height, the design's are $share"

                val plate = document.layers.firstOrNull { it.slot == "logo-plate" }

                if (share == 0.0 && plate is Layer.Shape && plate.cornerRadius > 0.01)
                    faults += "$name ${format.id}: the plate of a square design has a radius of ${plate.cornerRadius}"
            }
        }

        assertTrue(sizes >= 30, "positive control: $sizes sizes of the two designs are built with a button")
        assertEquals(emptyList(), faults)
    }
}
