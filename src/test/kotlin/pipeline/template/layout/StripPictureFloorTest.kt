package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.splitExamples
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

/**
 * A strip's picture is never narrower than [STRIP_PICTURE_FLOOR] of its width: a strip whose family's own picture is narrower and whose headline keeps
 * its size at no share is drawn with the picture at the floor, and the headline gives way inside the strip's own tries.
 */
@Tag("slow")
class StripPictureFloorTest {
    private val strip = builtInFormats().first { it.width == 320 && it.height == 50 }
    private val example = splitExamples.first()

    private fun system(id: String): Template =
        assertIs<PlanResult.Ok<AcceptedPlan>>(acceptPlan(Files.readString(Path.of("src/main/resources/layouts/systems/$id.json")), "system-$id")).value.template

    /** [template] with the strip's own picture [share] of the strip's width, on the right. */
    private fun withFamilyPicture(template: Template, share: Double): Template = template.copy(
        layouts = template.layouts.mapValues { (shape, layout) ->
            val hero = layout.hero

            if (shape != AspectClass.STRIP || hero == null)
                layout
            else {
                val box = BoxSpec(x = "${(1 - share) * strip.width}px", y = "0px", w = "${share * strip.width}px", h = "${strip.height}px", anchor = hero.box.anchor)
                layout.copy(hero = hero.copy(box = box))
            }
        }
    )

    /** The Spanish headline at 320 by 50, for which no share of the picture from 15 percent up keeps the headline at 85 percent of its size, while 10 percent does. */
    private val headline = "Aquí empiezan las buenas mañanas"

    private fun pictureShare(template: Template, options: BuildOptions): Double {
        val content = example.content("es-MX").copy(headline = headline)
        val built = assertIs<BuildResult.Built>(buildDocumentWith(template, strip, content, example.brand.tokens, exampleFonts, options))

        return built.document.layers.filterIsInstance<Layer.Image>().first { it.slot == "backdrop" }.width / strip.width
    }

    @Test
    fun `a strip whose family's picture is two percent of its width is drawn with the picture at 15 percent where no share of 15 percent or more keeps the headline, and at 10 percent without the floor`() {
        val narrow = withFamilyPicture(system("tinted-field"), 0.02)
        val unasked = narrow.copy(layouts = narrow.layouts.mapValues { (_, layout) -> layout.copy(bannerPicture = null) })

        assertTrue(pictureShare(narrow, BuildOptions(yieldStrips = false)) >= STRIP_PICTURE_FLOOR - 0.001, "with the floor: ${pictureShare(narrow, BuildOptions(yieldStrips = false))}")
        assertEquals(0.10, pictureShare(narrow, BuildOptions(yieldStrips = false, floorStrips = false)), 0.001, "positive control: without the floor the strip takes the 10 percent the headline keeps")
        assertEquals(0.02, pictureShare(unasked, BuildOptions(yieldStrips = false)), 0.001, "control: a strip that asks for no larger picture keeps the family's own")
    }
}
