package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.Seam
import io.github.clacy44.creative.pipeline.template.plan.model.SeamBulge
import io.github.clacy44.creative.pipeline.template.plan.model.SeamDepth
import io.github.clacy44.creative.pipeline.template.plan.model.SeamRise
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import io.github.clacy44.creative.pipeline.template.seam.SeamBulgeKind
import io.github.clacy44.creative.pipeline.template.seam.SeamEnd
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import io.github.clacy44.creative.pipeline.template.seam.SeamSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * The plan's seam and riders as the compiler writes them for the layout builder (PlanSeam.kt): the words become the
 * template's, a rider's numbers become shares of the seam and a length of its thickness, the ground is the color the
 * words sit on, and a plan with neither writes nothing, so every stored plan keeps its template.
 */
class PlanSeamTest {
    private val square = AspectClass.SQUARE

    private fun seamOf(plan: LayoutPlan, shape: AspectClass = square): SeamSpec? = compiled(plan).layouts.getValue(shape).seam

    private fun seamSpecOf(layout: ShapeLayout): SeamSpec? = seamSpec(AspectClass.LANDSCAPE, layout)

    private fun withSquare(change: (ShapeLayout) -> ShapeLayout): LayoutPlan = basePlan.withShape(square, change)

    @Test
    fun `a plan with no seam and no rider gives no seam to any shape, and its template has no seam key`() {
        val template = compiled(basePlan)

        for (shape in AspectClass.entries)
            assertNull(template.layouts.getValue(shape).seam, shape.name)

        assertFalse("\"seam\"" in encodeTemplate(template))
    }

    @Test
    fun `a diagonal seam and a band become the template's seam, on the color the words sit on`() {
        val plan = withSquare {
            it.copy(
                seam = Seam(SeamShape.DIAGONAL, lean = 24, rise = SeamRise.END),
                riders = listOf(
                    Rider(
                        kind = RiderKind.BAND,
                        side = RiderSide.PHOTO,
                        color = Role.ACCENT,
                        weight = RiderWeight.THIN,
                        at = 30,
                        length = 60,
                        opacity = 80
                    )
                )
            )
        }

        // The words of the example's square sit on its primary panel, which is also the first panel.
        val expected = SeamSpec(
            shape = SeamKind.DIAGONAL,
            lean = 24.0,
            rise = SeamEnd.END,
            bulge = SeamBulgeKind.IN,
            depth = 0.0,
            ground = "brand:primary",
            riders = listOf(RiderSpec("rider-1", RiderShape.BAND, RiderPlace.PHOTO, 0.3, 0.6, "0.0400u", "brand:accent", 0.8)),
            discOnSeam = false
        )
        assertEquals(expected, seamOf(plan))

        for (shape in AspectClass.entries.filter { it != square })
            assertNull(seamOf(plan, shape), shape.name)
    }

    @Test
    fun `an arc takes its depth as a share of its chord, and a seam that is not an arc takes none`() {
        val depths = mapOf(SeamDepth.SHALLOW to 0.06, SeamDepth.REGULAR to 0.12, SeamDepth.DEEP to 0.18)

        for ((word, depth) in depths) {
            val arc = seamOf(withSquare { it.copy(seam = Seam(SeamShape.ARC, bulge = SeamBulge.OUT, depth = word)) })
            assertEquals(Triple(SeamKind.ARC, SeamBulgeKind.OUT, depth), arc?.let { Triple(it.shape, it.bulge, it.depth) }, word.name)
        }

        val diagonal = seamOf(withSquare { it.copy(seam = Seam(SeamShape.DIAGONAL, lean = 12, depth = SeamDepth.DEEP)) })
        assertEquals(0.0, diagonal?.depth)
        assertEquals(12.0, diagonal?.lean)
    }

