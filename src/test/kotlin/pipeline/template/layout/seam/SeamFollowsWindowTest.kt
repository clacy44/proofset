package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.fill.fillPlan
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.Seam
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * A rider has no cells, so the fill (which grows the picture toward the words and never moves a device that was written
 * in cells, ShapeFiller.kt) cannot leave it behind. The built-in arch plan's square, with its window turned plain and a
 * band on its seam, is filled: the picture's inner edge moves one cell, and after the plan is compiled again and built,
 * the band's edge on the ground side of the seam lies the same distance from the edge's new place within half a pixel: the
 * band lies across the seam.
 */
class SeamFollowsWindowTest {
    private val brand = migasol
    private val square = AspectClass.SQUARE
    private val format = builtInFormats().first { it.id == "social-square" }

    private fun planWith(seam: Seam, weight: RiderWeight): LayoutPlan = readPlan("src/main/resources/layouts/built-in/arch.json").withShape(square) {
        it.copy(
            picture = it.picture?.copy(area = Area(6, 0, 5, 12), mask = PictureMask.NONE),
            seam = seam,
            riders = listOf(Rider(RiderKind.BAND, RiderSide.PHOTO, Role.ACCENT, weight))
        )
    }

    /** The left x, in pixels, of the picture's window and of the band that rides its seam, as [plan] builds at the square. */
    private fun built(plan: LayoutPlan): Pair<Double, Double> {
        val content = brand.content(brand.products.first(), "en")
        val result = buildDocument(compiled(plan), format, content, brand.tokens, exampleFonts)
        val layers = assertIs<BuildResult.Built>(result).document.layers

        val picture = layers.filterIsInstance<Layer.Image>().minOf { it.x }
        val band = assertNotNull(
            layers.filterIsInstance<Layer.Shape>().singleOrNull { it.slot == "rider-1-band" },
            "the band is drawn: the seam and the band are within the cap of the band's depth (SEAM_BAND_MAX)"
        )

        return picture to band.x
    }

    private fun checkFollows(seam: Seam, weight: RiderWeight) {
        val plan = planWith(seam, weight)
        assertEquals(emptyList(), checkPlan(plan))

        val filled = fillPlan(AcceptedPlan(plan, compiled(plan))).accepted.plan
        val before = checkNotNull(plan.layouts.square.picture).area
        val after = checkNotNull(filled.layouts.square.picture).area
        assertNotEquals(before.x, after.x, "the fill moved the picture's left edge, from column ${before.x} to ${after.x}")
        assertEquals(emptyList(), checkPlan(filled))
        assertEquals(plan.layouts.square.riders, filled.layouts.square.riders, "the fill leaves the riders as they were written")

        val (windowBefore, bandBefore) = built(plan)
        val (windowAfter, bandAfter) = built(filled)
        assertEquals(before.x * format.width / 12.0, windowBefore, 0.5, "the window before the fill")
        assertEquals(after.x * format.width / 12.0, windowAfter, 0.5, "the window after the fill")

        // A band never leaves the window's rectangle on the side where the words stand: flush with the edge on a straight seam, and
        // clipped at it on a diagonal one, so its outer edge is the window's edge, before the fill and after it.
        for ((window, band, where) in listOf(Triple(windowBefore, bandBefore, "before"), Triple(windowAfter, bandAfter, "after")))
            assertEquals(window, band, 0.5, "the band lies on the window's edge, $where the fill")

        assertTrue(abs(windowAfter - windowBefore) > 1.0, "the edge moved")
    }

    @Test
    fun `after the fill moves the picture's inner edge, a band on a straight seam lies flush with the new edge`() {
        checkFollows(Seam(SeamShape.STRAIGHT), RiderWeight.WIDE)
    }

    @Test
    fun `after the fill moves the picture's inner edge, a band on a diagonal seam is clipped at the new edge`() {
        // A diagonal reaches 0.30 of the window's depth at most (SEAM_MAX_CUT), and the band is thinned, then shortened, when the
        // wedge and the band together pass SEAM_BAND_MAX of it: with the window's five columns a regular band is drawn thinner,
        // which the cap admits both before and after the fill.
        checkFollows(Seam(SeamShape.DIAGONAL, lean = 24), RiderWeight.REGULAR)
    }
}
