package io.github.clacy44.creative.pipeline.template.plan.compiler

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.BoxSpec
import io.github.clacy44.creative.pipeline.template.StackSpec
import io.github.clacy44.creative.pipeline.template.larkwell
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.Area
import io.github.clacy44.creative.pipeline.template.plan.FillRole
import io.github.clacy44.creative.pipeline.template.plan.GRID
import io.github.clacy44.creative.pipeline.template.plan.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.LegalBlock
import io.github.clacy44.creative.pipeline.template.plan.MARK_WORDS
import io.github.clacy44.creative.pipeline.template.plan.Panel
import io.github.clacy44.creative.pipeline.template.plan.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.Picture
import io.github.clacy44.creative.pipeline.template.plan.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.Role
import io.github.clacy44.creative.pipeline.template.plan.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.box
import io.github.clacy44.creative.pipeline.template.plan.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.codec.decodePlan
import io.github.clacy44.creative.pipeline.template.plan.number
import io.github.clacy44.creative.pipeline.template.plan.proof.proveTemplate
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The padding the compiler gives the words (PlanInsets.kt): a side of the text column, the legal line or a button's own
 * area that lies inside the artboard and on the same line as the edge of a panel or of the picture's window is moved in
 * by a fifth of a cell, and nothing else about the compiled layout changes.
 */
class PlanInsetsTest {
    private val none = Insets(0.0, 0.0, 0.0, 0.0)

    private fun panel(
        area: Area,
        color: Role = Role.PRIMARY,
        shape: PanelShape = PanelShape.RECT,
        opacity: Int = 100,
        overPicture: Boolean = false
    ) =
        Panel(shape, area, color, opacity, overPicture)

    /**
     * The square layout of the example plan with the given panels, picture and areas; the button is accent so that it
     * never sits on its own color.
     */
    private fun layout(
        panels: List<Panel>,
        text: Area,
        legal: Area,
        picture: Picture? = null,
        button: Area? = null,
        background: Role = Role.SURFACE
    ): ShapeLayout {
        val own = basePlan.layouts.square
        return own.copy(
            background = background, panels = panels, picture = picture, text = own.text.copy(area = text),
            button = own.button.copy(area = button, color = FillRole.ACCENT), legal = LegalBlock(legal), badge = null
        )
    }

    private fun window(area: Area) = Picture(area, PictureMask.NONE, PictureFocus.CENTER, 100)

    private fun stacksOf(layout: ShapeLayout): Map<String, StackSpec> =
        compiled(basePlan.withShape(AspectClass.SQUARE) { layout })
            .layouts
            .getValue(AspectClass.SQUARE)
            .stacks
            .associateBy { it.id }

    /**
     * A compiled length of the plan's own writing: a number of the artboard's width or height, as [number] writes it.
     */
    private fun fraction(length: String): Double = length.dropLast(1).toDouble()

    private fun assertBox(
        expected: Area,
        box: BoxSpec,
        message: String,
        left: Double = 0.0,
        top: Double = 0.0,
        right: Double = 0.0,
        bottom: Double = 0.0
    ) {
        val x = (expected.x + left) / GRID
        val y = (expected.y + top) / GRID
        val tolerance = 0.000002
        assertTrue(abs(fraction(box.x) - x) < tolerance, "$message: x is ${box.x}, expected $x")
        assertTrue(abs(fraction(box.y) - y) < tolerance, "$message: y is ${box.y}, expected $y")
        assertTrue(
            abs(fraction(box.x) + fraction(box.w) - (expected.x + expected.w - right) / GRID) < tolerance,
            "$message: the right edge is at ${box.x} + ${box.w}, expected ${expected.x + expected.w - right} twelfths"
        )
        assertTrue(
            abs(fraction(box.y) + fraction(box.h) - (expected.y + expected.h - bottom) / GRID) < tolerance,
            "$message: the bottom edge is at ${box.y} + ${box.h}, expected ${expected.y + expected.h - bottom} twelfths"
        )
    }

