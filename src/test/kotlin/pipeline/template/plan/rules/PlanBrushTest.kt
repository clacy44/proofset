package io.github.clacy44.creative.pipeline.template.plan.rules

import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.evaluateLength
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.decorShapes
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isDecor
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.word
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.MARK_WORDS
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.MAX_MARK_SHAPES
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMark
import io.github.clacy44.creative.pipeline.template.plan.compiler.marks.isMarkSlot
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.concept.PlanMotif
import io.github.clacy44.creative.pipeline.template.plan.concept.wordsOfMotif
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Button
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.EyebrowCase
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineSize
import io.github.clacy44.creative.pipeline.template.plan.model.LegalBlock
import io.github.clacy44.creative.pipeline.template.plan.model.LogoCorner
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.Panel
import io.github.clacy44.creative.pipeline.template.plan.model.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.model.PlanLogo
import io.github.clacy44.creative.pipeline.template.plan.model.PlanType
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.ShapeLayout
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.model.TextBlock
import io.github.clacy44.creative.pipeline.template.plan.model.TextValign
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The brush: two or three ragged strokes at the design's angle, drawn only where they keep off the words, and the same
 * every time.
 */
class PlanBrushTest {
    /**
     * A square layout whose words fill the left half and whose logo is in the top left corner, so that the right half
     * is free.
     */
    private val layout = ShapeLayout(
        background = Role.ACCENT, panels = emptyList(), picture = null,
        text = TextBlock(Area(0, 3, 6, 6), TextAlign.LEFT, TextValign.MIDDLE, HeadlineSize.LARGE, EyebrowCase.UPPER),
        button = Button(null, FillRole.PRIMARY, ButtonShape.PILL, ButtonIcon.ARROW),
        legal = LegalBlock(Area(0, 10, 6, 2)),
        logo = PlanLogo(LogoCorner.TOP_LEFT, LogoSize.SMALL),
        badge = null
    )

    private fun brush(
        area: Area,
        shape: AspectClass = AspectClass.SQUARE,
        color: Role = Role.SECONDARY,
        opacity: Int = 90
    ): List<ShapeSpec> {
        val panel = Panel(PanelShape.BRUSH, area, color, opacity, false)
        return decorShapes(1, panel, shape, layout.copy(panels = listOf(panel)), PlanType.DIAGONAL)
    }

    /**
     * The box of [spec] in a square of 1000 by 1000 units, in cell heights of the twelfth: left, top, width and height.
     */
    private fun boxOf(spec: ShapeSpec): List<Double> = listOf(spec.box.x, spec.box.y, spec.box.w, spec.box.h).map { evaluateLength(it, 1000.0, 1000.0) }

    /**
     * The angle, in degrees above the horizontal, of the long axis of the stroke [spec], read from its points in a
     * square artboard.
     */
    private fun leanOf(spec: ShapeSpec): Double {
        val (_, _, w, h) = boxOf(spec)
        val points = spec.points.map { it.x * w to it.y * h }
        val mx = points.map { it.first }.average()
        val my = points.map { it.second }.average()
        val sxx = points.sumOf { (it.first - mx) * (it.first - mx) }
        val syy = points.sumOf { (it.second - my) * (it.second - my) }
        val sxy = points.sumOf { (it.first - mx) * (it.second - my) }
        return -Math.toDegrees(0.5 * atan2(2 * sxy, sxx - syy))
    }

    @Test
    fun `a brush is two or three ragged polygons of 3 to 16 points, in the panel's color and opacity, named after the panel`() {
        for (area in listOf(Area(6, 0, 6, 3), Area(6, 6, 6, 6), Area(7, 2, 5, 8), Area(6, 0, 6, 6))) {
            val strokes = brush(area)
            assertTrue(strokes.size in 2..3, "$area: ${strokes.size} strokes")
            for ((i, stroke) in strokes.withIndex()) {
                assertEquals(ShapeKind.POLYGON, stroke.shape)
                assertTrue(
                    stroke.points.size in 3..MAX_MARK_SHAPES,
                    "$area stroke ${i + 1}: ${stroke.points.size} points"
                )
                assertTrue(stroke.points.size >= 12, "$area stroke ${i + 1} is ragged: ${stroke.points.size} points")
                assertEquals("panel-1-m${i + 1}", stroke.slot)
                assertEquals(0.9, stroke.opacity)
                assertTrue(
                    stroke.points.all { it.x in 0.0..1.0 && it.y in 0.0..1.0 },
                    "$area stroke ${i + 1}: points lie in the box"
                )
            }
        }
    }

