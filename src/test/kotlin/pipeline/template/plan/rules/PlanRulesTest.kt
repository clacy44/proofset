package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.word
import io.github.clacy44.creative.pipeline.template.plan.compiler.goodPlanFiles
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LegalBlock
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** One failing plan for each rule of PlanRules.kt, each asserting the exact sentence; plus the plans that pass. */
class PlanRulesTest {
    private val nameAllowed = "use 3 to 32 letters, digits, spaces, apostrophes, ampersands and hyphens, beginning with a letter or a digit"

    private fun problems(plan: LayoutPlan) = checkPlan(plan)

    private fun problems(shape: AspectClass, change: (ShapeLayout) -> ShapeLayout) = checkPlan(
        basePlan.withShape(shape, change)
    )

    private fun assertOne(expected: String, actual: List<String>) = assertEquals(listOf(expected), actual)

    @Test
    fun `every good plan passes every check`() {
        for (file in goodPlanFiles)
            assertEquals(emptyList(), checkPlan(readPlan(file)), file)
    }

    @Test
    fun `a name that is too short is refused`() = assertOne("name: has 2 characters; $nameAllowed", problems(basePlan.copy(name = "Ab")))

    @Test
    fun `a name that is too long is refused`() =
        assertOne("name: has 33 characters; $nameAllowed", problems(basePlan.copy(name = "A".repeat(33))))

    @Test
    fun `a name with a path, markup or an opening space is refused`() {
        for (name in listOf("../../x", "<script>", " Split", "Split/Window", "Split\\Window", "Spl\u0000it"))
            assertOne("name: has a character that is not allowed; $nameAllowed", problems(basePlan.copy(name = name)))
    }

    @Test
    fun `an idea that is too long or has a line break is refused`() {
        assertOne(
            "idea: has 121 characters; use at most 120, on one line",
            problems(basePlan.copy(idea = "x".repeat(121)))
        )
        assertOne(
            "idea: has a line break or another control character; use plain text on one line",
            problems(basePlan.copy(idea = "one\ntwo"))
        )
        assertEquals(emptyList(), problems(basePlan.copy(idea = "")))
    }

    @Test
    fun `a number outside its range is refused with the range`() {
        assertOne(
            "square text area x: -1 is too small; use a whole number from 0 to 11",
            problems(AspectClass.SQUARE) { it.copy(text = it.text.copy(area = it.text.area.copy(x = -1))) }
        )
        assertOne(
            "square text area y: 12 is too large; use a whole number from 0 to 11",
            problems(AspectClass.SQUARE) { it.copy(text = it.text.copy(area = it.text.area.copy(y = 12))) }
        )
        assertOne(
            "square text area w: 13 is too large; use a whole number from 1 to 12",
            problems(AspectClass.SQUARE) { it.copy(text = it.text.copy(area = it.text.area.copy(w = 13))) }
        )
        assertOne(
            "square text area h: 0 is too small; use a whole number from 1 to 12",
            problems(AspectClass.SQUARE) { it.copy(text = it.text.copy(area = it.text.area.copy(h = 0))) }
        )
        assertOne(
            "square picture w: 1 is too small; use a whole number from 2 to 18",
            problems(AspectClass.SQUARE) { it.copy(picture = it.picture!!.copy(area = it.picture.area.copy(w = 1))) }
        )
        assertOne(
            "square picture zoom: 200 is too large; use a whole number from 100 to 180",
            problems(AspectClass.SQUARE) { it.copy(picture = it.picture!!.copy(zoom = 200)) }
        )
        assertOne(
            "square panel 1 opacity: 10 is too small; use a whole number from 20 to 100",
            problems(AspectClass.SQUARE) { it.copy(panels = listOf(it.panels[0].copy(opacity = 10), it.panels[1])) }
        )
        assertOne(
            "square badge tilt: 13 is too large; use a whole number from -12 to 12",
            problems(AspectClass.SQUARE) { it.copy(badge = it.badge!!.copy(tilt = 13)) }
        )
        assertOne(
            "square panels: has 7; use at most 6",
            problems(AspectClass.SQUARE) { it.copy(panels = it.panels + it.panels + it.panels + it.panels.take(1)) }
        )
    }

