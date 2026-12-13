package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.stripRow
import io.github.clacy44.creative.pipeline.template.plan.compiler.wideRow
import io.github.clacy44.creative.pipeline.template.plan.compiler.withBanners
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The wide and strip a plan writes are held to their bounds and their minimum areas, in the sentences of the five shapes. */
class WrittenBannerRulesTest {
    private fun ShapeLayout.textAt(area: Area) = copy(text = text.copy(area = area))

    private fun under(shape: String, minimum: Cells) = "$shape text area: it is ${minimum.cols - 1} wide and ${minimum.rows} high; use at least ${minimum.cols} wide and ${minimum.rows} high"

    private fun plan(wide: ShapeLayout?, strip: ShapeLayout?): LayoutPlan = basePlan.withBanners(wide, strip)

    @Test
    fun `a plan that writes no banner is checked as it was, and a plan that writes both rows passes`() {
        assertEquals(emptyList(), checkPlan(basePlan))
        assertEquals(emptyList(), checkPlan(plan(wideRow(4), stripRow(2))))
    }

    @Test
    fun `a wide text area under the minimum is refused with the sentence, and one at the minimum passes`() {
        val minimum = checkNotNull(minimumTextArea[AspectClass.WIDE])
        val tooNarrow = plan(wideRow(4).textAt(Area(1, 0, minimum.cols - 1, minimum.rows)), null)
        assertEquals(listOf(under("wide", minimum)), checkPlan(tooNarrow))
        assertEquals(emptyList(), checkPlan(plan(wideRow(4).textAt(Area(1, 0, minimum.cols, minimum.rows)), null)))
        val short = plan(wideRow(4).textAt(Area(1, 0, minimum.cols, minimum.rows - 1)), null)
        assertEquals(1, checkPlan(short).size)
    }

    @Test
    fun `a strip text area under the minimum and a strip button under four columns are refused, and the minimum passes`() {
        val minimum = checkNotNull(minimumTextArea[AspectClass.STRIP])
        val tooNarrow = plan(null, stripRow(2).textAt(Area(2, 0, minimum.cols - 1, minimum.rows)))
        assertEquals(listOf(under("strip", minimum)), checkPlan(tooNarrow))
        assertEquals(emptyList(), checkPlan(plan(null, stripRow(2).textAt(Area(2, 0, minimum.cols, minimum.rows)))))

        val narrow = stripRow(2).let { it.copy(button = it.button.copy(area = Area(6, 1, 3, 10))) }
        assertEquals(
            listOf("strip button area: it is 3 wide and 10 high; use at least 4 wide and 1 high"),
            checkPlan(plan(null, narrow))
        )
    }

    @Test
    fun `a written banner is held to the bounds of every area, and the five shapes are not asked about the banner's minimum`() {
        val outside = plan(wideRow(4).textAt(Area(11, 0, 3, 10)), null)
        val problems = checkPlan(outside)
        assertTrue(problems.isNotEmpty() && problems.all { it.startsWith("wide ") }, problems.toString())

        val stripOutside = checkPlan(plan(null, stripRow(2).textAt(Area(2, 0, 4, 13))))
        assertTrue(stripOutside.isNotEmpty() && stripOutside.all { it.startsWith("strip ") }, stripOutside.toString())
    }
}
