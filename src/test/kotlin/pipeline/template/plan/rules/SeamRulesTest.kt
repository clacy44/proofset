package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.Rider
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderSide
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.Seam
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val CALM_ROUND = "src/main/resources/layouts/systems/calm-round.json"

/**
 * What a plan may say about a seam and its riders (SeamRules.kt): the sentences each refusal gives, what passes, and that
 * a shape with neither is never spoken of. The example plan's square has its picture on the right half (one inner edge,
 * the left one), so a seam fits it.
 */
class SeamRulesTest {
    private fun band(
        side: RiderSide = RiderSide.PHOTO,
        at: Int = 50,
        length: Int = 100,
        opacity: Int = 100
    ) = Rider(
        kind = RiderKind.BAND,
        side = side,
        color = Role.ACCENT,
        at = at,
        length = length,
        opacity = opacity
    )

    private fun rider(kind: RiderKind, side: RiderSide) = Rider(kind, side, Role.ACCENT)

    private fun problemsOf(
        shape: AspectClass = AspectClass.SQUARE,
        plan: LayoutPlan = basePlan,
        change: (ShapeLayout) -> ShapeLayout
    ): List<String> = checkPlan(plan.withShape(shape, change))

    /** The sentences about a seam or a rider of the square, which are the only ones these tests read. */
    private fun seamSentences(problems: List<String>): List<String> = problems.filter {
        it.startsWith("square seam") || it.startsWith("square rider")
    }

    private fun refusedWith(sentence: String, change: (ShapeLayout) -> ShapeLayout) {
        val problems = problemsOf(change = change)
        assertTrue(sentence in problems, "$sentence\n${problems.joinToString("\n")}")
    }

    @Test
    fun `the example plan passes, and so does a plan that gives its square every kind of seam and each kind of rider on each of its sides`() {
        assertEquals(emptyList(), checkPlan(basePlan))

        for (shape in SeamShape.entries) {
            val seam = Seam(shape, lean = if (shape == SeamShape.DIAGONAL) 24 else 0)

            for ((kind, sides) in sidesOfKind)
                for (side in sides)
                    assertEquals(emptyList(), problemsOf { it.copy(seam = seam, riders = listOf(rider(kind, side))) }, "$shape $kind $side")
        }
    }

    @Test
    fun `every lean of 6 to 36 in steps of 6 passes on a diagonal seam, and any other is refused with the list`() {
        for (lean in SEAM_LEANS)
            assertEquals(emptyList(), problemsOf { it.copy(seam = Seam(SeamShape.DIAGONAL, lean = lean)) }, "lean $lean")

        for (lean in listOf(0, 5, 20, 37, 60))
            refusedWith("square seam lean: $lean is not allowed on a diagonal seam; use one of 6, 12, 18, 24, 30, 36") {
                it.copy(seam = Seam(SeamShape.DIAGONAL, lean = lean))
            }
    }

    @Test
    fun `a straight seam and an arc seam take no lean`() {
        refusedWith("square seam lean: 12 is not allowed on a straight seam; use 0, or make the seam diagonal") {
            it.copy(seam = Seam(SeamShape.STRAIGHT, lean = 12))
        }
        refusedWith("square seam lean: 24 is not allowed on an arc seam; use 0, or make the seam diagonal") {
            it.copy(seam = Seam(SeamShape.ARC, lean = 24))
        }
    }

    @Test
    fun `a seam is refused on a shape with no picture, with the sentence for the seam or, with none, for the riders`() {
        val none = "this shape has no picture to lay it on; give the shape a picture, or leave the seam and the riders out"
        refusedWith("square seam: $none") { it.copy(picture = null, seam = Seam(SeamShape.STRAIGHT)) }
        refusedWith("square riders: $none") { it.copy(picture = null, riders = listOf(rider(RiderKind.SWATH, RiderSide.ACROSS))) }
    }