    @Test
    fun `an area that runs off the artboard, or is not on it, is refused`() {
        assertOne(
            "square text area: it runs past the right edge (x 8 + w 6 = 14); keep x + w at 12 or less",
            problems(AspectClass.SQUARE) { it.copy(text = it.text.copy(area = it.text.area.copy(x = 8))) }
        )
        assertOne(
            "square legal area: it runs past the bottom edge (y 10 + h 3 = 13); keep y + h at 12 or less",
            problems(AspectClass.SQUARE) { it.copy(legal = LegalBlock(it.legal.area.copy(h = 3))) }
        )
        assertOne(
            "square picture: only 0 by 12 cells of it are on the artboard; at least 2 by 2 must be",
            problems(AspectClass.SQUARE) { it.copy(picture = it.picture!!.copy(area = Area(-3, 0, 3, 12))) }
        )
        assertOne(
            "square panel 2: only 0 by 12 cells of it are on the artboard; at least 1 by 1 must be",
            problems(AspectClass.SQUARE) { it.copy(panels = listOf(it.panels[0], it.panels[1].copy(area = Area(-6, 0, 6, 12)))) }
        )
    }

    @Test
    fun `a badge on a skyscraper is refused`() =
        assertOne(
            "skyscraper badge: this shape has none; use null",
            problems(AspectClass.SKYSCRAPER) { it.copy(badge = basePlan.layouts.tall.badge) }
        )

    @Test
    fun `a text, legal or button area below the smallest for its shape is refused`() {
        assertOne(
            "tall text area: it is 9 wide and 5 high; use at least 10 wide and 4 high",
            problems(AspectClass.TALL) { it.copy(text = it.text.copy(area = it.text.area.copy(w = 9))) }
        )
        assertOne(
            "skyscraper text area: it is 12 wide and 3 high; use at least 12 wide and 4 high",
            problems(AspectClass.SKYSCRAPER) { it.copy(text = it.text.copy(area = it.text.area.copy(h = 3))) }
        )
        assertOne(
            "square legal area: it is 3 wide and 2 high; use at least 4 wide and 1 high",
            problems(AspectClass.SQUARE) { it.copy(legal = LegalBlock(it.legal.area.copy(w = 3))) }
        )
        assertOne(
            "skyscraper legal area: it is 11 wide and 3 high; use at least 12 wide and 1 high",
            problems(AspectClass.SKYSCRAPER) { it.copy(legal = LegalBlock(it.legal.area.copy(w = 11))) }
        )
        assertOne(
            "square button area: it is 2 wide and 1 high; use at least 3 wide and 1 high",
            problems(AspectClass.SQUARE) { it.copy(button = it.button.copy(area = Area(0, 9, 2, 1))) }
        )
    }

    @Test
    fun `text, legal, button and badge areas that share a cell are refused`() {
        assertOne(
            "square text area and legal area: they share cells; move one so that no cell is in both",
            problems(AspectClass.SQUARE) { it.copy(legal = LegalBlock(it.legal.area.copy(y = 8))) }
        )
        assertOne(
            "square text area and button area: they share cells; move one so that no cell is in both",
            problems(AspectClass.SQUARE) { it.copy(button = it.button.copy(area = Area(0, 8, 4, 1))) }
        )
        assertOne(
            "square button area and legal area: they share cells; move one so that no cell is in both",
            problems(AspectClass.SQUARE) { it.copy(button = it.button.copy(area = Area(0, 9, 4, 2))) }
        )
        assertOne(
            "square badge area and text area: they share cells; move the badge so that it covers none of them",
            problems(AspectClass.SQUARE) { it.copy(badge = it.badge!!.copy(area = Area(4, 3, 2, 2))) }
        )
    }

