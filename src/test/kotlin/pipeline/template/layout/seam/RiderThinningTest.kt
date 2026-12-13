package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A band is drawn one weight thinner, then two, then shorter along the seam, and only then taken out (RiderThinning.kt). */
class RiderThinningTest {
    private val frame = allFrames.first { it.first.id == "social-square" }.second
    private val hero = windows.first { it.first == "photo right" }.second
    private val band = riderOf(1, RiderShape.BAND, RiderPlace.PHOTO, thickness = "0.24u")
    private val seam = seamOf(SeamKind.DIAGONAL, lean = 24.0, riders = listOf(band))
    private val line = seamLines(seam, hero, frame).first()

    @Test
    fun `a band is thinned to half and a quarter, then shortened to three quarters and half, then has no step left`() {
        val thinning = RiderThinning(listOf(band), line, frame)
        val written = frame.length(band.thickness)
        val steps = List(4) {
            check(thinning.thin(0, null))

            thinning.riders.single()
        }

        assertEquals(listOf(0.5, 0.25, 0.25, 0.25), steps.map { frame.length(it.thickness) / written })
        assertEquals(listOf(1.0, 1.0, 0.75, 0.5), steps.map { it.length })
        assertFalse(thinning.thin(0, null), "no fifth step")
        assertEquals(listOf(thinning.riders.single()), thinning.thinned)
    }

    private fun shortened(away: Double?): RiderSpec {
        val thinning = RiderThinning(listOf(band), line, frame)
        repeat(4) { thinning.thin(0, away) }

        return thinning.riders.single()
    }

    @Test
    fun `a shortened band keeps the end of the seam away from the product, or the lower end of the wedge with no product`() {
        val fromStart = shortened(0.9)
        val fromEnd = shortened(0.1)
        val alone = shortened(null)
        val lowerAtStart = line.height(0.0) <= line.height(1.0)

        assertEquals(0.0, fromStart.at - fromStart.length / 2, 1e-9, "the product is toward the end: the start is kept")
        assertEquals(1.0, fromEnd.at + fromEnd.length / 2, 1e-9, "the product is toward the start: the end is kept")
        assertEquals(if (lowerAtStart) 0.0 else 1.0, if (lowerAtStart) alone.at - alone.length / 2 else alone.at + alone.length / 2, 1e-9)
    }

    @Test
    fun `only a band or a ghost is thinned, and the rider that reaches the farthest goes first`() {
        val outline = riderOf(2, RiderShape.OUTLINE, RiderPlace.ACROSS)
        val thin = riderOf(3, RiderShape.BAND, RiderPlace.PHOTO, thickness = "0.04u")
        val thinning = RiderThinning(listOf(outline, band, thin), line, frame)

        assertFalse(thinning.thin(0, null), "an outline is a hairline")
        assertEquals(1, thinning.deepest(0.0, 1.0), "the wide band reaches the farthest")
        assertEquals(listOf(band.slot, thin.slot), thinning.riders.map { it.slot }.drop(1))
        assertEquals(band, thinning.remove(1))
        assertEquals(listOf(outline.slot, thin.slot), thinning.riders.map { it.slot })
        val dots = RiderThinning(listOf(riderOf(1, RiderShape.DOTS, RiderPlace.PHOTO)), line, frame)

        assertNull(dots.deepest(0.0, 1.0), "dots reach nothing")
        assertTrue(RiderThinning(emptyList(), line, frame).thinned.isEmpty())
    }

    @Test
    fun `a band of the thin weight is thinned but never shortened, and a regular band still is`() {
        val thin = riderOf(1, RiderShape.BAND, RiderPlace.PHOTO, thickness = "0.0400u")
        val regular = riderOf(1, RiderShape.BAND, RiderPlace.PHOTO, thickness = "0.1200u")
        val rule = RiderThinning(listOf(thin), line, frame)
        val block = RiderThinning(listOf(regular), line, frame)

        assertTrue(rule.thin(0, null) && rule.thin(0, null), "a rule line is thinned twice")
        assertFalse(rule.thin(0, null), "and has no step left: it is whole or absent")
        assertEquals(1.0, rule.riders.single().length, 1e-9, "it is never shortened")

        repeat(4) { block.thin(0, null) }

        assertEquals(0.5, block.riders.single().length, 1e-9, "positive control: a regular band is shortened to half")
    }
}
