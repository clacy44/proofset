package io.github.clacy44.creative.pipeline.template.plan.concept.cast

import io.github.clacy44.creative.pipeline.template.plan.concept.CandidateCell
import io.github.clacy44.creative.pipeline.template.plan.concept.cellGridOf
import io.github.clacy44.creative.pipeline.template.plan.concept.cellsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.differentDesigns
import io.github.clacy44.creative.pipeline.template.plan.concept.differingAxes
import io.github.clacy44.creative.pipeline.template.plan.concept.splitSkeletons
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.GroundClass
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.PhotoPosition
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.RiderFamily
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.TypeContrast
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The fewest results of two or three candidates that the property holds to the rule of a pair (not the studio's whole cast). */
private const val MIN_SEPARATED = 100

/** The check of a model's cast (CastCheck.kt): what it keeps, what it replaces with a cell of the studio's own, and why. */
class CastCheckTest {
    private fun styles(cast: RequestCast) = cast.picks.map { it.cell.style }

    @Test
    fun `a valid cast of three styles is kept whole, in order, with its reasons and no note`() {
        val cast = castCells(validCast, castRules())

        assertEquals(listOf(Style.BOLD, Style.GEOMETRIC, Style.PHOTO_LED), styles(cast))
        assertTrue(cast.picks.all { it.byModel })
        assertEquals(validCast.cells.map { it.reason }, cast.picks.map { it.reason })
        assertTrue(cast.notes.isEmpty())
        assertEquals(setOf(RiderFamily.PAINT), cast.picks[0].cell.cell.riders)
        assertEquals(PhotoPosition(LineEnd.END, UprightSide.TOP), cast.picks[1].cell.cell.position)
    }

    @Test
    fun `a style the request does not allow is replaced by the studio's cell of its place, and the note names the place and the cause`() {
        val rules = CastRules(count = 2, style = Style.BOLD, density = null, round = 0, lightRoles = lightSurface, defaulted = false)
        val cast = castCells(CastAnswer(listOf(geometricBands, boldPaint)), rules)

        assertFalse(cast.picks[0].byModel)
        assertEquals(cellsFor(2, Style.BOLD, null, 0, emptySet(), lightSurface, defaulted = false)[0], cast.picks[0].cell)
        val note = "The studio chose the system of layout 1 itself, because its style is not one that this request allows."

        // The model's second place has a skeleton of the studio's first, which a request of bold's three skeletons gives each place its own.
        assertEquals(note, cast.notes.first())
    }

    @Test
    fun `a density leaves out the styles it cannot be made in`() {
        val rules = CastRules(count = 3, style = null, density = Density.RICH, round = 0, lightRoles = lightSurface, defaulted = false)

        assertFalse(Style.MINIMAL in castStyles(rules))
        assertEquals(Style.entries, castStyles(castRules()))
        assertEquals(listOf(Style.BOLD), castStyles(CastRules(1, Style.BOLD, null, 0, lightSurface, defaulted = false)))
    }

    @Test
    fun `a value outside the grid of its style is replaced, with the axis in the note`() {
        val organicDark = castCell(
            Style.ORGANIC,
            Skeleton.SPLIT_ARC,
            emptyList(),
            GroundClass.DARK,
            contrast = TypeContrast.LINE
        )
        val minimalPaint = castCell(
            Style.MINIMAL,
            Skeleton.SPLIT_STRAIGHT,
            listOf(RiderFamily.PAINT),
            GroundClass.LIGHT,
            contrast = TypeContrast.NONE
        )
        val geometricStraight = castCell(
            Style.GEOMETRIC,
            Skeleton.SPLIT_STRAIGHT,
            emptyList(),
            GroundClass.LIGHT,
            contrast = TypeContrast.LINE
        )

        for ((wrong, axis) in listOf(organicDark to "ground", minimalPaint to "riders", geometricStraight to "skeleton")) {
            val cast = castCells(CastAnswer(listOf(wrong)), castRules(count = 1))

            assertFalse(cast.picks.single().byModel, axis)
            val clause = "the style \"${wrong.style.directionWord()}\" does not allow its $axis"

            assertEquals(listOf("The studio chose the system of layout 1 itself, because $clause."), cast.notes, axis)
        }
    }

    @Test
    fun `a repeated style is replaced when the person chose none`() {
        val second = boldPaint.copy(skeleton = Skeleton.SPLIT_DIAGONAL, riders = listOf(RiderFamily.BANDS), ground = GroundClass.LIGHT)
        val cast = castCells(CastAnswer(listOf(boldPaint, second, photoTinted)), castRules())

        assertEquals(listOf(true, false, true), cast.picks.map { it.byModel })
        assertEquals(listOf("The studio chose the system of layout 2 itself, because its style is already the style of layout 1."), cast.notes)
        assertNotEquals(Style.BOLD, cast.picks[1].cell.style)
    }

    @Test
    fun `a cell one axis from a kept one is replaced`() {
        val first = boldPaint.copy(riders = listOf(RiderFamily.BANDS), ground = GroundClass.LIGHT, contrast = TypeContrast.WORD)
        val near = first.copy(style = Style.EDITORIAL, end = LineEnd.END)
        val cast = castCells(CastAnswer(listOf(first, near)), castRules(count = 2))

        assertEquals(listOf(true, false), cast.picks.map { it.byModel })
        val clause = "it differs from layout 1 in fewer than two of the five axes, or in none of skeleton, riders and ground"

        assertEquals(listOf("The studio chose the system of layout 2 itself, because $clause."), cast.notes)
    }

    @Test
    fun `two cells that differ only in the photograph position and the type contrast are one design and the second is replaced`() {
        val first = boldPaint.copy(riders = listOf(RiderFamily.BANDS), ground = GroundClass.LIGHT, contrast = TypeContrast.WORD)
        val twin = first.copy(style = Style.EDITORIAL, end = LineEnd.END, contrast = TypeContrast.LINE)
        val cast = castCells(CastAnswer(listOf(first, twin)), castRules(count = 2))

        assertFalse(cast.picks[1].byModel)
        assertTrue("or in none of skeleton, riders and ground" in cast.notes.single())

        assertTrue(castCells(CastAnswer(listOf(first, geometricBands)), castRules(count = 2)).picks.all { it.byModel })
    }

    @Test
    fun `a skeleton that a kept place has is replaced, though the riders and the ground differ, and the note says so`() {
        val first = boldPaint.copy(skeleton = Skeleton.SPLIT_DIAGONAL)
        val cast = castCells(CastAnswer(listOf(first, geometricBands, photoTinted)), castRules())

        assertEquals(listOf(true, false, true), cast.picks.map { it.byModel })
        assertEquals(listOf("The studio chose the system of layout 2 itself, because its skeleton is already the skeleton of layout 1."), cast.notes)
        assertTrue(ownSkeletons(cast.picks.map { it.cell }))
        assertEquals(3, styles(cast).toSet().size)
        assertTrue(differentDesigns(cast.picks[0].cell.cell, cast.picks[1].cell.cell))

        val own = validCast.cells.map { it.skeleton }

        assertEquals(3, own.toSet().size, "the valid cast has three skeletons and is kept whole")
        assertTrue(castCells(validCast, castRules()).notes.isEmpty())
    }

    @Test
    fun `where the style leaves fewer skeletons than places, a skeleton twice is kept and only the rule of a pair holds`() {
        val rules = CastRules(count = 3, style = Style.GEOMETRIC, density = null, round = 0, lightRoles = lightSurface, defaulted = false)
        val cells = cellsFor(3, Style.GEOMETRIC, null, 0, emptySet(), lightSurface, defaulted = false)

        assertEquals(1, skeletonsLeft(rules))
        assertFalse(needsOwnSkeletons(rules))
        assertEquals(1, cells.mapNotNull { it.cell.skeleton }.toSet().size)

        val cast = castCells(CastAnswer(cells.map { castCellOf(it) }), rules)

        assertTrue(cast.picks.all { it.byModel })
        assertTrue(cast.notes.isEmpty())
        assertEquals(cells.map { it.cell }, cast.picks.map { it.cell.cell })
        assertEquals(3, skeletonsLeft(CastRules(3, Style.BOLD, null, 0, lightSurface, defaulted = false)))
        assertTrue(needsOwnSkeletons(CastRules(3, Style.BOLD, null, 0, lightSurface, defaulted = false)))
        assertTrue(needsOwnSkeletons(castRules()))
    }

    @Test
    fun `beside a design made earlier for the campaign the skeleton rule does not hold, only the rule of a pair`() {
        val earlierCell = DirectionCell(
            skeleton = Skeleton.SPLIT_DIAGONAL,
            riders = setOf(RiderFamily.BANDS),
            ground = GroundClass.LIGHT,
            position = PhotoPosition(LineEnd.END, UprightSide.BOTTOM),
            contrast = TypeContrast.WORD
        )
        val rules = castRules(count = 1, earlier = listOf(EarlierDesign(CandidateCell(Style.GEOMETRIC, earlierCell))))
        val sameSkeleton = boldPaint.copy(skeleton = Skeleton.SPLIT_DIAGONAL)
        val cast = castCells(CastAnswer(listOf(sameSkeleton)), rules)

        assertTrue(cast.picks.single().byModel)
        assertTrue(cast.notes.isEmpty())
        assertEquals(Skeleton.SPLIT_DIAGONAL, cast.picks.single().cell.cell.skeleton)
    }

    /** [cell] as the cast cell a model would write for it. */
    private fun castCellOf(cell: CandidateCell): CastCell {
        val direction = cell.cell
        val position = checkNotNull(direction.position)

        return castCell(
            cell.style,
            checkNotNull(direction.skeleton),
            direction.riders.orEmpty().toList(),
            checkNotNull(direction.ground),
            end = position.end,
            upright = position.upright,
            contrast = checkNotNull(direction.contrast)
        )
    }

    @Test
    fun `a split with riders against an inset with the other axes equal counts one axis, not two`() {
        val split = boldPaint.copy(riders = listOf(RiderFamily.BANDS), ground = GroundClass.LIGHT, contrast = TypeContrast.WORD)
        val inset = split.copy(style = Style.EDITORIAL, skeleton = Skeleton.INSET_FRAMED, riders = emptyList())
        val cast = castCells(CastAnswer(listOf(split, inset)), castRules(count = 2))

        assertFalse(cast.picks[1].byModel)
        assertTrue("fewer than two of the five axes" in cast.notes.single())
    }

    @Test
    fun `a cell one axis from an earlier design is replaced, and one that is a different design is kept`() {
        val earlierCell = DirectionCell(
            skeleton = Skeleton.SPLIT_STRAIGHT,
            riders = setOf(RiderFamily.PAINT),
            ground = GroundClass.DARK,
            position = PhotoPosition(LineEnd.END, UprightSide.TOP),
            contrast = TypeContrast.FACE
        )
        val rules = castRules(count = 1, earlier = listOf(EarlierDesign(CandidateCell(Style.BOLD, earlierCell))))
        val near = boldPaint.copy(end = LineEnd.END, ground = GroundClass.LIGHT)
        val far = boldPaint.copy(end = LineEnd.END, skeleton = Skeleton.SPLIT_DIAGONAL, ground = GroundClass.LIGHT)

        val refused = castCells(CastAnswer(listOf(near)), rules)

        assertFalse(refused.picks.single().byModel)
        val fewer = "in fewer than two of the five axes, or in none of skeleton, riders and ground"
        val clause = "it differs from design 1 already made for this campaign $fewer"

        assertEquals("The studio chose the system of layout 1 itself, because $clause.", refused.notes.single())
        assertTrue(castCells(CastAnswer(listOf(far)), rules).picks.single().byModel)
    }

    @Test
    fun `riders written for an inset or a full photograph are not assigned and the cell is kept`() {
        val rounds = listOf(RiderFamily.ROUNDS)
        val inset = castCell(Style.ORGANIC, Skeleton.INSET_ROUND, rounds, GroundClass.LIGHT, contrast = TypeContrast.LINE)
        val full = photoTinted.copy(riders = listOf(RiderFamily.PAINT))
        val cast = castCells(CastAnswer(listOf(inset)), castRules(count = 1))
        val fullCast = castCells(CastAnswer(listOf(full)), castRules(count = 1))

        assertTrue(cast.picks.single().byModel)
        assertNull(cast.picks.single().cell.cell.riders)
        assertNull(fullCast.picks.single().cell.cell.riders)
    }

    @Test
    fun `missing cells are filled by the studio and extra cells are ignored`() {
        val short = castCells(CastAnswer(listOf(boldPaint)), castRules())

        assertEquals(listOf(true, false, false), short.picks.map { it.byModel })
        assertEquals(2, short.notes.size)
        assertTrue(short.notes.all { "the answer has no cell for it" in it })

        val long = castCells(CastAnswer(validCast.cells + boldPaint), castRules())

        assertEquals(3, long.picks.size)
        assertTrue(long.picks.all { it.byModel })
    }

    @Test
    fun `a reason is folded to one line and cut`() {
        val long = boldPaint.copy(reason = "  word\n\nword\t" + "x".repeat(MAX_CAST_REASON * 2))
        val reason = castCells(CastAnswer(listOf(long)), castRules(count = 1)).picks.single().reason

        assertNotNull(reason)
        assertTrue(reason.startsWith("word word xxx"))
        assertEquals(MAX_CAST_REASON, reason.length)
        assertNull(castCells(CastAnswer(listOf(boldPaint.copy(reason = " \n "))), castRules(count = 1)).picks.single().reason)
    }

    @Test
    fun `the studio's cast is exactly the cells of cellsFor, and a note says why`() {
        val cast = studioCast(castRules(), "the call failed")

        assertEquals(cellsFor(3, null, null, 0, emptySet(), lightSurface, defaulted = false), cast.picks.map { it.cell })
        assertTrue(cast.picks.none { it.byModel })
        assertEquals(listOf("The studio chose the systems of the 3 layouts itself, because the call failed."), cast.notes)
        assertEquals(
            listOf("The studio chose the system of the layout itself, because the call failed."),
            studioCast(castRules(count = 1), "the call failed").notes
        )
    }

    @Test
    fun `the studio's own cast is seeded by the campaign, so another offset gives another cast and the same id the same cast`() {
        val ids = (1..40).map { "campaign-$it" }
        val first = ids.first()
        val other = ids.first { campaignOffsetOf(it) != campaignOffsetOf(first) && campaignOffsetOf(it) % 2 != campaignOffsetOf(first) % 2 }
        val cast = studioCast(castRules(campaignId = first), "x").picks.map { it.cell }

        assertEquals(cast, studioCast(castRules(campaignId = first), "x").picks.map { it.cell })
        assertEquals(first.hashCode().mod(6), campaignOffsetOf(first))
        assertEquals(cellsFor(3, null, null, campaignOffsetOf(first), emptySet(), lightSurface, defaulted = false), cast)
        assertNotEquals(cast, studioCast(castRules(campaignId = other), "x").picks.map { it.cell })
        assertNotEquals(cast.map { it.style }, studioCast(castRules(campaignId = other), "x").picks.map { it.cell.style })
        assertTrue(ids.all { campaignOffsetOf(it) in 0 until Style.entries.size })
    }

    @Test
    fun `the replacement cells of a refused place are seeded by the campaign too`() {
        val ids = (1..40).map { "campaign-$it" }
        val offset0 = ids.first { campaignOffsetOf(it) == 0 }
        val offset1 = ids.first { campaignOffsetOf(it) == 1 }
        val none = CastAnswer(emptyList())

        assertNotEquals(
            castCells(none, castRules(campaignId = offset0)).picks.map { it.cell },
            castCells(none, castRules(campaignId = offset1)).picks.map { it.cell }
        )
        assertEquals(
            cellsFor(3, null, null, 1, emptySet(), lightSurface, defaulted = false)[0],
            castCells(none, castRules(campaignId = offset1)).picks[0].cell
        )
    }

    @Test
    fun `every result keeps to the grids, has distinct styles when none is asked, and differs pairwise`() {
        val answers = listOf<(CastRules) -> CastAnswer>(
            { rules -> CastAnswer(List(rules.count) { place -> validOf(rules, place) }) },
            { _ -> CastAnswer(List(3) { boldPaint }) },
            { _ -> CastAnswer(List(3) { place -> boldPaint.copy(style = Style.MINIMAL, end = LineEnd.entries[place % 2]) }) },
            { _ -> CastAnswer(List(3) { offGrid }) },
            { _ -> CastAnswer(emptyList()) }
        )
        var checked = 0
        var separated = 0

        for (style in listOf<Style?>(null) + Style.entries) for (density in listOf<Density?>(null) + Density.entries) {
            for (round in 0..3)
                for (count in 1..3)
                    for (answer in answers) {
                        val rules = CastRules(count, style, density, round, lightSurface, campaignId = "campaign-$round", defaulted = false)
                        val cast = castCells(answer(rules), rules)
                        val whole = studioCast(rules, "x").picks.map { it.cell }
                        val label = "style=$style density=$density round=$round count=$count"

                        assertEquals(count, cast.picks.size, label)
                        cast.picks.forEach { assertKeepsToGrid(it.cell, rules, label) }

                        if (style == null && count <= castStyles(rules).size)
                            assertEquals(count, styles(cast).toSet().size, label)

                        // The studio's whole cast is cellsFor's, whose cells some grids cannot separate (minimal in a rich design has one
                        // ground and no skeleton to vary); every other result is held to the rule of a pair.
                        if (cast.picks.map { it.cell } != whole) {
                            for (i in cast.picks.indices)
                                for (j in i + 1 until cast.picks.size) {
                                    assertTrue(differingAxes(cast.picks[i].cell.cell, cast.picks[j].cell.cell) >= 2, label)
                                    assertTrue(differentDesigns(cast.picks[i].cell.cell, cast.picks[j].cell.cell), label)
                                }

                            if (count >= 2)
                                separated++
                        }

                        checked++
                    }
        }

        assertTrue(checked > 1000, "only $checked requests were checked")
        assertTrue(separated > MIN_SEPARATED, "only $separated of $checked results were held to the rule of a pair")
    }

    /** An organic cell with a full photograph, paint riders and a light ground: no value of it is on a grid of the style. */
    private val offGrid =
        castCell(Style.ORGANIC, Skeleton.FULL_TINTED, listOf(RiderFamily.PAINT), GroundClass.LIGHT, contrast = TypeContrast.NONE)

    private fun validOf(rules: CastRules, place: Int): CastCell {
        val style = castStyles(rules)[place % castStyles(rules).size]
        val grid = cellGridOf(style, rules.density, rules.lightRoles)
        val skeleton = grid.skeletons.getOrElse(place) { grid.skeletons.firstOrNull() ?: Skeleton.SPLIT_STRAIGHT }

        return castCell(
            style,
            skeleton,
            grid.riders.getOrElse(place) { emptySet() }.toList(),
            grid.groundsFor(skeleton).getOrElse(place) { GroundClass.LIGHT },
            end = LineEnd.entries[place % 2],
            contrast = grid.contrasts.getOrElse(place) { TypeContrast.NONE }
        )
    }

    private fun assertKeepsToGrid(pick: CandidateCell, rules: CastRules, label: String) {
        val grid = cellGridOf(pick.style, rules.density, rules.lightRoles)
        val cell = pick.cell

        cell.skeleton?.let { assertTrue(it in grid.skeletons, "skeleton $it of $label") }
        cell.riders?.let { assertTrue(it in grid.riders && cell.skeleton in splitSkeletons, "riders $it of $label") }
        cell.ground?.let { assertTrue(it in grid.groundsFor(cell.skeleton), "ground $it of $label") }
        cell.position?.let { assertTrue(it in grid.positions, "position $it of $label") }
        cell.contrast?.let { assertTrue(it in grid.contrasts, "contrast $it of $label") }
    }
}
