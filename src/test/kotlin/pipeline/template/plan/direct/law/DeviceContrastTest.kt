package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.galleryBrands
import io.github.clacy44.creative.pipeline.template.plan.concept.roleColorsOf
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import java.awt.Color
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The device floor: the drawn color of a rider reaches 3 to 1 (a ghost 2 to 1) against the ground, or the law writes another role or leaves it out. */
class DeviceContrastTest {
    private val colors = roleColorsOf(exampleBrands.first().tokens)
    private val campaign = DirectionCampaign("Floor", "A test.", PlanType.DIAGONAL, null, colors)
    private val bare = DirectionCampaign("Floor", "A test.", PlanType.DIAGONAL)

    private fun band(role: Role, opacity: Int? = null, kind: RiderKind = RiderKind.BAND) =
        RiderDirection(kind, null, role, RiderWeight.THIN, opacity = opacity)

    private fun ratioOf(rider: RiderDirection, ground: Role, palette: Map<Role, Color> = colors): Double {
        val drawn = riderOf(rider, ground)
        val share = drawn.opacity / 100.0
        val back = palette.getValue(ground)
        val front = palette.getValue(drawn.color)
        val mix = Color(
            Math.round(front.red * share + back.red * (1 - share)).toInt(),
            Math.round(front.green * share + back.green * (1 - share)).toInt(),
            Math.round(front.blue * share + back.blue * (1 - share)).toInt()
        )

        return contrastRatio(mix, back)
    }

    @Test
    fun `a band in the accent on the surface is written in the secondary with a note that names it, and an accent that reaches the floor stays`() {
        val pale = expandDirection(ArtDirection(riders = listOf(band(Role.ACCENT))), campaign)

        assertEquals(Role.SECONDARY, pale.plan.direction?.riders?.single()?.color)
        assertTrue(pale.notes.any { "written in the secondary" in it.sentence && "1.91 to 1" in it.sentence }, pale.notes.toString())
        assertTrue(ratioOf(checkNotNull(pale.plan.direction).riders.single(), Role.SURFACE) >= DEVICE_FLOOR)

        val dark = expandDirection(ArtDirection(ground = Role.INK, riders = listOf(band(Role.ACCENT))), campaign)

        assertEquals(Role.ACCENT, dark.plan.direction?.riders?.single()?.color, "the accent the direction named and that shows stays")
        assertTrue(dark.notes.none { "to 1 against" in it.sentence })
    }

    @Test
    fun `with no colors the law does nothing, which is the control`() {
        val direction = ArtDirection(riders = listOf(band(Role.ACCENT)))

        assertEquals(Role.ACCENT, expandDirection(direction, bare).plan.direction?.riders?.single()?.color)
        assertNotEquals(expandDirection(direction, bare).plan, expandDirection(direction, campaign).plan)
    }

    @Test
    fun `a ghost is judged against 2 to 1 and its band against 3 to 1, and a paint in the surface is not offered the surface`() {
        val gray = mapOf(Role.SURFACE to Color.WHITE, Role.PRIMARY to Color.BLACK, Role.INK to Color.BLACK, Role.SECONDARY to Color(160, 160, 160), Role.ACCENT to Color(250, 250, 250))
        val grays = DirectionCampaign("Floor", "A test.", PlanType.DIAGONAL, null, gray)
        val riders = listOf(band(Role.SECONDARY, 100), band(Role.SECONDARY, 100, RiderKind.GHOST))
        val written = checkNotNull(expandDirection(ArtDirection(riders = riders), grays).plan.direction).riders

        assertEquals(listOf(RiderKind.BAND, RiderKind.GHOST), written.map { it.kind })
        assertEquals(listOf(Role.PRIMARY, Role.SECONDARY), written.map { it.color }, "2.61 to 1 passes a ghost and fails a band")

        val swath = expandDirection(ArtDirection(riders = listOf(band(Role.SURFACE, kind = RiderKind.SWATH))), campaign)

        // A swath is paint on a ground and reaches the swath floor: the accent riderOf rewrites it to (1.91 to 1 on the surface) does not, so the law writes another role.
        assertNotEquals(Role.SURFACE, swath.plan.direction?.riders?.single()?.color)
        assertTrue(ratioOf(checkNotNull(swath.plan.direction).riders.single(), Role.SURFACE) >= SWATH_FLOOR)
    }

    private val strideon = roleColorsOf(galleryBrands.first { it.id == "strideon" }.tokens)

    private fun swath(role: Role) = RiderDirection(RiderKind.SWATH, RiderSide.CORNER, role, RiderWeight.REGULAR, at = 0, length = 40)

    @Test
    fun `a swath in the secondary on a near-black ground, under 3 to 1, is written in the accent at the least opacity that reaches it, and one sentence says so`() {
        val campaign = DirectionCampaign("Floor", "A test.", PlanType.DIAGONAL, null, strideon)
        val expansion = expandDirection(ArtDirection(ground = Role.INK, riders = listOf(swath(Role.SECONDARY))), campaign)
        val written = checkNotNull(expansion.plan.direction).riders.single()
        val lighter = written.copy(opacity = checkNotNull(written.opacity) - 5)

        assertEquals(Role.ACCENT, written.color)
        assertTrue(ratioOf(written, Role.INK, strideon) >= SWATH_FLOOR, "the written swath reaches the floor")
        assertTrue(ratioOf(lighter, Role.INK, strideon) < SWATH_FLOOR, "and no lighter step does: the mark is no louder than it has to be")
        assertTrue(expansion.notes.any { "The swath is written in the accent at" in it.sentence && "in the secondary it is" in it.sentence && "2.00 to 1" in it.sentence }, expansion.notes.toString())
    }

