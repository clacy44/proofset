package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.template.plan.direct.codec.encodeDirected
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.cellProblems
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.contrastOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.groundClassOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.positionOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.riderFamiliesOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.skeletonOf
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The two worked directions a candidate is shown: never one in its own style, the furthest from its cell, the same every time. */
class DirectionExamplesTest {
    private val light = setOf(Role.SURFACE)

    private val tieOrder = listOf("ref-2-navy", "ref-3-flash", "ref-4-curve", "ref-5-red")

    private fun reference(file: String) = referenceDirections.single { it.file == file }

    private fun cellOf(direction: ArtDirection) = DirectionCell(
        skeleton = skeletonOf(direction),
        riders = riderFamiliesOf(direction),
        ground = groundClassOf(direction, light),
        position = positionOf(direction),
        contrast = contrastOf(direction)
    )

    private val cells: List<DirectionCell> = tieOrder.map { cellOf(reference(it).answer.direction) } + goldenCell + DirectionCell()

    @Test
    fun `a candidate is shown two directions and never one in its own style`() {
        for (style in Style.entries + null)
            for (cell in cells) {
                val shown = examplesFor(cell, style, light)

                assertEquals(2, shown.size, "$style")
                assertTrue(shown.none { it.style == style }, "$style")
                assertEquals(2, shown.map { it.style }.distinct().size)
            }
    }

    @Test
    fun `the two are the ones that differ from the cell on the most axes it assigns, ties in the order of the references`() {
        for (style in Style.entries + null)
            for (cell in cells) {
                val expected = tieOrder
                    .map { reference(it) }
                    .filter { it.style != style }
                    .sortedByDescending { cellProblems(it.answer.direction, cell, light).size }
                    .take(2)
                    .map { it.style }

                assertEquals(expected, examplesFor(cell, style, light).map { it.style }, "$style $cell")
            }
    }

    @Test
    fun `a cell that assigns nothing breaks every tie by the order navy, flash, curve, red`() {
        assertEquals(listOf(Style.PHOTO_LED, Style.BOLD), examplesFor(DirectionCell(), null, light).map { it.style })
        assertEquals(listOf(Style.BOLD, Style.ORGANIC), examplesFor(DirectionCell(), Style.PHOTO_LED, light).map { it.style })
    }

    @Test
    fun `a candidate is shown the same directions every time`() {
        for (cell in cells) {
            val first = examplesFor(cell, Style.MINIMAL, light)
            val second = examplesFor(cell, Style.MINIMAL, light)

            assertEquals(first.map { it.style to it.density }, second.map { it.style to it.density })
            assertEquals(first.map { encodeDirected(it.answer) }, second.map { encodeDirected(it.answer) })
        }
    }

    @Test
    fun `each is headed by the style and density of its reference and written as the model writes it, with no style, density or system`() {
        val shown = Style.entries.flatMap { examplesFor(goldenCell, it, light) }

        assertEquals(Style.entries.size * 2, shown.size)

        for (worked in shown) {
            val file = referenceDirections.single { it.style == worked.style }
            val written = encodeDirected(worked.answer)

            assertEquals(file.density, worked.density)
            assertEquals(file.answer.name, worked.answer.name)
            assertEquals(file.answer.direction.copy(style = null, density = null, system = null), worked.answer.direction)
            assertFalse("\"system\"" in written || "\"style\"" in written || "\"density\"" in written, written)
        }
    }
}