    @Test
    fun `a picture with a mask has no seam, because its edge is its mask`() {
        for (mask in PictureMask.entries.filter { it != PictureMask.NONE }) {
            val word = PictureMask.serializer().descriptor.getElementName(mask.ordinal)
            refusedWith("square seam: the picture's mask is $word and a masked window's edge is its mask; use the mask none") {
                it.copy(picture = it.picture?.copy(mask = mask), seam = Seam(SeamShape.STRAIGHT))
            }
        }
    }

    @Test
    fun `a picture that reaches all four sides, has more than two inner edges or two that do not face gives no seam`() {
        refusedWith(
            "square seam: the picture reaches all four sides of the artboard, so it has no edge to lay it on; keep one side of the picture inside the artboard"
        ) { it.copy(picture = it.picture?.copy(area = Area(0, 0, 12, 12)), seam = Seam(SeamShape.STRAIGHT)) }

        val others = "a seam lies on one, or on two that face each other, so let the picture reach the artboard's border on the others"
        refusedWith("square seam: the picture has 4 inner edges (left, right, top, bottom); $others") {
            it.copy(picture = it.picture?.copy(area = Area(2, 2, 8, 8)), seam = Seam(SeamShape.STRAIGHT))
        }
        refusedWith("square seam: the picture has 2 inner edges (left, top); $others") {
            it.copy(picture = it.picture?.copy(area = Area(2, 2, 10, 10)), seam = Seam(SeamShape.STRAIGHT))
        }
        refusedWith("square riders: the picture has 3 inner edges (left, right, top); $others") {
            it.copy(picture = it.picture?.copy(area = Area(2, 2, 8, 10)), riders = listOf(rider(RiderKind.SWATH, RiderSide.ACROSS)))
        }
    }

    @Test
    fun `a picture with one inner edge on any side, or two that face each other, takes a seam`() {
        val areas = listOf(Area(6, 0, 6, 12), Area(0, 0, 6, 12), Area(0, 0, 12, 6), Area(0, 6, 12, 6), Area(3, 0, 6, 12), Area(0, 3, 12, 6))

        for (area in areas) {
            val problems = problemsOf { it.copy(picture = it.picture?.copy(area = area), seam = Seam(SeamShape.STRAIGHT)) }
            assertEquals(emptyList(), seamSentences(problems), area.toString())
        }
    }

    @Test
    fun `a rider on a side its kind does not take is refused, naming the sides it takes`() {
        refusedWith("square rider 1 side: a ghost may lie on photo or ground, not across") {
            it.copy(seam = Seam(SeamShape.STRAIGHT), riders = listOf(rider(RiderKind.GHOST, RiderSide.ACROSS)))
        }
        refusedWith("square rider 2 side: an echo may lie on ground or photo, not across") {
            it.copy(seam = Seam(SeamShape.STRAIGHT), riders = listOf(band(), rider(RiderKind.ECHO, RiderSide.ACROSS)))
        }
        refusedWith("square rider 1 side: an outline may lie on across, not ground") {
            it.copy(seam = Seam(SeamShape.STRAIGHT), riders = listOf(rider(RiderKind.OUTLINE, RiderSide.GROUND)))
        }
        refusedWith("square rider 1 side: a swath may lie on across or photo or corner, not ground") {
            it.copy(riders = listOf(rider(RiderKind.SWATH, RiderSide.GROUND)))
        }
        refusedWith("square rider 1 side: dots may lie on ground or photo or corner, not across") {
            it.copy(riders = listOf(rider(RiderKind.DOTS, RiderSide.ACROSS)))
        }
    }

    @Test
    fun `a band, a ghost, an outline and an echo need the shape to have a seam, and a swath and dots do not`() {
        val needs = "needs a seam and this shape has none; give the shape a seam (a straight one will do), or use a swath or dots"
        refusedWith("square rider 1 kind: a band $needs") { it.copy(riders = listOf(band())) }
        refusedWith("square rider 1 kind: a ghost $needs") { it.copy(riders = listOf(rider(RiderKind.GHOST, RiderSide.PHOTO))) }
        refusedWith("square rider 1 kind: an outline $needs") { it.copy(riders = listOf(rider(RiderKind.OUTLINE, RiderSide.ACROSS))) }
        refusedWith("square rider 1 kind: an echo $needs") { it.copy(riders = listOf(rider(RiderKind.ECHO, RiderSide.GROUND))) }

        val free = problemsOf { it.copy(riders = listOf(rider(RiderKind.SWATH, RiderSide.ACROSS), rider(RiderKind.DOTS, RiderSide.GROUND))) }
        assertEquals(emptyList(), seamSentences(free))
    }

