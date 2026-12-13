package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import java.awt.geom.Rectangle2D
import java.awt.geom.Area
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.CreativeContent
import io.github.clacy44.creative.pipeline.template.SplitExample
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.seam.PictureSet
import io.github.clacy44.creative.pipeline.template.layout.seam.allFrames
import io.github.clacy44.creative.pipeline.template.layout.seam.builtDocument
import io.github.clacy44.creative.pipeline.template.layout.seam.cellContent
import io.github.clacy44.creative.pipeline.template.layout.seam.isRiderPart
import io.github.clacy44.creative.pipeline.template.layout.seam.riderOf
import io.github.clacy44.creative.pipeline.template.layout.seam.seamLayers
import io.github.clacy44.creative.pipeline.template.layout.seam.seamOf
import io.github.clacy44.creative.pipeline.template.layout.seam.seamTemplate
import io.github.clacy44.creative.pipeline.template.layout.seam.subjectBox
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMarkSlot
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_PANELS
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import io.github.clacy44.creative.pipeline.template.splitExamples
import io.github.clacy44.creative.pipeline.template.templateProblems
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Marks over the photograph: they are kept across the photograph, and the layout builder takes out each one that meets
 * the Product, or the located subject of a single photograph, so that a mark is never over the product and never a reason
 * for a layout to fail. The dots and swath parts of a seam's riders are taken out the same way.
 */
class MarkProductClearTest {
    private val marks = listOf(PanelShape.DOTS, PanelShape.HATCH, PanelShape.RAYS)

    /** The example plan with dots, a hatch and rays over the whole picture of every shape, drawn after the picture. */
    private val plan: LayoutPlan by lazy {
        planShapes.fold(basePlan) { acc, shape ->
            acc.withShape(shape) { layout ->
                val picture = checkNotNull(layout.picture).area
                val own = marks.map { Panel(it, picture, Role.ACCENT, 100, true) }

                layout.copy(panels = layout.panels.filter { !it.shape.isMark }.take(MAX_PANELS - own.size) + own)
            }
        }
    }

    /** The same plan without a mark. */
    private val bare: LayoutPlan by lazy {
        planShapes.fold(plan) { acc, shape ->
            acc.withShape(shape) { layout -> layout.copy(panels = layout.panels.filter { !it.shape.isMark }) }
        }
    }

    private fun built(template: Template, format: Format, content: CreativeContent): CreativeDocument =
        builtDocument(template, format, content, "${format.id}")

    private fun built(template: Template, example: SplitExample, format: Format): CreativeDocument = assertIs<BuildResult.Built>(
        buildDocument(template, format, example.content("en"), example.brand.tokens, exampleFonts),
        "${example.brand.id} ${example.product.id} ${format.id}"
    ).document

    private fun boxOf(layer: Layer) = Box(layer.x, layer.y, layer.width, layer.height)

    private fun productOf(document: CreativeDocument): Layer.Image =
        document.layers.filterIsInstance<Layer.Image>().first { it.slot == "product" }

    private fun marksOf(document: CreativeDocument): List<Layer.Shape> =
        document.layers.filterIsInstance<Layer.Shape>().filter { isMarkSlot(it.slot) }

    @Test
    fun `the plan with marks over the photograph is accepted by the rules and the template check`() {
        assertEquals(emptyList(), checkPlan(plan))
        assertEquals(emptyList(), templateProblems(compiled(plan)))
    }

    @Test
    fun `marks lie on the photograph, and none that is drawn over the Product meets it grown by the edge band, at any size`() {
        val template = compiled(plan)
        var onPhotograph = 0
        var taken = 0

        for (example in splitExamples)
            for (format in builtInFormats()) {
                val document = built(template, example, format)
                val product = boxOf(productOf(document))
                val backdrop = boxOf(document.layers.filterIsInstance<Layer.Image>().first { it.slot == "backdrop" })
                val band = PRODUCT_EDGE_BAND * format.width
                val kept = marksOf(document)

                for (mark in kept) {
                    assertTrue(
                        !turned(boxOf(mark), mark.rotation).overlaps(product, band),
                        "${example.product.id} ${format.id}: ${mark.slot} meets the product"
                    )

                    if (boxOf(mark).overlaps(backdrop))
                        onPhotograph++
                }

                taken += template.layouts.getValue(layoutClassOf(template, format)).shapes.count { isMarkSlot(it.slot) } - kept.size
            }

        println("MEASURED $onPhotograph marks kept on the photograph and $taken taken out for meeting the product")
        assertTrue(onPhotograph > 0, "positive control: marks are kept on the photograph: $onPhotograph")
        assertTrue(taken > 0, "positive control: some mark met the product and was taken out: $taken")
    }

    @Test
    fun `the marks do not move the product, which lies where it lies in the same plan without marks`() {
        val withMarks = compiled(plan)
        val without = compiled(bare)

        for (example in splitExamples)
            for (format in builtInFormats()) {
                val label = "${example.brand.id} ${example.product.id} ${format.id}"
                assertEquals(
                    boxOf(productOf(built(without, example, format))),
                    boxOf(productOf(built(withMarks, example, format))),
                    label
                )
            }
    }

