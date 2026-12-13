package io.github.clacy44.creative.pipeline.template.plan.direct.rules

import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import kotlin.test.Test
import kotlin.test.assertEquals

/** The five visible axes of a design, read off a direction, and the check that a direction honors an assigned cell. */
class CellRulesTest {
    private fun reference(file: String) = referenceDirections.single { it.file == file }.answer.direction

    private fun rider(kind: RiderKind) = RiderDirection(kind = kind, color = Role.ACCENT)

    @Test
    fun `the four reference directions read as four different skeletons, rider families and contrasts`() {
        assertEquals(Skeleton.SPLIT_DIAGONAL, skeletonOf(reference("ref-5-red")))
        assertEquals(Skeleton.SPLIT_ARC, skeletonOf(reference("ref-4-curve")))
        assertEquals(Skeleton.SPLIT_STRAIGHT, skeletonOf(reference("ref-3-flash")))
        assertEquals(Skeleton.FULL_TINTED, skeletonOf(reference("ref-2-navy")))

        assertEquals(setOf(RiderFamily.BANDS), riderFamiliesOf(reference("ref-5-red")))
        assertEquals(setOf(RiderFamily.ROUNDS), riderFamiliesOf(reference("ref-4-curve")))
        assertEquals(setOf(RiderFamily.PAINT, RiderFamily.ROUNDS), riderFamiliesOf(reference("ref-3-flash")))
        assertEquals(emptySet(), riderFamiliesOf(reference("ref-2-navy")))

        assertEquals(TypeContrast.WORD, contrastOf(reference("ref-5-red")))
        assertEquals(TypeContrast.LINE, contrastOf(reference("ref-4-curve")))
        assertEquals(TypeContrast.FACE, contrastOf(reference("ref-3-flash")))
        assertEquals(TypeContrast.NONE, contrastOf(reference("ref-2-navy")))

        assertEquals(GroundClass.LIGHT, groundClassOf(reference("ref-5-red")))
        assertEquals(GroundClass.DARK, groundClassOf(reference("ref-5-red").copy(ground = Role.INK)))
        assertEquals(GroundClass.LIGHT, groundClassOf(reference("ref-5-red").copy(ground = Role.PRIMARY), lightRoles = setOf(Role.PRIMARY)))
        assertEquals(GroundClass.TINTED, groundClassOf(reference("ref-2-navy")))

        assertEquals(PhotoPosition(LineEnd.START, UprightSide.TOP), positionOf(reference("ref-4-curve")))
        assertEquals(PhotoPosition(LineEnd.END, UprightSide.TOP), positionOf(reference("ref-5-red")))
    }

    @Test
    fun `the skeleton tells an inset by its mask, a full photograph by its tint, and a split with no seam as straight`() {
        assertEquals(Skeleton.SPLIT_STRAIGHT, skeletonOf(ArtDirection()))
        assertEquals(Skeleton.FULL_SCRIM, skeletonOf(ArtDirection(arrangement = Arrangement.FULL)))
        assertEquals(Skeleton.FULL_SCRIM, skeletonOf(ArtDirection(arrangement = Arrangement.FULL, photo = PhotoDirection(tone = PictureTone.DEEP))))

        for (mask in listOf(PictureMask.ARCH, PictureMask.ARCH_OUTLINED, PictureMask.CIRCLE, PictureMask.CIRCLE_OUTLINED, PictureMask.ELLIPSE))
            assertEquals(Skeleton.INSET_ROUND, skeletonOf(ArtDirection(arrangement = Arrangement.INSET, photo = PhotoDirection(mask = mask))), mask.toString())

        assertEquals(Skeleton.INSET_FRAMED, skeletonOf(ArtDirection(arrangement = Arrangement.INSET, photo = PhotoDirection(mask = PictureMask.FRAMED))))
        assertEquals(Skeleton.INSET_FRAMED, skeletonOf(ArtDirection(arrangement = Arrangement.INSET)))
    }