    private val legalInside = Area(5, 10, 5, 1)

    @Test
    fun `a text area that starts on the left edge of the opaque panel under it starts a fifth of a cell later and ends where it did`() {
        val text = Area(4, 3, 6, 4)
        val layout = layout(listOf(panel(Area(4, 0, 8, 12))), text, legalInside)
        assertEquals(Insets(TEXT_PADDING_CELLS, 0.0, 0.0, 0.0), areaInsets(layout, text))
        val box = stacksOf(layout).getValue("main").box
        assertBox(text, box, "text column", left = TEXT_PADDING_CELLS)
        assertEquals(number((4 + TEXT_PADDING_CELLS) / GRID) + "w", box.x)
    }

    @Test
    fun `the same text area one cell inside the panel compiles to the box of its area, byte for byte`() {
        val text = Area(5, 3, 5, 4)
        val layout = layout(listOf(panel(Area(4, 0, 8, 12))), text, legalInside)
        assertEquals(none, areaInsets(layout, text))
        assertEquals(box(text), stacksOf(layout).getValue("main").box)
        assertEquals(box(legalInside), stacksOf(layout).getValue("legal").box)
    }

    @Test
    fun `a side on the artboard's own edge is not moved in, though it lies on the panel's edge`() {
        val text = Area(0, 0, 6, 4)
        val layout = layout(listOf(panel(Area(0, 0, 8, 12))), text, Area(1, 10, 5, 1))
        assertEquals(none, areaInsets(layout, text))
        assertEquals(box(text), stacksOf(layout).getValue("main").box)
        val right = Area(6, 3, 6, 9)
        val onRight = layout(listOf(panel(Area(4, 0, 8, 12))), right, Area(6, 11, 5, 1))
        assertEquals(none, areaInsets(onRight, right))
    }

    @Test
    fun `every side of an area on the edges of the panel under it moves in, and each side on its own`() {
        val text = Area(3, 2, 6, 6)
        // The panel is the area itself in the first case; then each side alone is made to lie on the panel's line.
        assertEquals(
            Insets(TEXT_PADDING_CELLS, TEXT_PADDING_CELLS, TEXT_PADDING_CELLS, TEXT_PADDING_CELLS),
            areaInsets(layout(listOf(panel(text)), text, legalInside), text)
        )
        assertEquals(
            Insets(TEXT_PADDING_CELLS, 0.0, 0.0, 0.0),
            areaInsets(layout(listOf(panel(Area(3, 1, 8, 8))), text, legalInside), text)
        )
        assertEquals(
            Insets(0.0, TEXT_PADDING_CELLS, 0.0, 0.0),
            areaInsets(layout(listOf(panel(Area(2, 2, 8, 7))), text, legalInside), text)
        )
        assertEquals(
            Insets(0.0, 0.0, TEXT_PADDING_CELLS, 0.0),
            areaInsets(layout(listOf(panel(Area(2, 1, 7, 8))), text, legalInside), text)
        )
        assertEquals(
            Insets(0.0, 0.0, 0.0, TEXT_PADDING_CELLS),
            areaInsets(layout(listOf(panel(Area(2, 1, 8, 7))), text, legalInside), text)
        )
    }

    @Test
    fun `a text area that begins where the picture's window ends moves in on that side only`() {
        val text = Area(5, 3, 6, 4)
        val layout = layout(emptyList(), text, Area(6, 10, 5, 1), window(Area(0, 0, 5, 12)), background = Role.PRIMARY)
        assertEquals(Insets(TEXT_PADDING_CELLS, 0.0, 0.0, 0.0), areaInsets(layout, text))
        assertBox(text, stacksOf(layout).getValue("main").box, "text column", left = TEXT_PADDING_CELLS)
    }

