package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The paint of a full photograph is judged against the ground's role, like the paint of an inset: a swath nobody can tell from its ground is written in the accent. */
class FullPaintTest {
    private val strideon = roleColorsOf(galleryBrands.first { it.id == "strideon" }.tokens)
    private val campaign = DirectionCampaign("Floor", "A test.", PlanType.DIAGONAL, null, strideon)

    private fun rider(kind: RiderKind, role: Role) = RiderDirection(kind, RiderSide.CORNER, role, RiderWeight.REGULAR, at = 0, length = 40)

    private fun expand(arrangement: Arrangement, kind: RiderKind) =
        expandDirection(ArtDirection(arrangement = arrangement, ground = Role.INK, riders = listOf(rider(kind, Role.SECONDARY))), campaign)

    @Test
    fun `a swath in the secondary on an ink ground in a full photograph is written in the accent at 25 percent, and the sentence says so`() {
        val expansion = expand(Arrangement.FULL, RiderKind.SWATH)
        val written = checkNotNull(expansion.plan.direction).riders.single()

        assertEquals(Role.ACCENT, written.color)
        assertEquals(25, written.opacity)
        assertTrue(
            expansion.notes.any { "The swath is written in the accent at 25 percent" in it.sentence && "2.00 to 1" in it.sentence },
            expansion.notes.toString()
        )
    }

    @Test
    fun `a full photograph is judged as an inset is, and a rider that is not paint is still left as written`() {
        val inset = checkNotNull(expand(Arrangement.INSET, RiderKind.SWATH).plan.direction).riders.single()
        val full = checkNotNull(expand(Arrangement.FULL, RiderKind.SWATH).plan.direction).riders.single()
        val band = expand(Arrangement.FULL, RiderKind.BAND)

        assertEquals(inset.color to inset.opacity, full.color to full.opacity)
        assertEquals(Role.SECONDARY, checkNotNull(band.plan.direction).riders.single().color, "a band is not drawn in a full photograph, so it is not judged")
        assertTrue(band.notes.none { "to 1 against" in it.sentence }, band.notes.toString())
    }
}
