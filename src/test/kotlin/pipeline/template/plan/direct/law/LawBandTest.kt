package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.referenceDirections
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.TextValign
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** One class of the table of expected bands: the cells the laws write, the band, and the text area at each cell count. */
private class Expected(
    val given: Int,
    val band: IntRange,
    val text: List<Int>
)

private val SKY = AspectClass.SKYSCRAPER
private val TALL = AspectClass.TALL
private val PORTRAIT = AspectClass.PORTRAIT
private val SQUARE = AspectClass.SQUARE
private val LANDSCAPE = AspectClass.LANDSCAPE

/**
 * The band of each of the five classes of the four reference directions with the cells the laws write and the extent of the text
 * area at each cell count of the band, from the smallest: its rows in an upright class and its columns beside the photograph.
 */
private val table: Map<String, Map<AspectClass, Expected>> = mapOf(
    "ref-5-red" to mapOf(
        SKY to Expected(6, 4..7, listOf(7, 6, 5, 4)),
        TALL to Expected(7, 5..7, listOf(6, 5, 4)),
        PORTRAIT to Expected(7, 5..7, listOf(6, 5, 4)),
        SQUARE to Expected(7, 5..7, listOf(7, 6, 5)),
        LANDSCAPE to Expected(7, 5..7, listOf(7, 6, 5))
    ),
    "ref-4-curve" to mapOf(
        SKY to Expected(5, 4..6, listOf(7, 6, 5)),
        TALL to Expected(6, 5..7, listOf(6, 5, 4)),
        PORTRAIT to Expected(6, 5..6, listOf(5, 4)),
        SQUARE to Expected(5, 4..5, listOf(7, 6)),
        LANDSCAPE to Expected(6, 5..6, listOf(6, 5))
    ),
    "ref-3-flash" to mapOf(
        SKY to Expected(5, 4..6, listOf(7, 6, 5)),
        TALL to Expected(6, 5..7, listOf(6, 5, 4)),
        PORTRAIT to Expected(6, 5..7, listOf(6, 5, 4)),
        SQUARE to Expected(6, 5..7, listOf(7, 6, 5)),
        LANDSCAPE to Expected(6, 5..7, listOf(7, 6, 5))
    ),
    "ref-2-navy" to mapOf(
        SKY to Expected(5, 4..6, listOf(6, 5, 4)),
        TALL to Expected(6, 5..6, listOf(5, 4)),
        PORTRAIT to Expected(6, 5..6, listOf(5, 4)),
        SQUARE to Expected(6, 5..7, listOf(7, 6, 5)),
        LANDSCAPE to Expected(6, 5..7, listOf(7, 6, 5))
    )
)

class LawBandTest {
    private fun resolvedOf(file: String): Resolved {
        val answer = referenceDirections.first { it.file == file }.answer

        return resolveSystem(answer.direction, mutableListOf())
    }

    @Test
    fun `the band, the given cells and the text area of every class of the four references are the expected table`() {
        for ((file, classes) in table) {
            val resolved = resolvedOf(file)

            for ((shape, expected) in classes) {
                val where = "$file $shape"
                val cells = assertNotNull(lawCells(shape, resolved), where)

                assertEquals(expected.band, cells.band, where)
                assertEquals(expected.band, lawBand(shape, resolved), where)
                assertEquals(expected.given, cells.given, where)

                val upright = resolved.placementIn(shape).axis == Axis.UPRIGHT
                val sizes = expected.band.map { at ->
                    val area = lawLayoutAt(shape, resolved, at).text.area

                    if (upright) area.h else area.w
                }

                assertEquals(expected.text, sizes, "$where text area per cell count")
            }
        }
    }

    @Test
    fun `the layout at the given cells is the layout the laws write`() {
        for (reference in referenceDirections) {
            val answer = reference.answer
            val resolved = resolvedOf(reference.file)
            val plan = expandDirection(answer.direction, DirectionCampaign(answer.name, answer.idea, PlanType.DIAGONAL)).plan

            for (shape in listOf(SKY, TALL, PORTRAIT, SQUARE, LANDSCAPE)) {
                val cells = assertNotNull(lawCells(shape, resolved), shape.name)
                val written = checkNotNull(plan.layouts[shape])
                val again = lawLayoutAt(shape, resolved, cells.given)

                assertEquals(written.text.area, again.text.area, "${reference.file} $shape words")
                assertEquals(written.picture?.area, again.picture?.area, "${reference.file} $shape photograph")
                assertEquals(written.button.area, again.button.area, "${reference.file} $shape button")
            }
        }
    }

    @Test
    fun `a class the fit does not decide has no band, as the wide, the strip and a full photograph under a scrim`() {
        val navy = resolvedOf("ref-2-navy")
        val scrimmed = Resolved(navy.direction.copy(photo = PhotoDirection(tone = PictureTone.DEEP)), navy.placements)

        assertNull(lawBand(AspectClass.WIDE, navy))
        assertNull(lawBand(AspectClass.STRIP, navy))
        assertEquals(Arrangement.FULL, scrimmed.direction.arrangement)

        for (shape in listOf(SKY, TALL, PORTRAIT)) {
            val scrim = lawLayoutAt(shape, scrimmed, 6).panels.isNotEmpty()

            assertEquals(scrim, lawBand(shape, scrimmed) == null, "$shape has a band exactly when it has no scrim")
        }
    }

    @Test
    fun `the words of an upright split are centered, and an upright full photograph anchors them to the bottom, mirrored to the top at the bottom`() {
        val navy = resolvedOf("ref-2-navy")
        val red = resolvedOf("ref-5-red")
        val atBottom = Resolved(navy.direction.copy(photo = navy.direction.photo.copy(upright = UprightSide.BOTTOM)), navy.placements)

        assertEquals(TextValign.BOTTOM, lawLayoutAt(PORTRAIT, navy, 6).text.valign)
        assertEquals(TextValign.TOP, lawLayoutAt(PORTRAIT, atBottom, 6).text.valign)
        assertEquals(TextValign.MIDDLE, lawLayoutAt(PORTRAIT, red, 7).text.valign)
        assertEquals(TextValign.MIDDLE, lawLayoutAt(LANDSCAPE, navy, 6).text.valign)
        assertEquals(TextValign.MIDDLE, lawLayoutAt(LANDSCAPE, red, 7).text.valign)
    }
}