    @Test
    fun `words on the picture, or on a panel that is partial or secondary, are refused, and a device or a see-through panel under them is measured, not refused`() {
        val textAndLegal = { what: String -> listOf("square text area: $what", "square legal area: $what") }
        assertEquals(
            textAndLegal("it sits on the picture; move it, or put an opaque panel over the picture behind it"),
            problems(AspectClass.SQUARE) { it.copy(picture = it.picture!!.copy(area = Area(0, 0, 12, 12))) }
        )
        assertEquals(
            textAndLegal("panel 2 crosses it; the panel must cover all of the area or none of it: widen it to hold the whole area, or slide it along its edge until it clears the area; leave it out only as a last resort"),
            problems(AspectClass.SQUARE) { it.copy(panels = listOf(it.panels[0], it.panels[1].copy(area = Area(4, 0, 3, 12)))) }
        )
        // The two refusals that cell geometry used to make for a device or a see-through panel are the proof's now
        // (WordsGround.kt): the rules let the words lie there and name the ground the words take their color from.
        assertEquals(emptyList(), problems(AspectClass.SQUARE) { it.copy(panels = listOf(it.panels[0].copy(shape = PanelShape.ELLIPSE), it.panels[1])) })
        assertEquals(emptyList(), problems(AspectClass.SQUARE) { it.copy(panels = listOf(it.panels[0].copy(opacity = 80), it.panels[1])) })
        val square = checkNotNull(basePlan.layouts[AspectClass.SQUARE])
        val ground = assertIs<Under.Color>(underArea("square", "text area", square.copy(panels = listOf(square.panels[1])), square.text.area)).role

        for (panel in listOf(square.panels[0].copy(shape = PanelShape.ELLIPSE), square.panels[0].copy(opacity = 80))) {
            val measured = underArea("square", "text area", square.copy(panels = listOf(panel, square.panels[1])), square.text.area)
            assertEquals(ground, assertIs<Under.Measured>(measured, panel.toString()).role, "the words take the color of what is under the device")
        }

        assertEquals(
            textAndLegal("panel 1 behind it is secondary, which has no text color; use primary, accent, surface or ink"),
            problems(AspectClass.SQUARE) { it.copy(panels = listOf(it.panels[0].copy(color = Role.SECONDARY), it.panels[1])) }
        )
        assertEquals(
            textAndLegal(
                "the background behind it is secondary, which has no text color; use primary, accent, surface or ink"
            ),
            problems(AspectClass.SQUARE) { it.copy(background = Role.SECONDARY, panels = listOf(it.panels[1])) }
        )
        assertEquals(emptyList(), problems(AspectClass.SQUARE) { it.copy(panels = listOf(it.panels[0].copy(shape = PanelShape.ROUNDED), it.panels[1])) })
    }

    @Test
    fun `a button in the color it sits on is refused`() {
        assertOne(
            "square button: its color, primary, is the color it sits on; use the other color",
            problems(AspectClass.SQUARE) { it.copy(button = it.button.copy(color = FillRole.PRIMARY)) }
        )
        assertOne(
            "square button: its color, accent, is the color it sits on; use the other color",
            problems(AspectClass.SQUARE) { it.copy(panels = listOf(it.panels[0].copy(color = Role.ACCENT), it.panels[1])) }
        )
    }

    @Test
    fun `opaque panels over more than half of the picture are refused`() =
        assertOne(
            "square picture: opaque panels over it cover 65 percent of it; keep that to 50 or less",
            problems(AspectClass.SQUARE) { it.copy(panels = it.panels + Panel(PanelShape.RECT, Area(6, 0, 6, 7), Role.PRIMARY, 100, true)) }
        )

    @Test
    fun `panels over the picture that are see-through do not count against it`() =
        assertEquals(emptyList(), problems(AspectClass.SQUARE) { it.copy(panels = it.panels + Panel(PanelShape.RECT, Area(6, 0, 6, 12), Role.PRIMARY, 60, true)) })

    @Test
    fun `a layout with no picture has none of the picture's problems`() =
        assertEquals(
        emptyList(),
        problems(AspectClass.SQUARE) { it.copy(picture = null) }
    )

    @Test
    fun `the checks run in order, so no later check runs on a plan whose numbers are out of range`() {
        val plan = basePlan.copy(name = "Ab").withShape(AspectClass.SQUARE) { it.copy(text = it.text.copy(area = Area(0, 3, 13, 1)), legal = LegalBlock(Area(0, 3, 1, 1))) }
        assertEquals(
            listOf(
                "name: has 2 characters; $nameAllowed",
                "square text area w: 13 is too large; use a whole number from 1 to 12"
            ),
            problems(plan)
        )
    }

    @Test
    fun `at most thirty sentences are given`() {
        val plan = planShapes.fold(basePlan) { acc, shape -> acc.withShape(shape) { it.copy(text = it.text.copy(area = Area(-1, -1, 0, 0)), legal = LegalBlock(Area(-1, -1, 0, 0))) } }
        assertEquals(MAX_PLAN_PROBLEMS, problems(plan).size)
        assertEquals("skyscraper text area x: -1 is too small; use a whole number from 0 to 11", problems(plan).first())
    }