    @Test
    fun `at most three riders ride, and the place, the length and the opacity of each keep to their ranges`() {
        val seam = Seam(SeamShape.STRAIGHT)
        refusedWith("square riders: has 4; use at most 3") { it.copy(seam = seam, riders = List(4) { band() }) }
        assertEquals(emptyList(), seamSentences(problemsOf { it.copy(seam = seam, riders = List(3) { band() }) }))

        refusedWith("square rider 1 at: 101 is too large; use a whole number from 0 to 100") { it.copy(seam = seam, riders = listOf(band(at = 101))) }
        refusedWith("square rider 1 at: -1 is too small; use a whole number from 0 to 100") { it.copy(seam = seam, riders = listOf(band(at = -1))) }
        refusedWith("square rider 2 length: 19 is too small; use a whole number from 20 to 100") {
            it.copy(seam = seam, riders = listOf(band(), band(length = 19)))
        }
        refusedWith("square rider 1 length: 101 is too large; use a whole number from 20 to 100") { it.copy(seam = seam, riders = listOf(band(length = 101))) }
        refusedWith("square rider 1 opacity: 19 is too small; use a whole number from 20 to 100") { it.copy(seam = seam, riders = listOf(band(opacity = 19))) }
        refusedWith("square rider 3 opacity: 101 is too large; use a whole number from 20 to 100") {
            it.copy(seam = seam, riders = listOf(band(), band(), band(opacity = 101)))
        }
        assertEquals(emptyList(), seamSentences(problemsOf { it.copy(seam = seam, riders = listOf(band(at = 0, length = 20, opacity = 20), band(at = 100))) }))
    }

    @Test
    fun `a list of riders far past the limit is refused once and its entries are not walked`() {
        val problems = seamSentences(problemsOf { it.copy(seam = Seam(SeamShape.STRAIGHT), riders = List(5000) { band(at = 500) }) })
        assertEquals(1 + 3, problems.size, problems.toString())
        assertEquals("square riders: has 5000; use at most 3", problems.first())
    }

    /** The sentences about the disc: the circle button that rides the seam, in the shape [shape] of the calm round plan. */
    private fun discSentences(shape: AspectClass, change: (ShapeLayout) -> ShapeLayout): List<String> = checkPlan(
        readPlan(CALM_ROUND).withShape(shape, change)
    ).filter { "disc on the seam" in it || "rides the seam" in it || it.startsWith("${shape.word} seam") }

    @Test
    fun `a circle button that rides the seam must share cells with the first inner edge of the picture`() {
        val calm = readPlan(CALM_ROUND)
        val seam = Seam(SeamShape.STRAIGHT)

        // The landscape's picture is its left half, so its inner edge is the right one, at the line of column 6; a button
        // two rows high keeps to a fifth of the short side.
        assertEquals(emptyList(), discSentences(AspectClass.LANDSCAPE) { it.copy(seam = seam, button = it.button.copy(area = Area(4, 9, 3, 2))) })

        val away = "landscape button: its circle rides the seam and its area shares no cell with the picture's right edge; move its area so that it lies on that edge"
        val moved = discSentences(AspectClass.LANDSCAPE) { it.copy(seam = seam, button = it.button.copy(area = Area(0, 9, 3, 2))) }
        assertEquals(listOf(away), moved)

        // The same button on a plan with no seam is the calm round plan as it is: no one asks it to ride anything.
        val free = discSentences(AspectClass.LANDSCAPE) { it.copy(button = it.button.copy(area = Area(0, 9, 3, 2))) }
        assertEquals(emptyList(), free)
        assertEquals(emptyList(), checkPlan(calm))
    }

