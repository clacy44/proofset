package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.Area
import io.github.clacy44.creative.pipeline.template.plan.GRID
import io.github.clacy44.creative.pipeline.template.plan.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.MAX_PICTURE_COVER
import io.github.clacy44.creative.pipeline.template.plan.MIN_COVER_OPACITY
import io.github.clacy44.creative.pipeline.template.plan.Panel
import io.github.clacy44.creative.pipeline.template.plan.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.PlanType
import io.github.clacy44.creative.pipeline.template.plan.Role
import io.github.clacy44.creative.pipeline.template.plan.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.goodPlanFiles
import io.github.clacy44.creative.pipeline.template.plan.compiler.readPlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.planShapes
import io.github.clacy44.creative.pipeline.template.plan.planSystemPrompt
import io.github.clacy44.creative.pipeline.template.plan.word
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The rules about what the logo takes, how far a see-through panel hides the picture and which characters the idea may
 * hold.
 */
class PlanLogoAndCoverRulesTest {
    private fun problems(shape: AspectClass, change: (ShapeLayout) -> ShapeLayout) = checkPlan(
        basePlan.withShape(shape, change)
    )

    private fun logoSentences(problems: List<String>) = problems.filter { " and logo: " in it }

    // The logo.

    @Test
    fun `a text area that ends in the last row of the bottom logo is refused with the cells the logo takes`() {
        val sentences = logoSentences(problems(AspectClass.SQUARE) { it.copy(text = it.text.copy(area = Area(0, 3, 5, 9)), logo = PlanLogo(LogoCorner.BOTTOM_LEFT, LogoSize.LARGE)) })
        assertEquals(
            listOf(
                "square text area and logo: the logo reaches the last row of the area, so the words would have no room under it; " +
                    "the bottom left logo at large size takes x 0 to 4 and y 9 to 11; move the area off those cells or down past them, or move the logo"
            ),
            sentences
        )
    }

    @Test
    fun `a button area of its own that ends in the last row of the logo is refused, and a button that sits in the text column is not`() {
        val base = problems(AspectClass.SQUARE) { it.copy(logo = PlanLogo(LogoCorner.TOP_RIGHT, LogoSize.REGULAR), badge = null, button = it.button.copy(area = Area(9, 0, 3, 1))) }
        assertEquals(
            listOf(
                "square button area and logo: the logo reaches the last row of the area, so the words would have no room under it; " +
                    "the top right logo at regular size takes x 7 to 11 and y 0 to 2; move the area off those cells or down past them, or move the logo"
            ),
            logoSentences(base)
        )
        assertEquals(
            emptyList(),
            logoSentences(
                problems(AspectClass.SQUARE) { it.copy(logo = PlanLogo(LogoCorner.TOP_RIGHT, LogoSize.REGULAR)) }
            )
        )
    }

    @Test
    fun `a text area that reaches below the logo's last row, or lies off its cells, is not refused for the logo`() {
        // The edge-to-edge example has its landscape text one row into the top left logo and running on below it.
        for (file in goodPlanFiles) assertEquals(emptyList(), logoSentences(checkPlan(readPlan(file))), file)
        assertEquals(emptyList(), logoSentences(problems(AspectClass.SQUARE) { it.copy(logo = PlanLogo(LogoCorner.TOP_LEFT, LogoSize.LARGE), text = it.text.copy(area = Area(0, 1, 6, 8))) }))
        assertEquals(emptyList(), logoSentences(problems(AspectClass.SQUARE) { it.copy(logo = PlanLogo(LogoCorner.BOTTOM_RIGHT, LogoSize.REGULAR)) }))
    }

    @Test
    fun `the legal area may lie under the logo, as the engine leaves an optional legal line out`() {
        val sentences = problems(AspectClass.SQUARE) { it.copy(logo = PlanLogo(LogoCorner.BOTTOM_LEFT, LogoSize.LARGE)) }
        assertEquals(emptyList(), sentences)
    }

