package io.github.clacy44.creative.pipeline.template.plan.compiler.marks

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.customFormat
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.ShapeSpec
import io.github.clacy44.creative.pipeline.template.evaluateLength
import io.github.clacy44.creative.pipeline.template.exampleBrands
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import io.github.clacy44.creative.pipeline.template.layout.turned
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanResult
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compilePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.decorShapes
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isBand
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isDecor
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.isLine
import io.github.clacy44.creative.pipeline.template.plan.compiler.decor.word
import io.github.clacy44.creative.pipeline.template.plan.compiler.encodeTemplate
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.Badge
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.Button
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.EyebrowCase
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineSize
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan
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
import io.github.clacy44.creative.pipeline.template.plan.rules.GRID
import io.github.clacy44.creative.pipeline.template.plan.rules.MAX_PANELS
import io.github.clacy44.creative.pipeline.template.plan.rules.checkPlan
import io.github.clacy44.creative.pipeline.template.plan.rules.logoCells
import io.github.clacy44.creative.pipeline.template.plan.rules.shares
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import io.github.clacy44.creative.pipeline.template.templateProblems
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The sizes at the two ends of each shape's range, besides its presets: the sizes a mark must keep off the words at.
 */
private val shapeEnds: Map<AspectClass, List<Pair<Int, Int>>> = mapOf(
    AspectClass.SKYSCRAPER to listOf(100 to 4096, 349 to 1000),
    AspectClass.TALL to listOf(350 to 1000, 649 to 1000),
    AspectClass.PORTRAIT to listOf(650 to 1000, 899 to 1000),
    AspectClass.SQUARE to listOf(900 to 1000, 1299 to 1000),
    AspectClass.LANDSCAPE to listOf(1300 to 1000, 2199 to 1000)
)

private val allWords = listOf(
    PanelShape.DOTS,
    PanelShape.HATCH,
    PanelShape.PERFORATION,
    PanelShape.BARCODE,
    PanelShape.RAYS,
    PanelShape.RULE,
    PanelShape.CORNER_MARKS,
    PanelShape.CHEVRONS,
    PanelShape.BRUSH
)

private fun sizesOf(shape: AspectClass): List<Format> = builtInFormats().filter { aspectClassOf(it) == shape } + shapeEnds.getValue(shape).map { (w, h) -> customFormat(w, h) }

/** The box of [spec] at [format], in cells of the grid: left, top, right and bottom. */
private fun cellsOf(spec: ShapeSpec, format: Format): List<Double> {
    val w = format.width.toDouble()
    val h = format.height.toDouble()
    val x = evaluateLength(spec.box.x, w, h) / (w / GRID)
    val y = evaluateLength(spec.box.y, w, h) / (h / GRID)

    return listOf(
        x,
        y,
        x + evaluateLength(spec.box.w, w, h) / (w / GRID),
        y + evaluateLength(spec.box.h, w, h) / (h / GRID)
    )
}

/**
 * Whether the box shares more than an edge with the area [a]; a written length is rounded to six decimals of the
 * artboard, so a box may pass an edge by far less than a hundredth of a pixel.
 */
private fun List<Double>.shares(a: Area, slack: Double = 1e-4) = this[0] < a.x + a.w - slack && a.x < this[2] - slack && this[1] < a.y + a.h - slack && a.y < this[3] - slack

/** Whether the boxes [a] and [b] overlap by more than [slack] pixels on both axes. */
internal fun overlapsBy(a: Box, b: Box, slack: Double = 0.5): Boolean =
    min(a.x + a.width, b.x + b.width) - max(a.x, b.x) > slack && min(a.y + a.height, b.y + b.height) - max(a.y, b.y) > slack

private fun ensure(condition: Boolean, message: () -> String) {
    if (!condition)
        fail(message())
}

/**
 * The texture marks and the leans: what each is drawn as, where it is kept and never kept, and that the same plan gives
 * the same shapes.
 */
class PlanMarksTest {
    /**
     * A layout whose words lie in the left half of the square, so that the right half (columns 6 to 11) is free; the
     * logo is in the top left corner.
     */
    private val free = ShapeLayout(
        background = Role.PRIMARY, panels = emptyList(), picture = null,
        text = TextBlock(Area(0, 6, 6, 4), TextAlign.LEFT, TextValign.MIDDLE, HeadlineSize.REGULAR, EyebrowCase.UPPER),
        button = Button(null, FillRole.ACCENT, ButtonShape.PILL, ButtonIcon.ARROW),
        legal = LegalBlock(Area(0, 10, 6, 2)),
        logo = PlanLogo(LogoCorner.TOP_LEFT, LogoSize.SMALL),
        badge = null
    )

