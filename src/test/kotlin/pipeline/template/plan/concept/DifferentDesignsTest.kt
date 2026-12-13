package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.GroundClass
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.PhotoPosition
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.RiderFamily
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.TypeContrast
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The rule of a cast for two cells: two of the five axes, and one of skeleton, riders and ground among them. */
class DifferentDesignsTest {
    private val base = DirectionCell(
        skeleton = Skeleton.SPLIT_STRAIGHT,
        riders = setOf(RiderFamily.BANDS),
        ground = GroundClass.LIGHT,
        position = PhotoPosition(LineEnd.START, UprightSide.TOP),
        contrast = TypeContrast.WORD
    )

    @Test
    fun `a cell is not a different design from itself or from one that differs on one axis`() {
        assertFalse(differentDesigns(base, base))
        assertFalse(differentDesigns(base, base.copy(ground = GroundClass.DARK)))
        assertFalse(differentDesigns(base, base.copy(contrast = TypeContrast.FACE)))
    }

    @Test
    fun `two axes that are only the photograph position and the type contrast are the same design turned around`() {
        val twin = base.copy(position = PhotoPosition(LineEnd.END, UprightSide.TOP), contrast = TypeContrast.LINE)

        assertEquals(2, differingAxes(base, twin))
        assertFalse(differentDesigns(base, twin))
        assertFalse(differentDesigns(twin, base))
    }

    @Test
    fun `two axes with one of skeleton, riders and ground are a different design`() {
        assertTrue(differentDesigns(base, base.copy(ground = GroundClass.DARK, contrast = TypeContrast.LINE)))
        assertTrue(differentDesigns(base, base.copy(skeleton = Skeleton.SPLIT_ARC, position = PhotoPosition(LineEnd.END, UprightSide.TOP))))
        assertTrue(differentDesigns(base, base.copy(riders = setOf(RiderFamily.PAINT), contrast = TypeContrast.NONE)))
    }

    @Test
    fun `an axis that a cell does not assign counts for nothing`() {
        val inset = base.copy(skeleton = Skeleton.INSET_FRAMED, riders = null)

        assertFalse(differentDesigns(base, inset))
        assertTrue(differentDesigns(base, inset.copy(ground = GroundClass.DARK)))
        assertFalse(differentDesigns(DirectionCell(), base))
    }
}
