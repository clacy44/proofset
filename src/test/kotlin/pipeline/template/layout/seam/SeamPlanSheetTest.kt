package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.validateDocument
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.ExampleBrand
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.wideRow
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLayouts
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.Seam
import io.github.clacy44.creative.pipeline.template.plan.model.SeamBulge
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** The sizes the sheets are drawn at: the square, the portrait, the landscape and one wide size. */
private val planSheetFormats = listOf("social-square", "social-portrait", "social-landscape", "billboard")

/** Where the pictures are written (the tests run from the repository root). */
private val planSheetFolder = File("build/seam-plan-sheets")

/**
 * A seam in a plan, drawn: the example plan with a diagonal seam and one band rider, and with an arc seam and one band
 * rider, on every shape it writes (the wide too), compiled by the plan compiler (PlanSeam.kt) and built by the layout
 * engine and rendered by the product's own renderer, to files for a person to look at. Written as
 * build/seam-plan-sheets/seam-plan-&lt;diagonal or arc&gt;-&lt;format id&gt;.png.
 */
class SeamPlanSheetTest {
    private val brand: ExampleBrand = migasol
    private val band = Rider(RiderKind.BAND, RiderSide.PHOTO, Role.ACCENT)

    /**
     * The example plan with [seam] and a band on each shape, a wide layout of its own (the wide row of the written banners), and none of its
     * panels over the picture, so that the seam is the only device on the picture's edge.
     */
    private fun planWith(seam: Seam): LayoutPlan {
        fun seamed(layout: ShapeLayout) = layout.copy(
            panels = layout.panels.filter { !it.overPicture },
            seam = seam,
            riders = listOf(band)
        )

        val l = basePlan.layouts
        val layouts = PlanLayouts(
            skyscraper = seamed(l.skyscraper),
            tall = seamed(l.tall),
            portrait = seamed(l.portrait),
            square = seamed(l.square),
            landscape = seamed(l.landscape),
            wide = seamed(wideRow(4))
        )

        return basePlan.copy(layouts = layouts)
    }

    @Test
    fun `a plan with a diagonal seam and a band, and one with an arc seam and a band, are drawn at four sizes to build seam-plan-sheets`() {
        planSheetFolder.mkdirs()
        val seams = mapOf("diagonal" to Seam(SeamShape.DIAGONAL, lean = 24), "arc" to Seam(SeamShape.ARC, bulge = SeamBulge.IN))

        for ((word, seam) in seams) {
            val plan = planWith(seam)
            assertEquals(emptyList(), checkPlan(plan), word)

            val template = compiled(plan)

            for (id in planSheetFormats) {
                val format = builtInFormats().single { it.id == id }
                val content = brand.content(brand.products.first(), "en")
                val built = assertIs<BuildResult.Built>(buildDocument(template, format, content, brand.tokens, exampleFonts), "$word $id")
                assertEquals(emptyList(), validateDocument(built.document), "$word $id")

                val slots = built.document.layers.mapNotNull { it.slot }.filter { drawnBySeam(it) }
                assertTrue("rider-1-band" in slots, "$word $id: $slots")
                assertEquals(1, slots.count { it.startsWith("seam-wedge-") }, "$word $id: $slots")

                val image = renderDocument(built.document, brand.context("en"), 1.0).image
                val file = File(planSheetFolder, "seam-plan-$word-$id.png")
                assertTrue(ImageIO.write(image, "png", file), "$word $id written")
                assertTrue(file.length() > 5_000, "$word $id is a picture")
            }
        }
    }
}