    @Test
    fun `the families are bands for band, ghost and outline, rounds for echo and dots, and paint for swath`() {
        assertEquals(setOf(RiderFamily.BANDS), riderFamiliesOf(ArtDirection(riders = listOf(RiderKind.BAND, RiderKind.GHOST, RiderKind.OUTLINE).map { rider(it) })))
        assertEquals(setOf(RiderFamily.ROUNDS), riderFamiliesOf(ArtDirection(riders = listOf(RiderKind.ECHO, RiderKind.DOTS).map { rider(it) })))
        assertEquals(setOf(RiderFamily.PAINT), riderFamiliesOf(ArtDirection(riders = listOf(rider(RiderKind.SWATH)))))
    }

    @Test
    fun `the contrast is a second face before a word before a line before none`() {
        assertEquals(TypeContrast.FACE, contrastOf(ArtDirection(type = TypeDirection(accent = AccentTarget.FIRST_LINE, accentFace = AccentFace.TEXT))))
        assertEquals(TypeContrast.WORD, contrastOf(ArtDirection(type = TypeDirection(accent = AccentTarget.LAST_WORD))))
        assertEquals(TypeContrast.LINE, contrastOf(ArtDirection(type = TypeDirection(accent = AccentTarget.MIDDLE_LINE))))
        assertEquals(TypeContrast.NONE, contrastOf(ArtDirection()))
    }

    @Test
    fun `a cell with no axis assigned is honored by every direction, and an assigned axis is checked by itself`() {
        for (reference in referenceDirections) {
            val direction = reference.answer.direction
            assertEquals(emptyList(), cellProblems(direction, DirectionCell()), reference.file)
            assertEquals(
                emptyList(),
                cellProblems(
                    direction,
                    DirectionCell(
                        skeletonOf(direction),
                        riderFamiliesOf(direction),
                        groundClassOf(direction),
                        positionOf(direction),
                        contrastOf(direction)
                    )
                ),
                reference.file
            )
        }
    }

    @Test
    fun `a mismatch names the axis, what the cell asks and what the direction has`() {
        val red = reference("ref-5-red")
        assertEquals(
            listOf("skeleton: this candidate's cell asks for a split with an arc edge; the direction is a split with a diagonal edge"),
            cellProblems(red, DirectionCell(skeleton = Skeleton.SPLIT_ARC))
        )
        assertEquals(
            listOf("riders: this candidate's cell asks for rounds and paint; the direction has bands"),
            cellProblems(red, DirectionCell(riders = setOf(RiderFamily.ROUNDS, RiderFamily.PAINT)))
        )
        assertEquals(
            listOf("riders: this candidate's cell asks for no riders; the direction has bands"),
            cellProblems(red, DirectionCell(riders = emptySet()))
        )
        assertEquals(
            listOf("ground: this candidate's cell asks for a dark ground; the direction has a light ground"),
            cellProblems(red, DirectionCell(ground = GroundClass.DARK))
        )
        assertEquals(
            listOf("photograph: this candidate's cell asks for photo.end \"start\" and photo.upright \"bottom\"; the direction has photo.end \"end\" and photo.upright \"top\""),
            cellProblems(red, DirectionCell(position = PhotoPosition(LineEnd.START, UprightSide.BOTTOM)))
        )
        assertEquals(
            listOf("type contrast: this candidate's cell asks for a second face; the direction has a word in the accent"),
            cellProblems(red, DirectionCell(contrast = TypeContrast.FACE))
        )
        assertEquals(
            2,
            cellProblems(red, DirectionCell(skeleton = Skeleton.FULL_SCRIM, contrast = TypeContrast.NONE, ground = GroundClass.LIGHT)).size
        )
    }

    @Test
    fun `the written cell of a direction holds its value on each of the five axes`() {
        val direction = reference("ref-3-flash")

        assertEquals(
            DirectionCell(
                skeleton = skeletonOf(direction),
                riders = riderFamiliesOf(direction),
                ground = groundClassOf(direction),
                position = positionOf(direction),
                contrast = contrastOf(direction)
            ),
            writtenCellOf(direction)
        )
        assertEquals(GroundClass.DARK, writtenCellOf(direction.copy(ground = Role.PRIMARY)).ground)
        assertEquals(GroundClass.LIGHT, writtenCellOf(direction.copy(ground = Role.PRIMARY), setOf(Role.PRIMARY)).ground)
    }
}