    @Test
    fun `the picture's window faces an area on each of the four sides, and only where the two overlap in the other direction`() {
        val text = Area(4, 4, 4, 4)
        val ground = Role.PRIMARY
        fun insets(picture: Area) = areaInsets(
            layout(emptyList(), text, Area(1, 10, 5, 1), window(picture), background = ground),
            text
        )
        assertEquals(Insets(TEXT_PADDING_CELLS, 0.0, 0.0, 0.0), insets(Area(0, 3, 4, 6)))
        assertEquals(Insets(0.0, 0.0, TEXT_PADDING_CELLS, 0.0), insets(Area(8, 3, 4, 6)))
        assertEquals(Insets(0.0, TEXT_PADDING_CELLS, 0.0, 0.0), insets(Area(3, 0, 6, 4)))
        assertEquals(Insets(0.0, 0.0, 0.0, TEXT_PADDING_CELLS), insets(Area(3, 8, 6, 4)))
        // A window that ends at the same column but lies wholly above the area only touches its corner: nothing to pad.
        assertEquals(none, insets(Area(0, 0, 4, 4)))
        assertEquals(none, insets(Area(0, 8, 4, 4)))
    }

    @Test
    fun `another opaque panel facing the area moves its side in, and a see-through one does not`() {
        val text = Area(4, 3, 6, 4)
        val ground = Role.PRIMARY
        fun insets(other: Panel) = areaInsets(layout(listOf(other), text, Area(5, 10, 5, 1), background = ground), text)
        assertEquals(Insets(TEXT_PADDING_CELLS, 0.0, 0.0, 0.0), insets(panel(Area(0, 0, 4, 12), Role.INK)))
        assertEquals(none, insets(panel(Area(0, 0, 4, 12), Role.INK, opacity = 99)))
        assertEquals(none, insets(panel(Area(0, 0, 4, 3), Role.INK)))
        assertEquals(none, insets(panel(Area(0, 0, 3, 12), Role.INK)))
    }

    @Test
    fun `the legal line and a button's own area follow the same rule as the text column`() {
        val panels = listOf(panel(Area(4, 0, 8, 12)))
        val text = Area(5, 2, 5, 4)
        val legal = Area(4, 10, 6, 1)
        val button = Area(4, 7, 5, 1)
        val layout = layout(panels, text, legal, button = button)
        assertEquals(none, areaInsets(layout, text))
        assertEquals(Insets(TEXT_PADDING_CELLS, 0.0, 0.0, 0.0), areaInsets(layout, legal))
        assertEquals(Insets(TEXT_PADDING_CELLS, 0.0, 0.0, 0.0), areaInsets(layout, button))
        val stacks = stacksOf(layout)
        assertBox(legal, stacks.getValue("legal").box, "legal line", left = TEXT_PADDING_CELLS)
        assertBox(button, stacks.getValue("cta").box, "button", left = TEXT_PADDING_CELLS)
        assertEquals(box(text), stacks.getValue("main").box)
        val inside = layout(panels, text, Area(5, 10, 5, 1), button = Area(5, 7, 4, 1))
        assertEquals(box(Area(5, 10, 5, 1)), stacksOf(inside).getValue("legal").box)
        assertEquals(box(Area(5, 7, 4, 1)), stacksOf(inside).getValue("cta").box)
    }

