package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import kotlin.test.Test
import kotlin.test.assertEquals

private fun LayoutPlan.of(shape: AspectClass): ShapeLayout = checkNotNull(layouts[shape]) { "no layout for ${shape.name}" }

/** A band of the thin weight is a rule line: the laws write it whole (its own length in the roomy classes, the whole seam in a banner), and never a shorter one. */
class ThinBandLawTest {
    @Test
    fun `the laws write a thin band at its own length in the roomy classes and along the whole seam in a banner, and never shorter`() {
        val direction = ArtDirection(riders = listOf(RiderDirection(RiderKind.BAND, RiderSide.PHOTO, Role.INK, RiderWeight.THIN, at = 50, length = 60)))
        val plan = expandDirection(direction, DirectionCampaign("Rule", "A rule.", PlanType.DIAGONAL)).plan

        for (shape in listOf(AspectClass.SQUARE, AspectClass.PORTRAIT, AspectClass.LANDSCAPE))
            assertEquals(60, plan.of(shape).riders.single { it.kind == RiderKind.BAND }.length, shape.name)

        for (shape in listOf(AspectClass.WIDE, AspectClass.STRIP))
            assertEquals(100, plan.of(shape).riders.single { it.kind == RiderKind.BAND }.length, "${shape.name}: the whole seam of a banner")
    }

    @Test
    fun `the laws write a corner mark at the direction's own length in the roomy classes, never shrunk, and say nothing of its size`() {
        val direction = ArtDirection(riders = listOf(RiderDirection(RiderKind.SWATH, RiderSide.CORNER, Role.PRIMARY, RiderWeight.REGULAR, at = 100, length = 100)))
        val expansion = expandDirection(direction, DirectionCampaign("Paint", "A mark.", PlanType.DIAGONAL))

        for (shape in listOf(AspectClass.TALL, AspectClass.PORTRAIT, AspectClass.SQUARE, AspectClass.LANDSCAPE, AspectClass.SKYSCRAPER))
            expansion.plan.of(shape).riders.filter { it.kind == RiderKind.SWATH }.forEach { assertEquals(100, it.length, shape.name) }

        assertEquals(emptyList(), expansion.notes.filter { "percent of its full size" in it.sentence && it.shape != AspectClass.WIDE && it.shape != AspectClass.STRIP })
    }
}