    @Test
    fun `a circle or a ring behind the words, the legal line or a button's own area is let through like an oval, and the proof measures the ground under the words`() {
        for (shape in listOf(PanelShape.CIRCLE, PanelShape.RING))
            assertEquals(
                emptyList(),
                problems(AspectClass.SQUARE) { it.copy(panels = listOf(it.panels[0].copy(shape = shape), it.panels[1])) },
                shape.name
            )
    }

    @Test
    fun `a ring over the picture is a line and does not cover it, and a circle of the same area does`() {
        val whole = Area(6, 0, 6, 12)
        assertEquals(emptyList(), problems(AspectClass.SQUARE) { it.copy(panels = it.panels + Panel(PanelShape.RING, whole, Role.PRIMARY, 100, true)) })
        assertOne(
            "square picture: opaque panels over it cover 100 percent of it; keep that to 50 or less",
            problems(AspectClass.SQUARE) { it.copy(panels = it.panels + Panel(PanelShape.CIRCLE, whole, Role.PRIMARY, 100, true)) }
        )
    }

    @Test
    fun `a circle window is counted against the window it draws and not against its whole area`() {
        val middle = Panel(PanelShape.RECT, Area(0, 3, 12, 6), Role.PRIMARY, 100, true)

        fun coverSentences(mask: PictureMask) = problems(AspectClass.TALL) {
            it.copy(panels = listOf(middle), picture = it.picture!!.copy(area = Area(0, 0, 12, 12), mask = mask))
        }.filter { " picture: " in it }

        assertEquals(emptyList(), coverSentences(PictureMask.NONE))
        assertEquals(emptyList(), coverSentences(PictureMask.ARCH_OUTLINED))
        val expected = "tall picture: opaque panels over it cover 88 percent of it; keep that to 50 or less"
        assertEquals(listOf(expected), coverSentences(PictureMask.CIRCLE))
        assertEquals(listOf(expected), coverSentences(PictureMask.CIRCLE_OUTLINED))
    }

    @Test
    fun `the new words are accepted where the old ones are, on every shape`() {
        val plan = planShapes.fold(basePlan) { acc, shape ->
            acc.withShape(shape) { it.copy(picture = it.picture!!.copy(mask = PictureMask.ARCH_OUTLINED)) }
        }
        assertEquals(emptyList(), checkPlan(plan))
        val withCircle = planShapes.fold(basePlan) { acc, shape ->
            acc.withShape(shape) { it.copy(picture = it.picture!!.copy(mask = PictureMask.CIRCLE)) }
        }.withShape(AspectClass.SQUARE) { it.copy(panels = it.panels + Panel(PanelShape.RING, Area(7, 0, 4, 6), Role.PRIMARY, 100, true)) }
        assertEquals(emptyList(), checkPlan(withCircle))
    }

    // ---- the texture marks and the leans ----

    private val markWords = listOf(
        PanelShape.DOTS,
        PanelShape.HATCH,
        PanelShape.PERFORATION,
        PanelShape.BARCODE,
        PanelShape.RAYS,
        PanelShape.RULE,
        PanelShape.CORNER_MARKS,
        PanelShape.CHEVRONS
    )

    @Test
    fun `a mark across the words, the legal line and the picture is accepted, where a plain panel across them is refused and a device across them is left to the proof`() {
        // The square's words lie in the left half over its first panel, and its picture is the right half.
        val across = markWords.map { Panel(it, Area(0, 3, 12, 9), Role.SECONDARY, 100, false) }
        assertEquals(emptyList(), problems(AspectClass.SQUARE) { it.copy(panels = it.panels + across.take(MAX_PANELS - it.panels.size)) })
        assertEquals(
            emptyList(),
            problems(AspectClass.SQUARE) {
                it.copy(
                    panels = it.panels + across.asSequence()
                        .drop(4)
                        .take(MAX_PANELS - it.panels.size)
                        .map { p -> p.copy(overPicture = true) }
                        .toList()
                )
            }
        )
        assertEquals(emptyList(), problems(AspectClass.SQUARE) { it.copy(panels = it.panels + Panel(PanelShape.HATCH, Area(4, 3, 4, 6), Role.SECONDARY, 100, false)) }, "a mark that crosses the edge of the words")
        val crossing = problems(AspectClass.SQUARE) { it.copy(panels = it.panels + Panel(PanelShape.RECT, Area(4, 3, 4, 6), Role.SECONDARY, 100, false)) }
        assertEquals(listOf("square text area: panel 3 crosses it; the panel must cover all of the area or none of it: widen it to hold the whole area, or slide it along its edge until it clears the area; leave it out only as a last resort"), crossing, "the control: a rect across the same cells is refused")
        val triangle = problems(AspectClass.SQUARE) { it.copy(panels = it.panels + Panel(PanelShape.TRIANGLE, Area(0, 3, 6, 6), Role.SECONDARY, 100, false)) }
        assertEquals(emptyList(), triangle, "a triangle over all of them is measured on the built document, not refused")
    }