    private val line = "0.012u"

    private fun panel(
        word: PanelShape,
        area: Area,
        over: Boolean = false,
        opacity: Int = 100,
        color: Role = Role.ACCENT
    ) = Panel(word, area, color, opacity, over)

    private fun marksOf(
        word: PanelShape,
        area: Area,
        shape: AspectClass = AspectClass.SQUARE,
        layout: ShapeLayout = free,
        line: String = this.line,
        opacity: Int = 100
    ): List<ShapeSpec> {
        val panel = panel(word, area, opacity = opacity)
        return decorShapes(1, panel, shape, layout.copy(panels = listOf(panel)), PlanType.DIAGONAL, line)
    }

    private fun fraction(text: String) = text.removeSuffix("w").removeSuffix("h").toDouble()

    // ---- the geometry of each word ----

    @Test
    fun `dots are a halftone on a square grid, 15 in a square area, small at one end of the long side and large at the other`() {
        val dots = marksOf(PanelShape.DOTS, Area(6, 0, 6, 6))
        assertEquals(15, dots.size)
        assertTrue(
            dots.all { it.shape == ShapeKind.ELLIPSE && it.box.aspect == 1.0 && it.fill?.color == "brand:accent" }
        )
        assertEquals((1..15).map { markSlot(1, it) }, dots.map { it.slot })
        val columns = dots.asSequence().map { fraction(it.box.x) }.distinct().sorted().toList()
        assertEquals(5, columns.size)
        val widths = columns.map { x -> dots
            .filter { fraction(it.box.x) == x }
            .map { fraction(it.box.w) }
            .distinct()
            .single() }
        assertEquals(widths.sorted(), widths, "the dots grow along the long side: $widths")
        assertTrue(widths.last() > 2 * widths.first(), "and the last is far larger than the first: $widths")
    }

    @Test
    fun `dots in a tall thin area run along its height and an area of one cell still gives a few small dots`() {
        val tall = marksOf(PanelShape.DOTS, Area(6, 0, 1, 4))
        assertEquals(4, tall.size)
        assertEquals(
            1,
            tall.map { ((fraction(it.box.x) + fraction(it.box.w) / 2) * 1e5).roundToLong() }.distinct().size,
            "one column"
        )
        assertEquals(tall.map { fraction(it.box.w) }.sorted(), tall.map { fraction(it.box.w) }, "growing downward")
        assertTrue(marksOf(PanelShape.DOTS, Area(6, 0, 1, 1)).size in 2..16)
    }

    @Test
    fun `hatch is from 4 to 10 parallelograms that lean right, side by side from the left of its area to its right edge`() {
        val bars = marksOf(PanelShape.HATCH, Area(6, 0, 6, 6))
        assertEquals(10, bars.size)
        assertTrue(
            bars.all { it.shape == ShapeKind.POLYGON && it.points.size == 4 && it.points == bars.first().points }
        )
        val points = bars.first().points
        assertTrue(
            points[0].x > 0.0 && points[0].y == 0.0 && points[1].x == 1.0 && points[1].y == 0.0 &&
                points[2].y == 1.0 && points[2].x < points[1].x && points[3].x == 0.0 && points[3].y == 1.0,
            "$points"
        )
        assertEquals(0.5, fraction(bars.first().box.x), 1e-9)
        val last = bars.last().box
        assertEquals(1.0, fraction(last.x) + fraction(last.w), 1e-4, "the last bar ends at the area's right edge")
        assertEquals(4, marksOf(PanelShape.HATCH, Area(6, 0, 2, 2)).size, "at least 4")
    }

    @Test
    fun `perforation is from 4 to 14 round holes in a row along the long side, midway across it`() {
        val wide = marksOf(PanelShape.PERFORATION, Area(6, 0, 6, 2))
        assertEquals(11, wide.size)
        assertEquals(1, wide.map { fraction(it.box.y) }.distinct().size, "one row")
        assertTrue(wide.all { it.shape == ShapeKind.ELLIPSE && it.box.aspect == 1.0 })
        val gaps = wide.map { fraction(it.box.x) }.zipWithNext { a, b -> b - a }
        assertTrue(gaps.all { abs(it - gaps.first()) < 1e-4 }, "evenly spaced: $gaps")
        val tall = marksOf(PanelShape.PERFORATION, Area(6, 0, 1, 12))
        assertEquals(14, tall.size, "at most 14")
        assertEquals(1, tall.map { fraction(it.box.x) }.distinct().size, "one column")
        assertEquals(4, marksOf(PanelShape.PERFORATION, Area(6, 0, 2, 1)).size, "at least 4")
    }

