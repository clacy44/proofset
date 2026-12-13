package io.github.clacy44.creative.pipeline.template.plan.direct.rules

import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ButtonDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ButtonPlace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DirectedAnswer
import io.github.clacy44.creative.pipeline.template.plan.direct.model.MAX_RIDERS
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.SeamDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import kotlin.test.Test
import kotlin.test.assertEquals

/** The ranges and the pairings of an art direction's choices, and the offer rule for a second face. */
class DirectionRulesTest {
    private fun answer(direction: ArtDirection, name: String = "Plain", idea: String = "") = DirectedAnswer(name, idea, direction)

    private fun rider(kind: RiderKind, side: RiderSide? = null, at: Int = 50, length: Int = 100, opacity: Int? = null) =
        RiderDirection(kind = kind, side = side, color = Role.ACCENT, at = at, length = length, opacity = opacity)

    private fun problems(direction: ArtDirection, offered: List<TypeSet> = TypeSet.entries) = answerProblems(answer(direction), offered)

    @Test
    fun `the four reference directions are directions the studio may expand`() {
        for (reference in referenceDirections)
            assertEquals(emptyList(), answerProblems(reference.answer), reference.file)
    }

    @Test
    fun `the name has 3 to 32 characters and the idea at most 120`() {
        assertEquals(emptyList(), answerProblems(answer(ArtDirection(), name = "abc", idea = "x".repeat(120))))
        assertEquals(listOf("name: has 2 characters; use 3 to 32"), answerProblems(answer(ArtDirection(), name = "ab")))
        assertEquals(listOf("name: has 33 characters; use 3 to 32"), answerProblems(answer(ArtDirection(), name = "x".repeat(33))))
        assertEquals(listOf("idea: has 121 characters; use at most 120, on one line"), answerProblems(answer(ArtDirection(), idea = "x".repeat(121))))
    }

    @Test
    fun `a seam is for a split, a mask is for an inset, and an inset has a mask`() {
        assertEquals(
            listOf("seam: the arrangement is full and only a split has a seam; leave the seam out"),
            problems(ArtDirection(arrangement = Arrangement.FULL, seam = SeamDirection(SeamShape.ARC)))
        )
        assertEquals(
            listOf("photo.mask: an inset needs a mask; use one of arch, archOutlined, circle, circleOutlined, ellipse or framed"),
            problems(ArtDirection(arrangement = Arrangement.INSET))
        )
        assertEquals(emptyList(), problems(ArtDirection(arrangement = Arrangement.INSET, photo = PhotoDirection(mask = PictureMask.ARCH))))
        assertEquals(
            listOf("photo.mask: the arrangement is split and only an inset has a mask; use none"),
            problems(ArtDirection(photo = PhotoDirection(mask = PictureMask.CIRCLE)))
        )
    }

    @Test
    fun `a diagonal seam leans one of the five angles, and the lean of another shape is not read`() {
        for (lean in listOf(12, 18, 24, 30, 36))
            assertEquals(emptyList(), problems(ArtDirection(seam = SeamDirection(SeamShape.DIAGONAL, lean = lean))), lean.toString())

        assertEquals(
            listOf("seam.lean: is 20; use one of 12, 18, 24, 30, 36"),
            problems(ArtDirection(seam = SeamDirection(SeamShape.DIAGONAL, lean = 20)))
        )
        assertEquals(emptyList(), problems(ArtDirection(seam = SeamDirection(SeamShape.ARC, lean = 20))))
    }

    @Test
    fun `secondary is no ground, and a button cannot ride the seam of a full photograph`() {
        assertEquals(
            listOf("ground: secondary is a line color and no ground for words; use primary, accent, surface or ink"),
            problems(ArtDirection(ground = Role.SECONDARY))
        )
        assertEquals(
            listOf("button.place: a full photograph has no seam for the button to ride; use column or own"),
            problems(ArtDirection(arrangement = Arrangement.FULL, button = ButtonDirection(place = ButtonPlace.SEAM)))
        )
        assertEquals(emptyList(), problems(ArtDirection(button = ButtonDirection(place = ButtonPlace.SEAM))))
        assertEquals(
            emptyList(),
            problems(ArtDirection(arrangement = Arrangement.INSET, photo = PhotoDirection(mask = PictureMask.CIRCLE), button = ButtonDirection(place = ButtonPlace.SEAM)))
        )
    }