    @Test
    fun `the cells the logo takes are taken from the family the plan builds on`() {
        // The families give the skyscraper logo different boxes: seven tenths of the width in the diagonal family,
        // eight tenths in the orbit one.
        assertEquals(
            10,
            logoCells(PlanType.DIAGONAL, AspectClass.SKYSCRAPER, PlanLogo(LogoCorner.TOP_LEFT, LogoSize.REGULAR))!!.w
        )
        assertEquals(
            11,
            logoCells(PlanType.ORBIT, AspectClass.SKYSCRAPER, PlanLogo(LogoCorner.TOP_LEFT, LogoSize.REGULAR))!!.w
        )
        val top = logoCells(PlanType.ORBIT, AspectClass.SQUARE, PlanLogo(LogoCorner.TOP, LogoSize.REGULAR))!!
        assertEquals(GRID - top.x - top.w, top.x, "the logo against the top edge is centered")
        assertTrue(planShapes.all { shape -> LogoSize.entries.all { logoCells(PlanType.FULLBLEED, shape, PlanLogo(LogoCorner.BOTTOM_RIGHT, it)) != null } })
    }

    @Test
    fun `the instructions state the logo rule with the largest cells at each size`() {
        val text = planSystemPrompt()
        assertTrue("7. The logo sits against the corner or edge that its place names" in text)
        for (size in LogoSize.entries) for (shape in planShapes) assertTrue(
            shape.word + " " + largestLogoCells(shape, size) in text,
            shape.word
        )
    }

    // The picture.

    private fun overAllOfPicture(opacity: Int, picture: Area = Area(6, 0, 6, 12)) = problems(AspectClass.SQUARE) {
        it.copy(panels = it.panels + Panel(PanelShape.RECT, picture, Role.PRIMARY, opacity, true))
    }

    @Test
    fun `a panel at 99 percent opacity over the picture counts as covering it, and so does one at 80`() {
        for (opacity in listOf(99, 80)) {
            assertEquals(
                listOf("square picture: panels over it at opacity 80 or more cover 100 percent of it; keep that to 50 or less"),
                overAllOfPicture(opacity),
                "opacity $opacity"
            )
        }
    }

    @Test
    fun `a panel below 80 percent opacity lets the picture show through and is not counted, and one at 100 gives the sentence about opaque panels`() {
        assertEquals(emptyList(), overAllOfPicture(79))
        assertEquals(emptyList(), overAllOfPicture(60))
        assertEquals(
            listOf("square picture: opaque panels over it cover 100 percent of it; keep that to 50 or less"),
            overAllOfPicture(100)
        )
    }

    @Test
    fun `the instructions say which panels count as covering the picture`() {
        assertTrue(
            "with opacity $MIN_COVER_OPACITY or more may cover at most $MAX_PICTURE_COVER percent" in planSystemPrompt()
        )
    }

    // The idea.

    private fun idea(text: String) = checkPlan(basePlan.copy(idea = text))

    @Test
    fun `an idea with a direction mark, an invisible character, a private-use or unassigned character or half of a surrogate pair is refused`() {
        val sentence = "idea: has a character that is invisible, sets the direction of the text or has no meaning on its own; use plain text on one line"
        for (text in listOf("a\u202Eb", "a\u200Bb", "a\u200Fb", "a\uFEFFb", "a\uE000b", "a\u0378b", "a\uD800b", "a\uDC00b", "a\uD83Db")) {
            assertEquals(listOf(sentence), idea(text), text.map { it.code.toString(16) }.toString())
        }
    }

    @Test
    fun `an idea with a line or paragraph separator or a control character is refused with the line-break sentence`() {
        val sentence = "idea: has a line break or another control character; use plain text on one line"
        for (text in listOf("a\u2028b", "a\u2029b", "a\nb", "a\rb", "a\tb", "a\u0000b", "a\u0085b")) {
            assertEquals(listOf(sentence), idea(text), text.map { it.code.toString(16) }.toString())
        }
    }

    @Test
    fun `an idea in other scripts, with accents, a no-break space or an emoji is carried as it is`() {
        for (text in listOf("caf\u00E9 \u4E2D\u6587 \u00BF", "no\u00A0break", "\uD83D\uDE00 a face", "\u201Cquoted\u201D \u2014 dash")) assertEquals(emptyList(), idea(text), text)
    }
}