    @Test
    fun `a barcode is 12 bars in the widths 2, 1, 3, 1, 1, 2, 1, 3, 2, 1, 1, 2, one unit apart, each as high as the area`() {
        val bars = marksOf(PanelShape.BARCODE, Area(6, 0, 6, 3))
        assertEquals(12, bars.size)
        assertTrue(bars.all { it.shape == ShapeKind.RECT && fraction(it.box.h) == 0.25 })
        val unit = fraction(bars[1].box.w)
        assertEquals(
            listOf(2, 1, 3, 1, 1, 2, 1, 3, 2, 1, 1, 2),
            bars.map { (fraction(it.box.w) / unit).roundToInt() }
        )

        for ((a, b) in bars.zipWithNext())
            assertEquals(
                unit,
                fraction(b.box.x) - fraction(a.box.x) - fraction(a.box.w),
                1e-4,
                "a gap of one unit"
            )

        val across = marksOf(PanelShape.BARCODE, Area(6, 0, 2, 8))
        assertTrue(across.all { abs(fraction(it.box.w) - 2.0 / GRID) < 1e-5 }, "in a tall area the bars lie across it")
    }

    @Test
    fun `rays are 8 wedges that fan up from the middle of the area's bottom edge, each in its own box inside the area`() {
        val rays = marksOf(PanelShape.RAYS, Area(6, 0, 6, 6))
        assertEquals(8, rays.size)
        assertTrue(rays.all { it.shape == ShapeKind.POLYGON && it.points.size in 3..6 })

        for (ray in rays) {
            val x = fraction(ray.box.x)
            val y = fraction(ray.box.y)
            val w = fraction(ray.box.w)
            val h = fraction(ray.box.h)
            assertTrue(
                x >= 0.5 - 1e-4 && y >= -1e-4 && x + w <= 1.0 + 1e-4 && y + h <= 0.5 + 1e-4,
                "inside the area: $x $y $w $h"
            )
            assertTrue(
                ray.points.any { abs(x + it.x * w - 0.75) < 1e-3 && abs(y + it.y * h - 0.5) < 1e-3 },
                "one point is the middle of the bottom edge"
            )
        }
    }

    @Test
    fun `a rule is one hairline of the line's width across the middle of its long side`() {
        val wide = marksOf(PanelShape.RULE, Area(6, 4, 6, 2)).single()
        assertEquals(line, wide.box.h)
        assertEquals(0.5, fraction(wide.box.w), 1e-9)
        assertEquals(
            5 * 90.0,
            evaluateLength(wide.box.y, 1080.0, 1080.0) + evaluateLength(wide.box.h, 1080.0, 1080.0) / 2,
            0.01,
            "centered on the line between rows 4 and 6"
        )
        val tall = marksOf(PanelShape.RULE, Area(6, 0, 2, 8)).single()
        assertEquals(line, tall.box.w)
        assertEquals(
            7 * 90.0,
            evaluateLength(tall.box.x, 1080.0, 1080.0) + evaluateLength(tall.box.w, 1080.0, 1080.0) / 2,
            0.01,
            "centered on the line between columns 6 and 8"
        )
        val hair = "0.0025u + 1px"
        assertEquals(hair, marksOf(PanelShape.RULE, Area(6, 4, 6, 2), line = hair).single().box.h)
    }

    @Test
    fun `corner marks are 8 arms of the line's width, two in each corner of the area, which they follow along its two sides`() {
        val arms = marksOf(PanelShape.CORNER_MARKS, Area(6, 0, 6, 6))
        assertEquals(8, arms.size)
        val boxes = arms.map { cellsOf(it, customFormat(1080, 1080)) }

        for ((x, y) in listOf(6.0 to 0.0, 12.0 to 0.0, 6.0 to 6.0, 12.0 to 6.0)) {
            val atCorner = boxes.count { b -> (abs(b[0] - x) < 1e-3 || abs(b[2] - x) < 1e-3) && (abs(b[1] - y) < 1e-3 || abs(b[3] - y) < 1e-3) }
            assertEquals(2, atCorner, "two arms meet in the corner $x $y")
        }

        assertTrue(arms.all { it.box.h == line || it.box.w == line }, "every arm is a hairline")
        assertTrue(
            boxes.all { it[0] >= 6.0 - 1e-3 && it[2] <= 12.0 + 1e-3 && it[1] >= -1e-3 && it[3] <= 6.0 + 1e-3 },
            "in the area"
        )
    }

