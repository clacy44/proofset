package io.github.clacy44.creative.pipeline.template.plan.compiler.decor

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.codec.encodePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.RING_WIDTH
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.encodeTemplate
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.MarkFrame
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.MarkPart
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.bannerMarkShapes
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.partsOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.planText
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.nominalAspect
import io.github.clacy44.creative.pipeline.template.plan.rules.ANGLE_CHOICES
import io.github.clacy44.creative.pipeline.template.plan.rules.DIAGONAL_DEGREES
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.tan
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The angle as a plan field: a plan names one of [ANGLE_CHOICES] for every slanted edge of a band, a corner or an
 * outline of one, and for a brush, and a plan that names none is drawn at [DIAGONAL_DEGREES] exactly as before.
 */
class AngleFieldTest {
    private val band = Panel(PanelShape.BAND_UP, Area(6, 0, 6, 8), Role.ACCENT, 100, true)

    private fun tanOf(degrees: Int) = tan(Math.toRadians(degrees.toDouble()))

    /** The angle, in degrees above the horizontal, of the long axis of the stroke [part], in cell heights. */
    private fun leanOf(part: MarkPart): Double {
        val points = part.points.map { it.x * part.reach.w to it.y * part.reach.h }
        val mx = points.map { it.first }.average()
        val my = points.map { it.second }.average()
        val sxx = points.sumOf { (it.first - mx) * (it.first - mx) }
        val syy = points.sumOf { (it.second - my) * (it.second - my) }
        val sxy = points.sumOf { (it.first - mx) * (it.second - my) }

        return -Math.toDegrees(0.5 * atan2(2 * sxy, sxx - syy))
    }

    @Test
    fun `the rows a band needs are worked out from the plan's angle, and are the standing ones at the default`() {
        for (shape in planShapes)
            for (cols in listOf(4, 6, 8, 10, 12)) {
                for (angle in ANGLE_CHOICES) {
                    val expected = ceil(cols * nominalAspect(shape) * tanOf(angle) / 0.7 - 1e-9).toInt()
                    assertEquals(expected, bandRows(cols, shape, angle), "$shape $cols columns at $angle")
                }

                assertEquals(bandRows(cols, shape, DIAGONAL_DEGREES), bandRows(cols, shape), "$shape $cols at the default")
            }

        // The square, twelve columns wide: the rows of 12, 18 and 36 degrees.
        assertEquals(listOf(4, 6, 13), listOf(12, 18, 36).map { bandRows(12, AspectClass.SQUARE, it) })
    }