    @Test
    fun `the strokes lean at the angle of the bands, rising from left to right, in an area that is not too flat for it`() {
        for (area in listOf(Area(6, 0, 6, 4), Area(6, 1, 6, 6), Area(7, 4, 5, 6))) for (stroke in brush(area)) {
            val lean = leanOf(stroke)
            assertTrue(
                abs(lean - DIAGONAL_DEGREES) <= 4.5,
                "$area: a stroke leans $lean degrees, the bands $DIAGONAL_DEGREES"
            )
        }
    }

    @Test
    fun `the strokes lie in the area of the panel, side by side and a little offset, and the same area gives the same strokes every time`() {
        val area = Area(6, 1, 6, 5)
        val strokes = brush(area)
        val boxes = strokes.map(::boxOf)
        val cell = 1000.0 / GRID
        for (box in boxes) {
            assertTrue(box[0] >= area.x * cell - 1 && box[1] >= area.y * cell - 1, "$box starts inside the area")
            assertTrue(
                box[0] + box[2] <= (area.x + area.w) * cell + 1 && box[1] + box[3] <= (area.y + area.h) * cell + 1,
                "$box ends inside the area"
            )
        }
        assertEquals(3, strokes.size)
        assertEquals(strokes, brush(area))
        assertNotEquals(
            strokes.map { it.points },
            brush(area.copy(w = 5)).map { it.points },
            "another area, another brush"
        )
        assertNotEquals(strokes.map { it.points }, brush(area.copy(x = 4)).map { it.points })
        assertTrue(strokes.map { it.points }.distinct().size == strokes.size, "no two strokes are the same shape")
        // Offset: the strokes are not on top of one another.
        assertTrue(boxes.map { it[1] }.distinct().size == boxes.size, "the strokes start at different heights: $boxes")
    }

    @Test
    fun `a stroke that would touch the words is left out, and a brush over nothing but the words is not drawn at all`() {
        val over = Area(0, 3, 6, 6)
        assertEquals(emptyList(), brush(over), "a brush right over the words is not drawn")
        // Areas that start further and further to the right of the words' left edge: the strokes that would lie on the
        // words are left out, and no stroke that is drawn lies on them.
        val words = layout.text.area
        val counts = (0..6).map { x ->
            val kept = brush(Area(x, 0, 12 - x, 5))
            for (stroke in kept) {
                val (left, top, width, height) = boxOf(stroke).map { it / (1000.0 / GRID) }
                val shares = left < words.x + words.w && words.x < left + width && top < words.y + words.h && words.y < top + height
                assertTrue(!shares, "x $x: a stroke at $left $top $width $height lies on the words")
            }
            kept.size
        }
        assertEquals(0, counts.first(), "an area over the words keeps no stroke: $counts")
        assertEquals(3, counts.last(), "an area clear of the words keeps all three: $counts")
        assertEquals(counts.sorted(), counts, "the further from the words, the more strokes: $counts")
    }

    @Test
    fun `brush is a texture mark of the screen motif, is read from a plan and is drawn in every shape of a layout, never making a plan refused`() {
        assertTrue(PanelShape.BRUSH.isMark && PanelShape.BRUSH in MARK_WORDS && PanelShape.BRUSH.isDecor)
        assertEquals("brush", PanelShape.BRUSH.word)
        assertTrue("brush" in wordsOfMotif(PlanMotif.SCREEN))
        for (motif in PlanMotif.entries - PlanMotif.SCREEN) assertTrue("brush" !in wordsOfMotif(motif), motif.name)
        var plan = basePlan
        for (shape in planShapes) plan = plan.withShape(shape) { it.copy(panels = listOf(Panel(PanelShape.BRUSH, Area(0, 0, 12, 12), Role.SECONDARY, 90, true))) }
        assertEquals(emptyList(), checkPlan(plan), "a brush over the words and the picture is not refused")
        val template = compiled(plan)
        for (shape in planShapes) {
            val shapes = template.layouts.getValue(shape).shapes
            assertTrue(shapes.size <= MAX_MARK_SHAPES, "${shape.word}: ${shapes.size} shapes")
            assertTrue(shapes.all { isMarkSlot(it.slot) }, shape.word)
        }
    }
}