    @Test
    fun `chevrons are 3 polygons along the long side that point right in a wide area and up in a tall one, each more solid than the one before`() {
        val wide = marksOf(PanelShape.CHEVRONS, Area(6, 0, 6, 2))
        assertEquals(3, wide.size)
        assertTrue(wide.all { it.shape == ShapeKind.POLYGON && it.points.size == 6 && it.points.any { p -> p.x == 1.0 && p.y == 0.5 } }, "the tip is at the middle of the right side")
        assertEquals(wide.map { fraction(it.box.x) }.sorted(), wide.map { fraction(it.box.x) })
        assertEquals(listOf(0.4, 0.7, 1.0), wide.map { it.opacity })
        val tall = marksOf(PanelShape.CHEVRONS, Area(6, 0, 2, 6))
        assertTrue(tall.all { it.points.any { p -> p.x == 0.5 && p.y == 0.0 } }, "the tip is at the middle of the top")
        assertEquals(
            tall.map { fraction(it.box.y) }.sortedDescending(),
            tall.map { fraction(it.box.y) },
            "the first is the lowest"
        )
        assertEquals(listOf(0.4, 0.7, 1.0), tall.map { it.opacity })
        assertEquals(
            listOf(0.2, 0.35, 0.5),
            marksOf(PanelShape.CHEVRONS, Area(6, 0, 6, 2), opacity = 50).map { it.opacity },
            "a share of the panel's own opacity"
        )
    }

    @Test
    fun `a lean is one parallelogram with a level top and bottom, and its mirror`() {
        val right = decorShapes(
            1,
            panel(PanelShape.LEAN_RIGHT, Area(6, 0, 6, 6)),
            AspectClass.SQUARE,
            free,
            PlanType.DIAGONAL
        ).single()
        assertEquals(listOf(0.4 to 0.0, 1.0 to 0.0, 0.6 to 1.0, 0.0 to 1.0), right.points.map { it.x to it.y })
        assertEquals(ShapeKind.POLYGON, right.shape)
        assertEquals("panel-1", right.slot)
        assertEquals(0.5, fraction(right.box.x), 1e-9)
        val left = decorShapes(
            1,
            panel(PanelShape.LEAN_LEFT, Area(6, 0, 6, 6)),
            AspectClass.SQUARE,
            free,
            PlanType.DIAGONAL
        ).single()
        assertEquals(listOf(0.0 to 0.0, 0.6 to 0.0, 1.0 to 1.0, 0.4 to 1.0), left.points.map { it.x to it.y })
    }

    @Test
    fun `a mark is drawn in its panel's color and opacity, over or under the picture as the panel says, and each shape is named after its panel`() {
        val under = decorShapes(
            3,
            panel(PanelShape.DOTS, Area(6, 0, 6, 6), over = false, opacity = 60, color = Role.SECONDARY),
            AspectClass.SQUARE,
            free,
            PlanType.DIAGONAL
        )
        assertTrue(
            under.all { it.fill?.color == "brand:secondary" && it.opacity == 0.6 && !it.aboveHero && it.stroke == null }
        )
        assertEquals(under.indices.map { "panel-3-m${it + 1}" }, under.map { it.slot })
        assertEquals(under.indices.map { "Panel 3 mark ${it + 1}" }, under.map { it.name })
        assertTrue(under.all { isMarkSlot(it.slot) })
        assertFalse(isMarkSlot("panel-3") || isMarkSlot("panel-3-arc2") || isMarkSlot(null) || isMarkSlot("hero"))
        val over = decorShapes(
            1,
            panel(PanelShape.DOTS, Area(6, 0, 6, 6), over = true),
            AspectClass.SQUARE,
            free.copy(panels = listOf(panel(PanelShape.DOTS, Area(6, 0, 6, 6), over = true))),
            PlanType.DIAGONAL
        )
        assertTrue(over.isNotEmpty() && over.all { it.aboveHero }, "no picture lies under it, so nothing holds it back")
    }

    // ---- where a mark is kept ----

    /** The layout of [shape] in the example plan, with [panels] in place of its panels. */
    private fun layoutOf(shape: AspectClass, panels: List<Panel>) = checkNotNull(basePlan.layouts[shape]).copy(
        panels = panels
    )

    /** The areas a mark must keep off in [layout] of [shape]. */
    private fun forbidden(layout: ShapeLayout, shape: AspectClass): List<Area> =
        listOfNotNull(
            layout.text.area,
            layout.legal.area,
            layout.button.area,
            layout.badge?.let { badgeCells(it, shape) },
            logoCells(PlanType.DIAGONAL, shape, layout.logo)
        )