    @Test
    fun `a band that is too flat for a steep angle is refused at it and not at a shallow one, with the rows it needs`() {
        val flat = Panel(PanelShape.BAND_UP, Area(0, 0, 12, 6), Role.ACCENT, 100, true)
        assertEquals(null, bandProblem(AspectClass.SQUARE, 1, flat))
        assertEquals(null, bandProblem(AspectClass.SQUARE, 1, flat, 12))
        assertEquals("panel 1: a bandUp 12 cells wide needs at least 13 rows at the design's angle; make it at least 13 high or narrower", bandProblem(AspectClass.SQUARE, 1, flat, 36))
        val plan = basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = listOf(flat)) }
        fun band(angle: Int) = checkPlan(plan.copy(angle = angle)).filter { "a bandUp 12 cells wide" in it }
        assertEquals(emptyList(), band(18))
        assertEquals(emptyList(), band(12))
        assertEquals(listOf("square panel 1: a bandUp 12 cells wide needs at least 13 rows at the design's angle; make it at least 13 high or narrower"), band(36))
    }

    @Test
    fun `a band's slant rises at the plan's angle, and at the default when the plan names none`() {
        fun rise(angle: Int?): Double {
            val specs = if (angle == null) {
                decorShapes(1, band, AspectClass.SQUARE, basePlan.layouts.square, basePlan.type)
            } else {
                decorShapes(1, band, AspectClass.SQUARE, basePlan.layouts.square, basePlan.type, RING_WIDTH, angle)
            }

            return specs.single().points.first().y
        }
        for (angle in listOf(12, 36)) assertEquals(round4(6 * tanOf(angle) / 8), rise(angle), 0.00005, "at $angle")
        assertEquals(rise(DIAGONAL_DEGREES), rise(null))
        assertTrue(rise(12) < rise(DIAGONAL_DEGREES) && rise(DIAGONAL_DEGREES) < rise(36))
    }

    @Test
    fun `a brush leans at the plan's angle, in the plan's shapes and in a banner's`() {
        val frame = { angle: Int -> MarkFrame(Area(6, 1, 6, 6), 1.0, RING_WIDTH, angle) }
        val means = listOf(12, 18, 36).map { angle ->
            val leans = partsOf(PanelShape.BRUSH, frame(angle)).map { leanOf(it) }

            for (lean in leans)
                assertTrue(abs(lean - angle) <= 5.0, "a stroke leans $lean degrees, the plan $angle")

            leans.average()
        }
        assertTrue(means[0] < means[1] && means[1] < means[2], means.toString())

        val brush = Panel(PanelShape.BRUSH, Area(6, 1, 6, 6), Role.SECONDARY, 90, false)
        fun banner(angle: Int) = bannerMarkShapes(1, brush, AspectClass.SQUARE, RING_WIDTH, angle).map { it.points }
        assertNotEquals(banner(12), banner(36))
        assertEquals(banner(DIAGONAL_DEGREES), bannerMarkShapes(1, brush, AspectClass.SQUARE, RING_WIDTH, 18).map { it.points })
    }

    @Test
    fun `a banner's band rises at the plan's angle`() {
        fun rise(angle: Int) = bannerDecorShapes(1, band, AspectClass.SQUARE, angle).single().points.first().y
        assertEquals(round4(6 * tanOf(12) / 8), rise(12), 0.00005)
        assertEquals(round4(6 * tanOf(36) / 8), rise(36), 0.00005)
    }

    @Test
    fun `an angle of 18 is never written, any other is, and a plan without the key reads as 18`() {
        val text = planText("src/main/resources/layouts/example-plan.json")
        assertTrue("\"angle\"" !in text)
        assertEquals(DIAGONAL_DEGREES, basePlan.angle)
        assertTrue("\"angle\"" !in encodePlan(basePlan))
        assertTrue("\"angle\"" !in encodePlan(basePlan.copy(angle = 18)))

        for (angle in listOf(12, 24, 30, 36)) {
            val written = encodePlan(basePlan.copy(angle = angle))
            assertTrue("\"angle\":$angle" in written, written.takeLast(40))
            assertEquals(angle, assertIs<PlanResult.Ok<LayoutPlan>>(decodePlan(written)).value.angle)
        }
    }

    @Test
    fun `only the angles of the list are accepted`() {
        for (angle in ANGLE_CHOICES)
            assertEquals(emptyList(), checkPlan(basePlan.copy(angle = angle)).filter { it.startsWith("angle") }, "$angle")

        for (angle in listOf(0, 6, 17, 20, 37, 90, -18))
            assertEquals(
                listOf("angle: $angle is not allowed; use one of 12, 18, 24, 30, 36"),
                checkPlan(basePlan.copy(angle = angle)).filter { it.startsWith("angle") },
                "$angle"
            )
    }

    @Test
    fun `a plan at the default angle compiles to the bytes it always did, and another angle changes the slants and nothing else`() {
        val behind = band.copy(area = Area(6, 0, 6, 12), overPicture = false)
        val plan = basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = it.panels + behind) }

        for (angle in listOf(12, 18, 36))
            assertEquals(emptyList(), checkPlan(plan.copy(angle = angle)), "at $angle")

        val before = encodeTemplate(compiled(plan))
        assertEquals(before, encodeTemplate(compiled(plan.copy(angle = DIAGONAL_DEGREES))))
        val steep = encodeTemplate(compiled(plan.copy(angle = 36)))
        val shallow = encodeTemplate(compiled(plan.copy(angle = 12)))
        assertNotEquals(before, steep)
        assertNotEquals(before, shallow)
        assertNotEquals(shallow, steep)
        assertEquals(before.lines().size, steep.lines().size, "only the numbers of the slants differ")
    }
}