    @Test
    fun `a fade moves a side in where its solid edge is, and not where its solid half ends`() {
        val ground = Role.SURFACE
        fun insets(shape: PanelShape, fade: Area, text: Area) =
            areaInsets(
                layout(
                    listOf(panel(fade, shape = shape, overPicture = true)),
                    text,
                    Area(1, 11, 4, 1),
                    window(Area(0, 0, 12, 12)),
                    background = ground
                ),
                text
            )
        // fadeFromLeft is solid from x 2 to the middle, 6 here: an area that begins at 2 starts on the solid edge, and
        // one that ends at 6 stops in the middle of the panel.
        assertEquals(
            Insets(TEXT_PADDING_CELLS, 0.0, 0.0, 0.0),
            insets(PanelShape.FADE_FROM_LEFT, Area(2, 0, 8, 12), Area(2, 3, 4, 4))
        )
        assertEquals(none, insets(PanelShape.FADE_FROM_LEFT, Area(0, 0, 10, 12), Area(1, 3, 4, 4)))
        assertEquals(none, insets(PanelShape.FADE_FROM_LEFT, Area(0, 0, 10, 12), Area(1, 3, 3, 4)))
        assertEquals(none, insets(PanelShape.FADE_FROM_LEFT, Area(0, 0, 10, 12), Area(0, 3, 3, 4)))
        // fadeFromRight is solid from the middle, 7 here, to the right edge at 12; an area that begins at 7 begins in
        // the middle of the panel.
        assertEquals(none, insets(PanelShape.FADE_FROM_RIGHT, Area(2, 0, 10, 12), Area(7, 3, 4, 4)))
        assertEquals(none, insets(PanelShape.FADE_FROM_BOTTOM, Area(0, 0, 12, 10), Area(2, 5, 8, 4)))
        assertEquals(none, insets(PanelShape.FADE_FROM_TOP, Area(0, 2, 12, 8), Area(2, 3, 8, 3)))
    }

    @Test
    fun `a fade under the words whose solid half ends where the text area ends leaves that side as it was`() {
        val text = Area(1, 3, 4, 4)
        val layout = layout(
            listOf(panel(Area(0, 0, 10, 12), shape = PanelShape.FADE_FROM_LEFT, overPicture = true)),
            text,
            Area(1, 11, 4, 1),
            window(Area(0, 0, 12, 12))
        )
        assertEquals(none, areaInsets(layout, text))
        assertEquals(box(text), stacksOf(layout).getValue("main").box)
    }

    @Test
    fun `an area one cell across with both its sides on the lines moves each side in by the same padding and is left a positive length`() {
        val legal = Area(4, 10, 6, 1)
        val layout = layout(listOf(panel(Area(4, 10, 8, 1))), Area(5, 2, 5, 4), legal)
        val insets = areaInsets(layout, legal)
        assertEquals(Insets(TEXT_PADDING_CELLS, TEXT_PADDING_CELLS, 0.0, TEXT_PADDING_CELLS), insets)
        assertTrue(legal.h - insets.top - insets.bottom > 0.0, "the one-cell area keeps a positive height")
        assertBox(
            legal,
            stacksOf(layout).getValue("legal").box,
            "legal line",
            left = TEXT_PADDING_CELLS,
            top = TEXT_PADDING_CELLS,
            bottom = TEXT_PADDING_CELLS
        )
    }

    @Test
    fun `an area on the background alone, or on a panel with no edge in common, is unchanged on every side`() {
        val text = Area(3, 3, 6, 4)
        assertEquals(none, areaInsets(layout(emptyList(), text, legalInside), text))
        assertEquals(none, areaInsets(layout(listOf(panel(Area(1, 1, 10, 10))), text, legalInside), text))
    }
    // Words that touch other words.

    @Test
    fun `a texture mark on the line of the area does not move the words in, and an opaque panel of the same size does`() {
        val text = Area(4, 3, 6, 4)
        fun insets(shape: PanelShape) = areaInsets(
            layout(
                listOf(panel(Area(0, 0, 4, 12), Role.INK, shape)),
                text,
                Area(5, 10, 5, 1),
                background = Role.PRIMARY
            ),
            text
        )
        assertEquals(Insets(TEXT_PADDING_CELLS, 0.0, 0.0, 0.0), insets(PanelShape.RECT))
        for (mark in MARK_WORDS) assertEquals(none, insets(mark), mark.name)
    }