    private val samples = listOf(0, 3, 6, 9).flatMap { x -> listOf(0, 3, 6, 9).flatMap { y -> listOf(2, 5, 12).flatMap { w -> listOf(1, 3, 6).map { h -> Area(x, y, w, h) } } } }

    @Test
    fun `no mark of any word is off the artboard or shares a cell with the words, the legal line, the button, the badge or the logo's corner, in any size of any shape`() {
        var kept = 0
        var onPicture = 0

        for (shape in planShapes) {
            val formats = sizesOf(shape)

            for (word in allWords)
                for (area in samples)
                    for (over in listOf(false, true)) {
                        val panel = panel(word, area, over)
                        val layout = layoutOf(shape, listOf(panel))
                        val marks = decorShapes(1, panel, shape, layout, PlanType.DIAGONAL, "0.0025u + 1px")
                        val banned = forbidden(layout, shape)
                        val picture = checkNotNull(layout.picture).area

                        for (mark in marks)
                            for (format in formats) {
                                val box = cellsOf(mark, format)
                                ensure(box[0] >= -1e-4 && box[1] >= -1e-4 && box[2] <= GRID + 1e-4 && box[3] <= GRID + 1e-4) { "on the artboard: ${word.word} $area over $over in ${shape.word} at ${format.width}x${format.height}: ${mark.slot} $box" }
                                ensure(banned.none { box.shares(it) }) { "off the words, the button, the badge and the logo: ${word.word} $area over $over in ${shape.word} at ${format.width}x${format.height}: ${mark.slot} $box" }

                                if (over && box.shares(picture))
                                    onPicture++

                                kept++
                            }
                    }
        }

        println("MEASURED checked $kept marks of every word in every shape, size and layering, $onPicture of them over the photograph")
        assertTrue(kept > 20_000, "the scan found marks to check: $kept")
        assertTrue(onPicture > 0, "marks drawn over the photograph are kept now: $onPicture")
    }

    @Test
    fun `over the picture a mark is kept wherever the words, the button, the badge and the logo leave room, whatever covers the photograph there`() {
        val shape = AspectClass.SQUARE
        val picture = checkNotNull(basePlan.layouts.square.picture).area
        val cover = Area(8, 3, 3, 4)
        assertTrue(picture.shares(cover), "the cover lies on the picture")
        val onRect = layoutOf(
            shape,
            listOf(panel(PanelShape.RECT, cover, over = true), panel(PanelShape.HATCH, cover, over = true))
        )
        val bars = decorShapes(2, onRect.panels[1], shape, onRect, PlanType.DIAGONAL)
        assertTrue(bars.isNotEmpty(), "bars lie on the cover")

        for (bar in bars) {
            val box = cellsOf(bar, customFormat(1080, 1080))
            assertTrue(box[0] >= cover.x - 1e-4 && box[1] >= cover.y - 1e-4 && box[2] <= cover.x + cover.w + 1e-4 && box[3] <= cover.y + cover.h + 1e-4, "on the cover: $box")
        }

        // The mark at place [number] of [panels], drawn over the picture, and the same panel drawn behind it: what is
        // kept does not depend on what lies under the mark, only on where the words and the rest are.
        fun kept(panels: List<Panel>, number: Int): Pair<List<ShapeSpec>, List<ShapeSpec>> {
            fun drawn(over: Boolean): List<ShapeSpec> {
                val layout = layoutOf(shape, panels.mapIndexed { i, p -> if (i == number - 1) p.copy(overPicture = over) else p })
                return decorShapes(number, layout.panels[number - 1], shape, layout, PlanType.DIAGONAL)
            }

            return drawn(over = true) to drawn(over = false)
        }

        val cases = mapOf(
            "a bar as high as the area, which lies partly off the cover" to
                (listOf(panel(PanelShape.RECT, cover, over = true), panel(PanelShape.HATCH, Area(7, 3, 5, 6), over = true)) to 2),
            "a see-through panel" to
                (listOf(panel(PanelShape.RECT, cover, over = true, opacity = 90), panel(PanelShape.HATCH, cover, over = true)) to 2),
            "a panel behind the picture" to
                (listOf(panel(PanelShape.RECT, cover, over = false), panel(PanelShape.HATCH, cover, over = true)) to 2),
            "a panel drawn after the mark" to
                (listOf(panel(PanelShape.HATCH, cover, over = true), panel(PanelShape.RECT, cover, over = true)) to 1),
            "a fade" to
                (listOf(panel(PanelShape.FADE_FROM_LEFT, cover, over = true), panel(PanelShape.HATCH, cover, over = true)) to 2),
            "no panel at all" to
                (listOf(panel(PanelShape.DOTS, Area(7, 1, 4, 4), over = true)) to 1)
        )

        for ((what, case) in cases) {
            val (panels, number) = case
            val (over, under) = kept(panels, number)
            assertTrue(over.isNotEmpty() && over.all { it.aboveHero }, "$what: the marks lie on the photograph")
            assertEquals(
                under.map { Triple(it.slot, it.box, it.points) },
                over.map { Triple(it.slot, it.box, it.points) },
                "$what: the same marks as behind the picture"
            )
        }

        val round = layoutOf(
            shape,
            listOf(panel(PanelShape.ROUNDED, cover, over = true), panel(PanelShape.DOTS, cover, over = true))
        )
        assertEquals(
            12,
            decorShapes(2, round.panels[1], shape, round, PlanType.DIAGONAL).size,
            "12 dots, and the four in the corner cells of a rounded panel are kept too"
        )
        val underPicture = layoutOf(shape, listOf(panel(PanelShape.DOTS, Area(7, 1, 4, 4), over = false)))
        assertTrue(
            decorShapes(1, underPicture.panels[0], shape, underPicture, PlanType.DIAGONAL).isNotEmpty(),
            "a mark behind the picture is not on it"
        )
    }