    @Test
    fun `the weights are three thicknesses, and the riders are numbered from one in the order written`() {
        val riders = listOf(RiderWeight.THIN, RiderWeight.REGULAR, RiderWeight.WIDE).map {
            Rider(RiderKind.BAND, RiderSide.GROUND, Role.INK, weight = it)
        }
        val spec = checkNotNull(seamOf(withSquare { it.copy(seam = Seam(SeamShape.STRAIGHT), riders = riders) }))
        assertEquals(listOf("rider-1", "rider-2", "rider-3"), spec.riders.map { it.slot })
        assertEquals(listOf("0.0400u", "0.1200u", "0.2400u"), spec.riders.map { it.thickness })
        assertEquals(listOf(RiderPlace.GROUND), spec.riders.map { it.side }.distinct())
        assertEquals(listOf("brand:ink"), spec.riders.map { it.color }.distinct())
        assertEquals(listOf(0.5), spec.riders.map { it.at }.distinct())
        assertEquals(listOf(1.0), spec.riders.map { it.length }.distinct())
        assertEquals(listOf(1.0), spec.riders.map { it.opacity }.distinct())
    }

    @Test
    fun `an outline is always written with a hairline for its thickness, whatever its weight`() {
        val riders = RiderWeight.entries.map { Rider(RiderKind.OUTLINE, RiderSide.ACROSS, Role.SURFACE, weight = it) }
        val spec = checkNotNull(seamOf(withSquare { it.copy(seam = Seam(SeamShape.DIAGONAL, lean = 18), riders = riders) }))
        assertEquals(listOf("0.006u"), spec.riders.map { it.thickness }.distinct())
        assertEquals(RiderWeight.entries.size, spec.riders.size)
    }

    @Test
    fun `riders with no seam of their own ride a straight one, which has no wedge to draw`() {
        val swath = Rider(RiderKind.SWATH, RiderSide.ACROSS, Role.PRIMARY)
        val spec = checkNotNull(seamOf(withSquare { it.copy(riders = listOf(swath)) }))
        assertEquals(SeamKind.STRAIGHT, spec.shape)
        assertEquals(0.0, spec.lean)
        assertEquals(listOf(RiderShape.SWATH), spec.riders.map { it.kind })
    }

    @Test
    fun `the ground is the background when the words sit on it, and the color of the panel they sit on otherwise`() {
        val onBackground = withSquare { it.copy(panels = emptyList(), seam = Seam(SeamShape.STRAIGHT)) }
        assertEquals("brand:surface", seamOf(onBackground)?.ground)
        assertEquals("brand:primary", seamOf(withSquare { it.copy(seam = Seam(SeamShape.STRAIGHT)) })?.ground)
    }

    @Test
    fun `only a circle button of its own that straddles the picture rides the seam`() {
        val calm = readPlan("src/main/resources/layouts/systems/calm-round.json").layouts.landscape
        val seam = Seam(SeamShape.STRAIGHT)
        val riding = calm.copy(seam = seam)
        assertEquals(true, seamSpecOf(riding)?.discOnSeam)
        assertEquals(false, seamSpecOf(riding.copy(button = riding.button.copy(straddle = false)))?.discOnSeam)
        assertEquals(false, seamSpecOf(riding.copy(button = riding.button.copy(shape = ButtonShape.PILL)))?.discOnSeam)
        assertEquals(false, seamSpecOf(riding.copy(button = riding.button.copy(area = null)))?.discOnSeam)
        assertNull(seamSpecOf(calm))
    }

    @Test
    fun `a template with a seam passes the template's own check, and its seam is written once in its layout`() {
        val plan = withSquare { it.copy(seam = Seam(SeamShape.ARC), riders = listOf(Rider(RiderKind.ECHO, RiderSide.GROUND, Role.INK))) }
        val template = assertIs<PlanResult.Ok<Template>>(compilePlan(plan, "made-seam")).value
        assertEquals(1, Regex("\"seam\"").findAll(encodeTemplate(template)).count())
    }
}