    @Test
    fun `a mark is never what the words sit on, whatever its opacity or color, and does not change what they sit on`() {
        for (word in markWords)
            for ((opacity, color) in listOf(100 to Role.PRIMARY, 30 to Role.ACCENT, 100 to Role.SECONDARY)) {
                val layout = checkNotNull(basePlan.layouts[AspectClass.SQUARE])
                val marked = layout.copy(panels = layout.panels + Panel(word, layout.text.area, color, opacity, false))
                val under = underArea("square", "text area", marked, marked.text.area)
                assertEquals(Role.PRIMARY, assertIs<Under.Color>(under, "${word.word} $opacity $color").role)
            }
    }

    @Test
    fun `a lean across the words is let through as a band is, and a lean too flat for the design's angle is refused with the rows it needs`() {
        for (word in listOf(PanelShape.LEAN_RIGHT, PanelShape.LEAN_LEFT)) {
            assertEquals(
                emptyList(),
                problems(AspectClass.SQUARE) { it.copy(panels = it.panels + Panel(word, Area(0, 3, 6, 6), Role.SECONDARY, 100, false)) },
                word.word
            )
            assertEquals(
                emptyList(),
                problems(AspectClass.SQUARE) { it.copy(panels = it.panels + Panel(word, Area(4, 3, 4, 6), Role.SECONDARY, 100, false)) },
                word.word
            )
            assertEquals(
                listOf("square panel 3: a ${word.word} 6 cells wide needs at least 3 rows at the design's angle; make it at least 3 high or narrower"),
                problems(AspectClass.SQUARE) { it.copy(panels = it.panels + Panel(word, Area(6, 0, 6, 1), Role.SECONDARY, 100, true)) },
                word.word
            )
            assertEquals(emptyList(), problems(AspectClass.SQUARE) { it.copy(panels = it.panels + Panel(word, Area(0, 0, 6, 3), Role.SECONDARY, 100, false)) }, "a lean on free cells")
        }
    }

    @Test
    fun `marks over the picture add nothing to what covers it, and the cover of other panels is still refused`() {
        val marksOverPicture = markWords.take(MAX_PANELS - 2).map { Panel(it, Area(6, 0, 6, 12), Role.PRIMARY, 100, true) }
        assertEquals(emptyList(), problems(AspectClass.SQUARE) { it.copy(panels = it.panels + marksOverPicture.take(MAX_PANELS - it.panels.size)) }, "four marks over the whole picture")
        assertOne(
            "square picture: opaque panels over it cover 65 percent of it; keep that to 50 or less",
            problems(AspectClass.SQUARE) { it.copy(panels = it.panels + Panel(PanelShape.RECT, Area(6, 0, 6, 7), Role.PRIMARY, 100, true) + marksOverPicture.take(MAX_PANELS - it.panels.size - 1)) }
        )
        assertOne(
            "square picture: opaque panels over it cover 65 percent of it; keep that to 50 or less",
            problems(AspectClass.SQUARE) { it.copy(panels = listOf(it.panels[0], it.panels[1], Panel(PanelShape.RECT, Area(6, 0, 6, 7), Role.PRIMARY, 100, true))) }
        )
        assertOne(
            "square picture: opaque panels over it cover 100 percent of it; keep that to 50 or less", // a lean counts by its whole area, as a band does
            problems(AspectClass.SQUARE) { it.copy(panels = it.panels + Panel(PanelShape.LEAN_RIGHT, Area(6, 0, 6, 12), Role.PRIMARY, 100, true)) }
        )
    }
}