    @Test
    fun `a mark whose area runs off the artboard keeps only the shapes that lie wholly on it`() {
        val shape = AspectClass.SQUARE
        val layout = layoutOf(shape, listOf(panel(PanelShape.HATCH, Area(8, 0, 6, 4)))).copy(
            picture = null,
            badge = null
        )
        val whole = marksOf(PanelShape.HATCH, Area(6, 0, 6, 4))
        val cut = decorShapes(1, layout.panels[0], shape, layout, PlanType.DIAGONAL)
        assertTrue(cut.isNotEmpty() && cut.size < whole.size, "${cut.size} of ${whole.size}")
        assertTrue(cut.all { cellsOf(it, customFormat(1080, 1080))[2] <= GRID + 1e-6 })
    }

    // ---- a motif that keep-out has mostly clipped is not drawn ----

    @Test
    fun `a mark that keep-out leaves with fewer parts than its word needs to read as its motif is not drawn at all`() {
        val words = free.copy(text = free.text.copy(area = Area(0, 2, 6, 6)))
        val clipped = panel(PanelShape.DOTS, Area(5, 0, 1, 3))
        assertEquals(
            emptyList(),
            markShapes(1, clipped, AspectClass.SQUARE, words.copy(panels = listOf(clipped)), PlanType.DIAGONAL, line),
            "one dot of three lies off the words, and that is a speck"
        )
        val free3 = panel(PanelShape.DOTS, Area(8, 0, 4, 2))
        assertTrue(markShapes(1, free3, AspectClass.SQUARE, words.copy(panels = listOf(free3)), PlanType.DIAGONAL, line).isNotEmpty(), "the same word on free cells is drawn")
    }

    // ---- the badge, where the engine really draws it ----

    /**
     * The example plan with a tilted burst in the top right corner of its square layout and a panel of [word] over the
     * four columns and rows beside it.
     */
    private fun badgedPlan(word: PanelShape): LayoutPlan = basePlan.withShape(AspectClass.SQUARE) { layout ->
        layout.copy(
            badge = Badge(Area(10, 0, 2, 2), BadgeStyle.BURST, FillRole.ACCENT, -8),
            panels = layout.panels + Panel(word, Area(8, 0, 4, 4), Role.SECONDARY, 100, false)
        )
    }

    @Test
    fun `a mark keeps off the cells the tilted badge is really drawn on, which are more than the cells of its area`() {
        val formats = builtInFormats().filter { aspectClassOf(it) == AspectClass.SQUARE }
        var badges = 0
        var marks = 0

        for (word in listOf(PanelShape.DOTS, PanelShape.HATCH)) {
            val plan = badgedPlan(word)
            assertEquals(emptyList(), checkPlan(plan), word.word)
            val template = compiled(plan)

            for (brand in exampleBrands)
                for (format in formats) {
                    val label = "${word.word} ${brand.id} ${format.id}"
                    val built = assertIs<BuildResult.Built>(
                        buildDocument(
                            template,
                            format,
                            brand.content(brand.products.first(), "en"),
                            brand.tokens,
                            exampleFonts
                        ),
                        label
                    )
                    val badge = built.document.layers.filterIsInstance<Layer.Badge>().singleOrNull() ?: continue
                    badges++
                    val covered = turned(Box(badge.x, badge.y, badge.width, badge.height), badge.rotation)

                    for (mark in built.document.layers.filterIsInstance<Layer.Shape>().filter { isMarkSlot(it.slot) }) {
                        marks++
                        ensure(!overlapsBy(Box(mark.x, mark.y, mark.width, mark.height), covered)) { "$label: ${mark.slot} lies on the badge: ${mark.x} ${mark.y} ${mark.width} ${mark.height} against $covered" }
                    }
                }
        }

        println("MEASURED checked $marks marks against $badges drawn badges")
        assertTrue(badges > 0, "a badge was drawn at some size, so the check had something to keep off")
        assertTrue(marks > 0, "and marks were drawn beside it")
    }