    @Test
    fun `a text area that ends where the legal line begins moves its foot in, and the legal line keeps its own top`() {
        val text = Area(2, 2, 8, 8)
        val legal = Area(2, 10, 8, 1)
        val layout = layout(emptyList(), text, legal)
        assertEquals(Insets(0.0, 0.0, 0.0, TEXT_PADDING_CELLS), areaInsets(layout, text))
        assertEquals(none, areaInsets(layout, legal))
        val stacks = stacksOf(layout)
        assertBox(text, stacks.getValue("main").box, "text column", bottom = TEXT_PADDING_CELLS)
        assertEquals(box(legal), stacks.getValue("legal").box)
    }

    @Test
    fun `a button area above the legal line moves its foot in, and one below the text column moves its top in`() {
        val text = Area(2, 2, 6, 4)
        val button = Area(2, 6, 4, 1)
        val legal = Area(2, 7, 6, 1)
        val layout = layout(emptyList(), text, legal, button = button)
        assertEquals(
            Insets(0.0, 0.0, 0.0, TEXT_PADDING_CELLS),
            areaInsets(layout, text),
            "the text column ends where the button begins"
        )
        assertEquals(
            Insets(0.0, TEXT_PADDING_CELLS, 0.0, TEXT_PADDING_CELLS),
            areaInsets(layout, button),
            "the button has the text above it and the legal line below it"
        )
        assertEquals(none, areaInsets(layout, legal))
        val stacks = stacksOf(layout)
        assertBox(button, stacks.getValue("cta").box, "button", top = TEXT_PADDING_CELLS, bottom = TEXT_PADDING_CELLS)
        assertEquals(box(legal), stacks.getValue("legal").box)
    }

    @Test
    fun `two areas of words side by side move in the sides they share, each its own`() {
        val text = Area(1, 3, 4, 4)
        val button = Area(5, 3, 4, 2)
        val layout = layout(emptyList(), text, Area(1, 10, 6, 1), button = button)
        assertEquals(Insets(0.0, 0.0, TEXT_PADDING_CELLS, 0.0), areaInsets(layout, text))
        assertEquals(Insets(TEXT_PADDING_CELLS, 0.0, 0.0, 0.0), areaInsets(layout, button))
        val apart = layout(emptyList(), text, Area(1, 10, 6, 1), button = Area(6, 3, 4, 2))
        assertEquals(none, areaInsets(apart, text), "a cell apart is not touching")
        val corner = layout(emptyList(), text, Area(1, 10, 6, 1), button = Area(5, 7, 4, 2))
        assertEquals(none, areaInsets(corner, text), "areas that meet at a corner share no side")
    }

    // Recorded plans the studio refused for the same two areas of words being a few pixels apart (the proof's spacing
    // rule).

    private fun answerPlan(name: String): LayoutPlan {
        val text = Json
            .parseToJsonElement(planText("src/test/resources/layout-mend/$name.json"))
            .jsonObject
            .getValue("answer")
            .jsonPrimitive.content
        return assertIs<PlanOk<LayoutPlan>>(decodePlan(text), name).value
    }

    // Before the padding of words that touch words, the proof found the call to action and the legal line 6.4 px apart
    // in the tall sizes of the first plan (four times: two languages and two lengths of copy) and 7.8 px apart in the
    // second; the lines it wrote then are in the two recorded answers' own "problems".
    @Test
    fun `the recorded plans refused for copy too close pass that rule now`() = runBlocking {
        val cases = mapOf("mend-copy-too-close-larkwell" to larkwell, "mend-copy-too-close-migasol" to migasol)
        for ((name, brand) in cases) {
            val plan = answerPlan(name)
            assertEquals(emptyList(), checkPlan(plan), name)
            val proof = proveTemplate(compiled(plan), proofCampaignOf(brand))
            assertEquals(emptyList(), proof.problems.filter { "cta and legal" in it }, name)
            assertEquals(emptyList(), proof.engineErrors, name)
        }
    }
}
