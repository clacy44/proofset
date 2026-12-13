package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import kotlin.test.Test
import kotlin.test.assertEquals

/** The outline the laws write: across the seam, at least half its length, within the places of the seam, in a color that shows. */
class OutlineLawTest {
    private fun named(length: Int = 40, at: Int = 70, color: Role = Role.SURFACE) =
        RiderDirection(RiderKind.OUTLINE, color = color, at = at, length = length)

    @Test
    fun `an outline is written across the seam, at least half as long as it, and centered within the places of the seam`() {
        assertEquals(OUTLINE_LEAST_LENGTH, outlineRider(named(length = 40), Role.SURFACE, PictureTone.MONO).length)
        assertEquals(80, outlineRider(named(length = 80), Role.SURFACE, PictureTone.MONO).length)
        assertEquals(75, outlineRider(named(at = 90), Role.SURFACE, PictureTone.MONO).at)
        assertEquals(25, outlineRider(named(at = 10), Role.SURFACE, PictureTone.MONO).at)
        assertEquals(RiderSide.ACROSS, outlineRider(named(), Role.SURFACE, PictureTone.MONO).side)
    }

    @Test
    fun `an outline in the ground's role over a photograph that keeps its colors is written in the role that contrasts with the ground`() {
        assertEquals(Role.INK, outlineRider(named(color = Role.SURFACE), Role.SURFACE, PictureTone.NONE).color)
        assertEquals(Role.SURFACE, outlineRider(named(color = Role.INK), Role.INK, PictureTone.NONE).color)
        assertEquals(Role.SURFACE, outlineRider(named(color = Role.SURFACE), Role.SURFACE, PictureTone.MONO).color, "a gray photograph shows it")
        assertEquals(Role.ACCENT, outlineRider(named(color = Role.ACCENT), Role.SURFACE, PictureTone.NONE).color)
    }
}