    @Test
    fun `a rider's side is one its kind allows, and its kind's own when it writes none`() {
        assertEquals(RiderSide.PHOTO, sideOf(rider(RiderKind.BAND)))
        assertEquals(RiderSide.GROUND, sideOf(rider(RiderKind.ECHO)))
        assertEquals(RiderSide.ACROSS, sideOf(rider(RiderKind.OUTLINE)))
        assertEquals(RiderSide.ACROSS, sideOf(rider(RiderKind.SWATH)))
        assertEquals(RiderSide.GROUND, sideOf(rider(RiderKind.DOTS)))
        assertEquals(RiderSide.GROUND, sideOf(rider(RiderKind.GHOST, RiderSide.GROUND)))
        assertEquals(emptyList(), problems(ArtDirection(riders = listOf(rider(RiderKind.BAND, RiderSide.GROUND), rider(RiderKind.DOTS, RiderSide.PHOTO), rider(RiderKind.SWATH)))))
        assertEquals(
            listOf("riders[0].side: a ghost may lie on photo, ground, not across"),
            problems(ArtDirection(riders = listOf(rider(RiderKind.GHOST, RiderSide.ACROSS))))
        )
        assertEquals(
            listOf("riders[0].side: a swath may lie on across, photo, corner, not ground"),
            problems(ArtDirection(riders = listOf(rider(RiderKind.SWATH, RiderSide.GROUND))))
        )
    }

    @Test
    fun `a rider that lies along the seam needs a split, and a swath or dots do not`() {
        for (arrangement in listOf(Arrangement.FULL, Arrangement.INSET)) {
            val photo = PhotoDirection(mask = if (arrangement == Arrangement.INSET) PictureMask.ARCH else PictureMask.NONE)

            for (kind in listOf(RiderKind.BAND, RiderKind.GHOST, RiderKind.OUTLINE, RiderKind.ECHO)) {
                val sentences = problems(ArtDirection(arrangement = arrangement, photo = photo, riders = listOf(rider(kind))))
                assertEquals(listOf("riders[0].kind: a " + kind.name.lowercase() + " needs a seam and only a split has one; use a swath or dots, or a split"), sentences)
            }

            assertEquals(emptyList(), problems(ArtDirection(arrangement = arrangement, photo = photo, riders = listOf(rider(RiderKind.SWATH), rider(RiderKind.DOTS)))))
        }

        assertEquals(emptyList(), problems(ArtDirection(riders = listOf(rider(RiderKind.ECHO)))), "a split with no seam has a straight edge")
    }

    @Test
    fun `at is 0 to 100, length 20 to 100, opacity 20 to 100 or null, and there are at most three riders`() {
        assertEquals(emptyList(), problems(ArtDirection(riders = listOf(rider(RiderKind.BAND, at = 0, length = 20, opacity = 20), rider(RiderKind.BAND, at = 100, opacity = 100)))))
        assertEquals(listOf("riders[0].at: is 101; use 0 to 100"), problems(ArtDirection(riders = listOf(rider(RiderKind.BAND, at = 101)))))
        assertEquals(listOf("riders[0].at: is -1; use 0 to 100"), problems(ArtDirection(riders = listOf(rider(RiderKind.BAND, at = -1)))))
        assertEquals(listOf("riders[0].length: is 19; use 20 to 100"), problems(ArtDirection(riders = listOf(rider(RiderKind.BAND, length = 19)))))
        assertEquals(listOf("riders[0].length: is 101; use 20 to 100"), problems(ArtDirection(riders = listOf(rider(RiderKind.BAND, length = 101)))))
        assertEquals(
            listOf("riders[0].opacity: is 19; use 20 to 100, or null for the kind's own"),
            problems(ArtDirection(riders = listOf(rider(RiderKind.BAND, opacity = 19))))
        )
        assertEquals(listOf("riders[0].opacity: is 101; use 20 to 100, or null for the kind's own"), problems(ArtDirection(riders = listOf(rider(RiderKind.BAND, opacity = 101)))))
        assertEquals(
            listOf("riders: has 4; use at most $MAX_RIDERS"),
            problems(ArtDirection(riders = List(4) { rider(RiderKind.BAND) }))
        )
        assertEquals(listOf("riders[1].at: is 120; use 0 to 100"), problems(ArtDirection(riders = listOf(rider(RiderKind.BAND), rider(RiderKind.BAND, at = 120)))))
    }

    @Test
    fun `a script second face is allowed only when the campaign offers the script set, and no set is used that is not offered`() {
        val script = ArtDirection(type = TypeDirection(accentFace = AccentFace.SCRIPT))
        assertEquals(emptyList(), problems(script))
        assertEquals(
            listOf("type.accentFace: script is a second face that only a campaign that offers the script type set may use"),
            problems(script, offered = listOf(TypeSet.CLASSIC, TypeSet.POSTER))
        )
        assertEquals(emptyList(), problems(script, offered = listOf(TypeSet.CLASSIC, TypeSet.SCRIPT)))
        assertEquals(emptyList(), problems(ArtDirection(type = TypeDirection(accentFace = AccentFace.TEXT)), offered = listOf(TypeSet.CLASSIC)))
        assertEquals(
            listOf("type.set: poster is not among the type sets offered: classic, kicker"),
            problems(ArtDirection(type = TypeDirection(set = TypeSet.POSTER)), offered = listOf(TypeSet.CLASSIC, TypeSet.KICKER))
        )
    }
}