    @Test
    fun `a creative with one photograph and no located subject has no product to keep clear, so it keeps every mark the template holds`() {
        val template = compiled(plan)
        var checked = 0

        for (brand in exampleBrands)
            for (format in builtInFormats()) {
                val result = buildDocument(template, format, brand.content(brand.products.first(), "en"), brand.tokens, exampleFonts)
                val document = assertIs<BuildResult.Built>(result, "${brand.id} ${format.id}").document
                val held = template.layouts.getValue(layoutClassOf(template, format)).shapes.count { isMarkSlot(it.slot) }
                assertEquals(held, marksOf(document).size, "${brand.id} ${format.id}")
                checked += held
            }

        assertTrue(checked > 0, "positive control: there were marks to keep: $checked")
    }

    /** The box of the product of [document], where the Product layer or the located subject of the hero is drawn. */
    private fun productBoxOf(document: CreativeDocument, set: PictureSet): Box {
        val images = document.layers.filterIsInstance<Layer.Image>()

        if (set == PictureSet.CUTOUT)
            return boxOf(images.first { it.slot == "product" })

        val hero = images.first { it.slot == "hero" }

        return subjectBox(checkNotNull(cellContent(set).heroSubject), boxOf(hero), hero.crop)
    }

    @Test
    fun `on a single photograph a mark over the located subject is taken out and one elsewhere stays`() {
        val template = compiled(plan)
        var kept = 0
        var taken = 0

        for (format in builtInFormats()) {
            val located = built(template, format, cellContent(PictureSet.PHOTO))
            val unlocated = built(template, format, cellContent(PictureSet.PHOTO, located = false))
            val subject = productBoxOf(located, PictureSet.PHOTO)
            val band = PRODUCT_EDGE_BAND * format.width

            for (mark in marksOf(located))
                assertTrue(!turned(boxOf(mark), mark.rotation).overlaps(subject, band), "${format.id}: ${mark.slot} meets the subject")

            kept += marksOf(located).size
            taken += marksOf(unlocated).size - marksOf(located).size
        }

        println("MEASURED $kept marks kept on a single photograph and $taken taken out for meeting its located subject")
        assertTrue(kept > 0, "positive control: marks stay where the subject is clear: $kept")
        assertTrue(taken > 0, "positive control: some mark met the subject and was taken out: $taken")
    }

    @Test
    fun `dots and swath parts of a rider drawn over the product are taken out, over a located subject, and a part beneath a cut-out's product may meet it`() {
        val riders = listOf(riderOf(1, RiderShape.DOTS, RiderPlace.PHOTO), riderOf(2, RiderShape.SWATH, RiderPlace.ACROSS))
        val template = seamTemplate(seamOf(SeamKind.DIAGONAL, lean = 24.0, riders = riders), circleButton = false)
        var taken = 0
        var beneath = 0

        for (set in PictureSet.entries)
            for ((format, frame) in allFrames) {
                val document = built(template, format, cellContent(set))
                val layout = template.layouts.getValue(layoutClassOf(template, format))
                val drawn = seamLayers(layout.seam, layout.hero, frame).count { isRiderPart(it.slot) }
                val kept = document.layers.filterIsInstance<Layer.Shape>().filter { isRiderPart(it.slot) }
                val product = productBoxOf(document, set)
                val band = PRODUCT_EDGE_BAND * minOf(format.width, format.height)
                // In a cut-out the seam's parts lie beneath the Product layer, which stands over them: only a part drawn above it may not meet it.
                val productAt = document.layers.indexOfFirst { it is Layer.Image && it.slot == "product" }

                for (part in kept) {
                    val meets = meetsOutline(part, product, band)
                    val under = productAt >= 0 && document.layers.indexOf(part) < productAt

                    assertTrue(under || !meets, "${set.word} ${format.id} ${part.slot} meets it")

                    if (under && meets)
                        beneath++
                }

                if (productAt < 0)
                    taken += drawn - kept.size
            }

        assertTrue(taken > 0, "positive control: some part met the located subject and was taken out: $taken")
        assertTrue(beneath > 0, "positive control: a part beneath a cut-out's product meets it and stays: $beneath")
    }

    @Test
    fun `rider dots are not an obstacle for the product, which lies where it does without them`() {
        val dots = seamOf(SeamKind.DIAGONAL, lean = 24.0, riders = listOf(riderOf(1, RiderShape.DOTS, RiderPlace.PHOTO)))
        val withDots = seamTemplate(dots, circleButton = false)
        val without = seamTemplate(dots.copy(riders = emptyList()), circleButton = false)

        for (format in builtInFormats()) {
            val label = "${format.id}"
            assertEquals(
                boxOf(productOf(built(without, format, cellContent(PictureSet.CUTOUT)))),
                boxOf(productOf(built(withDots, format, cellContent(PictureSet.CUTOUT)))),
                label
            )
        }
    }

    /** Whether the outline of [part], as it is drawn, shares any area with [box] grown by [margin]: a part of a rider is measured by its outline, not its box. */
    private fun meetsOutline(part: Layer.Shape, box: Box, margin: Double): Boolean {
        val outline = Area(shapePath(part.shape, boxOf(part), part.cornerRadius, part.points))

        outline.intersect(Area(Rectangle2D.Double(box.x - margin, box.y - margin, box.width + 2 * margin, box.height + 2 * margin)))

        return !outline.isEmpty
    }
}