    // ---- the cap and the sameness ----

    private val sixMarks = listOf(
        PanelShape.DOTS,
        PanelShape.HATCH,
        PanelShape.PERFORATION,
        PanelShape.BARCODE,
        PanelShape.RAYS,
        PanelShape.CHEVRONS
    )

    @Test
    fun `the thinning shares what is left of the 32 shapes evenly among the marks, whatever they want`() {
        assertEquals(listOf(3, 6, 6, 6, 6, 5), shareOut(listOf(3, 8, 10, 12, 14, 15), 32))
        assertEquals(listOf(5, 5, 5), shareOut(listOf(5, 5, 5), 32), "no more than each wants")
        assertEquals(listOf(10, 10), shareOut(listOf(15, 12), 20))
        assertEquals(listOf(2, 18), shareOut(listOf(2, 30), 20), "what a small one leaves goes to the big one")
        assertEquals(listOf(7, 6, 6), shareOut(listOf(15, 15, 15), 19), "the odd one goes to the earliest")
        assertEquals(listOf(0, 0), shareOut(listOf(4, 4), 0))
        assertEquals(emptyList(), shareOut(emptyList(), 10))

        for (budget in 0..40)
            for (counts in listOf(listOf(15, 14, 12), listOf(1, 16, 16, 16), listOf(16), listOf(0, 9, 9), listOf(16, 16, 16, 16, 16, 16))) {
                val shares = shareOut(counts, budget)
                assertTrue(
                    shares.sum() <= budget && shares.zip(counts).all { (s, c) -> s in 0..c },
                    "$counts $budget: $shares"
                )
                assertEquals(
                    minOf(budget, counts.sum()),
                    shares.sum(),
                    "all of the budget is used while a mark wants more: $counts $budget"
                )
            }
    }

    /**
     * The landscape of the example plan with six marks over the right half, which is free of words, and the picture
     * moved to the top left.
     */
    private fun sixMarkPlan(): LayoutPlan = basePlan.withShape(AspectClass.LANDSCAPE) { layout ->
        val areas = listOf(
            Area(6, 0, 6, 6),
            Area(6, 0, 6, 4),
            Area(6, 6, 6, 6),
            Area(6, 8, 6, 4),
            Area(6, 0, 6, 6),
            Area(6, 6, 6, 6)
        )
        layout.copy(
            panels = sixMarks.zip(areas).map { (word, area) -> panel(word, area) },
            picture = layout.picture?.copy(area = Area(0, 0, 6, 3)),
            badge = null
        )
    }

    @Test
    fun `six marks in one shape stay at 32 shapes or fewer, each is thinned and keeps both ends of its motif, and the template passes the template check`() {
        val plan = sixMarkPlan()
        assertEquals(emptyList(), checkPlan(plan))
        val template = compiled(plan)
        assertEquals(emptyList(), templateProblems(template))
        val shapes = template.layouts.getValue(AspectClass.LANDSCAPE).shapes
        assertTrue(shapes.size in 25..MAX_LAYOUT_SHAPES, "${shapes.size} shapes")
        val layout = plan.layouts.landscape

        for ((i, panel) in layout.panels.withIndex()) {
            val kept = shapes.filter { it.slot.startsWith("panel-${i + 1}-m") }
            val whole = decorShapes(
                i + 1,
                panel,
                AspectClass.LANDSCAPE,
                layout.copy(panels = listOf(panel)),
                PlanType.DIAGONAL
            ).map { it.box to it.points }
            val order = kept.map { whole.indexOf(it.box to it.points) }
            assertTrue(kept.size >= 3, "${panel.shape.word} keeps ${kept.size}")
            assertTrue(
                order.all { it >= 0 } && order == order.sorted() && order.distinct().size == order.size,
                "${panel.shape.word}: in order, from the whole motif: $order"
            )

            if (kept.size < whole.size) {
                assertEquals(0, order.first(), "${panel.shape.word} keeps its first")
                assertEquals(whole.lastIndex, order.last(), "${panel.shape.word} keeps its last")
            }
        }
    }