    @Test
    fun `a disc on the seam is at most a fifth of the short side, at the nominal format of its shape`() {
        val seam = Seam(SeamShape.STRAIGHT)
        val fifth = "landscape button: a disc on the seam is at most a fifth of the short side"
        val big = discSentences(AspectClass.LANDSCAPE) { it.copy(seam = seam) }
        assertEquals(listOf(fifth), big)

        // Two rows of twelve are a sixth of the unit; three are a quarter.
        assertEquals(emptyList(), discSentences(AspectClass.LANDSCAPE) { it.copy(seam = seam, button = it.button.copy(area = Area(4, 9, 3, 2))) })
        assertEquals(listOf(fifth), discSentences(AspectClass.LANDSCAPE) { it.copy(seam = seam, button = it.button.copy(area = Area(4, 8, 3, 3))) })
    }

    @Test
    fun `a disc of two rows fits the portrait, whose 225 pixels are within DISC_MAX_SIZE of its 1080, and one of three rows does not`() {
        val seam = Seam(SeamShape.STRAIGHT)
        val fifth = "portrait button: a disc on the seam is at most a fifth of the short side"

        fun sizeSentences(rows: Int) = discSentences(AspectClass.PORTRAIT) {
            it.copy(seam = seam, button = it.button.copy(area = Area(4, 5, 3, rows)))
        }.filter { "at most" in it }

        assertEquals(emptyList(), sizeSentences(2))
        assertEquals(listOf(fifth), sizeSentences(3))
    }

    @Test
    fun `a disc on the seam is refused in a class that has no size with a unit of 480 pixels, with the sentence that says to place it in the column`() {
        val column = "button: no size of this class is large enough for a disc on the seam; place it in the column"
        val seam = Seam(SeamShape.STRAIGHT)
        assertTrue("skyscraper $column" in discSentences(AspectClass.SKYSCRAPER) { it.copy(seam = seam) })

        val calm = readPlan(CALM_ROUND)
        val disc = calm.layouts.landscape.let { it.copy(seam = seam, button = it.button.copy(area = Area(4, 9, 4, 2))) }
        val problems = checkPlan(calm.copy(layouts = calm.layouts.copy(wide = disc, strip = disc)))
        assertTrue("strip $column" in problems, problems.toString())

        // The wide class holds a 1920 by 640 size, the landscape one of 628 pixels and the tall class the story, which is
        // 1080 wide: none is refused for want of a large size.
        assertEquals(emptyList(), problems.filter { it.startsWith("wide button") })

        for (shape in listOf(AspectClass.LANDSCAPE, AspectClass.SQUARE, AspectClass.PORTRAIT, AspectClass.TALL))
            assertEquals(emptyList(), discSentences(shape) { it.copy(seam = seam) }.filter { "no size of this class" in it }, shape.name)
    }

    @Test
    fun `a seam or riders on the wide or the strip a plan writes are checked like those of the five shapes`() {
        val wide = basePlan.layouts.landscape.copy(picture = null, seam = Seam(SeamShape.STRAIGHT))
        val strip = basePlan.layouts.landscape.copy(riders = listOf(band()), seam = null)
        val plan = basePlan.copy(layouts = basePlan.layouts.copy(wide = wide, strip = strip))
        val problems = checkPlan(plan)
        val none = "this shape has no picture to lay it on; give the shape a picture, or leave the seam and the riders out"
        assertTrue("wide seam: $none" in problems, problems.toString())
        assertTrue("strip rider 1 kind: a band needs a seam and this shape has none; give the shape a seam (a straight one will do), or use a swath or dots" in problems, problems.toString())
    }

    @Test
    fun `no plan on file has a seam or a rider, so none of these sentences is ever given to one`() {
        for (file in listOf("src/main/resources/layouts/example-plan.json", CALM_ROUND)) {
            val problems = checkPlan(readPlan(file))
            assertEquals(emptyList(), problems.filter { " seam" in it || " rider" in it }, file)
        }
    }
}