    @Test
    fun `a swath or dots that no role of the brand lifts to the floor are left out and the law says so`() {
        val flat = mapOf(Role.SURFACE to Color(20, 20, 20), Role.PRIMARY to Color.BLACK, Role.INK to Color.BLACK, Role.SECONDARY to Color(18, 18, 18), Role.ACCENT to Color.BLACK)

        for (kind in listOf(RiderKind.SWATH, RiderKind.DOTS)) {
            val expansion = expandDirection(ArtDirection(ground = Role.INK, riders = listOf(RiderDirection(kind, RiderSide.CORNER, Role.SECONDARY, RiderWeight.REGULAR, at = 0, length = 40))), DirectionCampaign("Floor", "A test.", PlanType.DIAGONAL, null, flat))

            assertEquals(emptyList(), expansion.plan.direction?.riders, kind.name)
            val floor = if (kind == RiderKind.SWATH) "2.00 to 1" else "3.00 to 1"

            assertTrue(expansion.notes.any { "is left out of every size" in it.sentence && floor in it.sentence }, expansion.notes.toString())
        }
    }

    @Test
    fun `when no role reaches the floor at any opacity the rider is left out with a note`() {
        val flat = Role.entries.associateWith { Color(250, 250, 250) } + (Role.SURFACE to Color.WHITE)
        val expansion = expandDirection(ArtDirection(riders = listOf(band(Role.SECONDARY))), DirectionCampaign("Floor", "A test.", PlanType.DIAGONAL, null, flat))

        assertEquals(emptyList(), expansion.plan.direction?.riders)
        assertTrue(expansion.notes.any { "is left out of every size" in it.sentence && "3.00 to 1" in it.sentence }, expansion.notes.toString())
    }

    @Test
    fun `on every reference direction every rider the laws draw reaches its floor against the ground, and some riders were changed and some kept`() {
        var changed = 0
        var kept = 0

        for (reference in referenceDirections) {
            val direction = reference.answer.direction
            val expanded = checkNotNull(expandDirection(direction, DirectionCampaign(reference.answer.name, reference.answer.idea, PlanType.DIAGONAL, null, colors)).plan.direction)

            for (rider in expanded.riders) {
                val floor = deviceFloorOf(rider) ?: continue

                if (expanded.arrangement != Arrangement.SPLIT && rider.kind !in paintKinds)
                    continue

                assertTrue(ratioOf(rider, expanded.ground) >= floor, "${reference.file} ${rider.kind}: ${ratioOf(rider, expanded.ground)}")

                if (rider in direction.riders)
                    kept++
                else
                    changed++
            }
        }

        assertTrue(changed > 0 && kept > 0, "positive control: ${changed} riders changed and ${kept} kept")
    }

    @Test
    fun `the floor follows the written weight, so a wide band keeps the accent on the surface and a regular and a thin one are moved`() {
        val wide = expandDirection(ArtDirection(riders = listOf(RiderDirection(RiderKind.BAND, null, Role.ACCENT, RiderWeight.WIDE))), campaign)
        val regular = expandDirection(ArtDirection(riders = listOf(RiderDirection(RiderKind.BAND, null, Role.ACCENT, RiderWeight.REGULAR))), campaign)

        assertEquals(Role.ACCENT, wide.plan.direction?.riders?.single()?.color, "1.91 to 1 reaches 1.5, and the model's accent stays")
        assertEquals(emptyList(), wide.notes.filter { "to 1 against" in it.sentence })
        assertEquals(Role.SECONDARY, regular.plan.direction?.riders?.single()?.color, "1.91 to 1 is under 2.0")
        assertEquals(Role.SECONDARY, expandDirection(ArtDirection(riders = listOf(band(Role.ACCENT))), campaign).plan.direction?.riders?.single()?.color, "a thin band is under 3.0")
    }

    @Test
    fun `a pale band on a pale ground moves at every weight`() {
        for (weight in RiderWeight.entries) {
            val pale = expandDirection(ArtDirection(riders = listOf(RiderDirection(RiderKind.BAND, null, Role.SURFACE, weight))), campaign)

            assertNotEquals(Role.SURFACE, pale.plan.direction?.riders?.single()?.color, weight.name)
            assertTrue(pale.notes.any { "to 1 against" in it.sentence }, weight.name)
        }
    }

    @Test
    fun `a paint written in the surface is drawn in the accent, and the sentence names the role whose ratio it quotes`() {
        val swath = expandDirection(ArtDirection(riders = listOf(band(Role.SURFACE, kind = RiderKind.SWATH))), campaign)
        val said = swath.notes.map { it.sentence }.single { it.startsWith("The swath is written in") }
        val drawnRatio = String.format(Locale.ROOT, "%.2f", ratioOf(band(Role.SURFACE, kind = RiderKind.SWATH), Role.SURFACE))

        assertTrue("in the accent it is $drawnRatio to 1 against the surface ground" in said, said)
        assertTrue("in the surface it is" !in said, "control: the written role is not named with the drawn role's ratio: $said")
    }
}