    @Test
    fun `the plain panels count against the 32, so a layout with three arcs keeps fewer marks`() {
        val six = sixMarkPlan()
        val plan = six.withShape(AspectClass.LANDSCAPE) { it.copy(panels = listOf(panel(PanelShape.ARCS, Area(7, 0, 4, 4), over = false)) + it.panels.take(5)) }
        assertEquals(emptyList(), checkPlan(plan))
        val shapes = compiled(plan).layouts.getValue(AspectClass.LANDSCAPE).shapes
        assertEquals(MAX_LAYOUT_SHAPES, shapes.size, "the three circles and 29 marks fill the layout")
        assertEquals(3, shapes.count { it.slot.startsWith("panel-1") }, "the three circles of the arcs are kept whole")
    }

    @Test
    fun `the same plan always gives the same shapes and the same bytes, and no mark makes more than 16 shapes`() {
        val plan = sixMarkPlan()
        assertEquals(encodeTemplate(compiled(plan)), encodeTemplate(compiled(plan)))
        assertEquals(compiled(plan).layouts, compiled(plan).layouts)

        for (shape in planShapes)
            for (word in allWords)
                for (area in samples.take(40)) {
                    val panel = panel(word, area)
                    assertTrue(
                        decorShapes(1, panel, shape, layoutOf(shape, listOf(panel)), PlanType.ORBIT).size <= MAX_MARK_SHAPES,
                        "$word $area ${shape.word}"
                    )
                }

        val a = marksOf(PanelShape.RAYS, Area(6, 0, 6, 6))
        assertEquals(a, marksOf(PanelShape.RAYS, Area(6, 0, 6, 6)))
        assertNotEquals(a, marksOf(PanelShape.RAYS, Area(6, 0, 6, 5)))
    }

    // ---- a mark never makes a plan refused ----

    @Test
    fun `a mark of every word over the words, the legal line, the button, the badge, the logo and the picture is not refused and compiles to shapes that avoid them`() {
        var plan = basePlan

        for (shape in planShapes)
            plan = plan.withShape(shape) { layout ->
                layout.copy(panels = allWords.take(MAX_PANELS).mapIndexed { i, word -> panel(word, Area(0, 0, 12, 12), over = i > 0) })
            }

        assertEquals(emptyList(), checkPlan(plan), "the plan rules refuse nothing for a mark")
        val template = compiled(plan)
        assertEquals(emptyList(), templateProblems(template))

        for (shape in planShapes) {
            val layout = checkNotNull(plan.layouts[shape])
            val banned = forbidden(layout, shape)
            val marks = template.layouts.getValue(shape).shapes.filter { isMarkSlot(it.slot) }

            for (mark in marks)
                for (format in sizesOf(shape))
                    ensure(banned.none { cellsOf(mark, format).shares(it) }) { "${shape.word} ${mark.slot} at ${format.width}x${format.height}" }
        }
    }

    @Test
    fun `a plan with marks compiles to the same hero, words and badge as the plan without them, and its shapes are the marks`() {
        val marked = sixMarkPlan()
        val without = marked.withShape(AspectClass.LANDSCAPE) { it.copy(panels = emptyList()) }
        val withMarks = compiled(marked).layouts.getValue(AspectClass.LANDSCAPE)
        val plain = compiled(without).layouts.getValue(AspectClass.LANDSCAPE)
        assertEquals(plain.hero, withMarks.hero)
        assertEquals(plain.stacks.map { it.id to it.items }, withMarks.stacks.map { it.id to it.items })
        assertEquals(plain.stacks, withMarks.stacks, "the columns of words, boxes included")
        assertEquals(plain.badge, withMarks.badge)
        assertTrue(
            plain.shapes.isEmpty() && withMarks.shapes.isNotEmpty() && withMarks.shapes.all { isMarkSlot(it.slot) }
        )
        assertIs<PlanResult.Ok<*>>(compilePlan(marked, "made-marks"))
    }

    @Test
    fun `the mark words are marks, the lean words and every other word are not, and a lean is a band to the band rules`() {
        assertEquals(allWords.toSet(), MARK_WORDS)
        assertEquals(PanelShape.entries.size - 9, PanelShape.entries.count { !it.isMark })
        assertFalse(PanelShape.LEAN_RIGHT.isMark || PanelShape.LEAN_LEFT.isMark)
        assertTrue(PanelShape.LEAN_RIGHT.isBand && PanelShape.LEAN_LEFT.isBand && PanelShape.LEAN_RIGHT.isDecor)
        assertFalse(PanelShape.LEAN_RIGHT.isLine)
    }
}
