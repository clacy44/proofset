package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.Crop
import io.github.clacy44.creative.pipeline.document.ShapeKind
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.format.customFormat
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.layoutClassOf
import io.github.clacy44.creative.pipeline.template.layout.layoutFormatOf
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.Area
import io.github.clacy44.creative.pipeline.template.plan.Frac
import io.github.clacy44.creative.pipeline.template.plan.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.LayoutPlan
import io.github.clacy44.creative.pipeline.template.plan.MAX_ZOOM
import io.github.clacy44.creative.pipeline.template.plan.MIN_ZOOM
import io.github.clacy44.creative.pipeline.template.plan.PICTURE_FIT_MARGIN
import io.github.clacy44.creative.pipeline.template.plan.PICTURE_MAX_COVERED
import io.github.clacy44.creative.pipeline.template.plan.PICTURE_MAX_CUT
import io.github.clacy44.creative.pipeline.template.plan.PICTURE_MAX_MASKED
import io.github.clacy44.creative.pipeline.template.plan.PICTURE_MIN_MARGIN
import io.github.clacy44.creative.pipeline.template.plan.PICTURE_MIN_SIZE
import io.github.clacy44.creative.pipeline.template.plan.PICTURE_MIN_SIZE_NARROW
import io.github.clacy44.creative.pipeline.template.plan.Panel
import io.github.clacy44.creative.pipeline.template.plan.PanelShape
import io.github.clacy44.creative.pipeline.template.plan.Picture
import io.github.clacy44.creative.pipeline.template.plan.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.Role
import io.github.clacy44.creative.pipeline.template.plan.acceptPlan
import io.github.clacy44.creative.pipeline.template.plan.codec.PlanOk
import io.github.clacy44.creative.pipeline.template.plan.compiler.basePlan
import io.github.clacy44.creative.pipeline.template.plan.compiler.compiled
import io.github.clacy44.creative.pipeline.template.plan.compiler.planText
import io.github.clacy44.creative.pipeline.template.plan.compiler.proofCampaignOf
import io.github.clacy44.creative.pipeline.template.plan.compiler.withShape
import io.github.clacy44.creative.pipeline.template.plan.cropOf
import io.github.clacy44.creative.pipeline.template.plan.fitPlan
import io.github.clacy44.creative.pipeline.template.plan.fitSentence
import io.github.clacy44.creative.pipeline.template.plan.located
import io.github.clacy44.creative.pipeline.template.plan.locatedAt
import io.github.clacy44.creative.pipeline.template.plan.measurePicture
import io.github.clacy44.creative.pipeline.template.plan.measurePictureRules
import io.github.clacy44.creative.pipeline.template.plan.measured
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.pictureProblems
import io.github.clacy44.creative.pipeline.template.plan.planShapes
import io.github.clacy44.creative.pipeline.template.plan.sizeFloor
import io.github.clacy44.creative.pipeline.template.plan.smallestWindowSentence
import io.github.clacy44.creative.pipeline.template.plan.smallestWindowSentences
import io.github.clacy44.creative.pipeline.template.plan.windowGuides
import io.github.clacy44.creative.pipeline.template.plan.word
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.jupiter.api.Tag

private const val SEEDED_PACK_SHOT = "examples/migasol/assets/hot-cake-mix/reference.png"
private const val SEEDED_SCENE = "examples/migasol/assets/maple-style-syrup/generated-1x1-850832e7.jpg"
private const val PLAN_FOLDER = "src/test/resources/layout-live-batch/"

/** The studio sets zoom and focus of a pack shot's window itself; the model chooses the window. */
@Tag("slow")
class PlanFitTest {
    private val photo: PictureFacts by lazy { measurePicture(ImageIO.read(Path.of(SEEDED_PACK_SHOT).toFile())) }
    private val scene: PictureFacts by lazy { measurePicture(ImageIO.read(Path.of(SEEDED_SCENE).toFile())) }
    private val copy get() = proofCampaignOf(migasol).copy.getValue("en")
    private val packShot get() = listOf(LabeledFacts("product 1", "hero/hot-cake-mix", photo))
    private val squares get() = builtInFormats().filter { layoutClassOf(it) == AspectClass.SQUARE }

    private fun accept(plan: LayoutPlan) = AcceptedPlan(plan, compiled(plan))

    private fun fit(accepted: AcceptedPlan, pictures: List<LabeledFacts> = packShot) = fitPlan(
        accepted,
        builtInFormats(),
        copy,
        migasol.tokens,
        exampleFonts,
        pictures
    )

    private fun problems(accepted: AcceptedPlan) = pictureProblems(
        accepted.template,
        builtInFormats(),
        copy,
        migasol.tokens,
        exampleFonts,
        packShot
    )

    /** The example plan whose square shape has no panel over its window and the picture [picture]. */
    private fun squareWith(picture: Picture?): AcceptedPlan = accept(
        basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = it.panels.take(1), picture = picture) }
    )

    // The example plan's square shape keeps its words in the left six columns, so the windows are in the right half,
    // clear of the artboard's edges.
    private val plainWindow = Area(6, 2, 5, 8)
    private val archWindow = Area(6, 2, 5, 9)
    private val circleWindow = Area(6, 2, 5, 6)

    /**
     * The example plan with [picture] as the window of [shape], and nothing near it: no panel, no badge, and the words
     * and the legal line in the foot of the artboard (the compiler refuses words that sit on the picture). The windows
     * given here begin at row 1, so that all four of their edges lie inside the artboard: the fit reads the gaps and
     * the sizes in the window's own proportions, so where a window stands inside the artboard makes no difference to
     * it.
     */
    private fun windowOnly(shape: AspectClass, picture: Picture): AcceptedPlan =
        accept(basePlan.withShape(shape) { it.copy(panels = emptyList(), picture = picture, text = it.text.copy(area = Area(0, 7, 12, 3)), legal = it.legal.copy(area = Area(0, 10, 12, 2)), badge = null) })

    private fun pictureOf(accepted: AcceptedPlan, shape: AspectClass = AspectClass.SQUARE) = assertNotNull(
        accepted.plan.layouts[shape]?.picture
    )

    // ---- the pair of words and numbers the fit tries is the crop the compiler writes ----

    @Test
    fun `the crop the fit tries for a focus word and a zoom is the crop the compiler writes into the hero of the template`() {
        for (focus in PictureFocus.entries) for (zoom in listOf(MIN_ZOOM, 105, 145, MAX_ZOOM)) {
            val template = squareWith(Picture(plainWindow, PictureMask.NONE, focus, zoom)).template
            val hero = assertNotNull(template.layouts.getValue(AspectClass.SQUARE).hero)
            assertEquals(Crop(hero.focusX, hero.focusY, hero.zoom), cropOf(focus, zoom), "$focus $zoom")
        }
    }

    // ---- the fit, worked out on paper for a plain window ----

    /**
     * What the cover math gives on paper for [area] of each square size: the pairs that keep the product whole and
     * clear, and the least share it is drawn at.
     */
    private fun worked(area: Area, own: Pair<PictureFocus, Int>, margin: Double): Pair<PictureFocus, Int>? {
        val subject = assertNotNull(photo.subject)
        val pw = photo.width.toDouble()
        val ph = photo.height.toDouble()
        val trials = PictureFocus.entries.flatMap { focus -> (MIN_ZOOM..MAX_ZOOM step 5).map { focus to it } }.plus(own).distinct().mapNotNull { (focus, zoom) ->
            val sizes = squares.map { format ->
                val w = layoutFormatOf(format).width.toDouble()
                val h = layoutFormatOf(format).height.toDouble()
                val window = Box(area.x / 12.0 * w, area.y / 12.0 * h, area.w / 12.0 * w, area.h / 12.0 * h)
                val scale = max(window.width / pw, window.height / ph) * zoom / 100.0
                val srcW = window.width / scale
                val srcH = window.height / scale
                val fx = when (focus) { PictureFocus.LEFT -> 0.3; PictureFocus.RIGHT -> 0.7; else -> 0.5 }
                val fy = when (focus) { PictureFocus.TOP -> 0.3; PictureFocus.BOTTOM -> 0.7; else -> 0.5 }
                val sx = (fx * pw - srcW / 2).coerceIn(0.0, pw - srcW)
                val sy = (fy * ph - srcH / 2).coerceIn(0.0, ph - srcH)
                val left = window.x + (subject.x * pw - sx) * scale
                val top = window.y + (subject.y * ph - sy) * scale
                val right = left + subject.w * pw * scale
                val bottom = top + subject.h * ph * scale
                // Every edge of this window lies inside the artboard, so every gap counts.
                val gaps = listOf(
                    (left - window.x) / window.width,
                    (window.x + window.width - right) / window.width,
                    (top - window.y) / window.height,
                    (window.y + window.height - bottom) / window.height
                )
                if (gaps.min() < margin - 1e-9) null else max((right - left) / w, (bottom - top) / h)
            }
            if (sizes.any { it == null }) null else Triple(focus, zoom, sizes.filterNotNull().min())
        }
        return trials
            .sortedWith(
                compareBy(
                    { -(it.third * 1e9).roundToLong() },
                    { if (it.first to it.second == own) 0 else 1 },
                    { it.second },
                    { it.first.ordinal }
                )
            )
            .firstOrNull()
            ?.let { it.first to it.second }
    }

    @Test
    fun `for a plain window the fit picks the pair that the cover math draws largest with 7 percent clear, and the pair is the one the rules measure as whole and clear`() {
        val own = PictureFocus.CENTER to MIN_ZOOM
        val accepted = squareWith(Picture(plainWindow, PictureMask.NONE, own.first, own.second))
        val expected = assertNotNull(worked(plainWindow, own, PICTURE_FIT_MARGIN))
        val fitted = fit(accepted)
        assertEquals(listOf(AspectClass.SQUARE), fitted.shapes.filter { it == AspectClass.SQUARE })
        val picture = pictureOf(fitted.accepted)
        assertEquals(expected, picture.focus to picture.zoom)
        // By hand: the window is 450 by 720 pixels in the 1080 square. At zoom 130 the photograph covers it at 0.746 of
        // its own size, so the carton, 396 by 696 pixels of the photograph, is 296 by 520 pixels, which leaves 17
        // percent of the width clear on each side. With the focus at the center its foot is 3.2 percent of the window's
        // height from the window's foot, short of 7; with the focus at the bottom the head is 9.7 and the foot 18.2
        // percent clear. At zoom 135 the head is 6.2.
        assertEquals(PictureFocus.BOTTOM to 130, picture.focus to picture.zoom)
        assertEquals(plainWindow, picture.area, "the window is the answer's own")
        assertEquals(PictureMask.NONE, picture.mask)
        // The rules have nothing to say of the square shape, and every square size keeps 7 percent clear.
        assertEquals(emptyList(), problems(fitted.accepted).filter { it.startsWith("square ") })
        val heroes = measurePictureRules(
            fitted.accepted.template,
            squares,
            copy,
            migasol.tokens,
            exampleFonts,
            packShot
        ).heroes
        assertEquals(squares.size, heroes.size)
        assertTrue(
            heroes.all { it.cut <= 1e-9 && (it.margin ?: 1.0) >= PICTURE_FIT_MARGIN - 1e-9 },
            heroes.map { it.margin }.toString()
        )
        // And it draws the product larger than the answer's own pair did.
        val before = measurePictureRules(accepted.template, squares, copy, migasol.tokens, exampleFonts, packShot)
            .heroes
            .minOf { it.size }
        assertTrue(heroes.minOf { it.size } > before, "${heroes.minOf { it.size }} against $before")
    }

    @Test
    fun `a product on its own backdrop is fitted as a pack shot is, to the same pair, and the rules find nothing of the fitted square shape`() {
        val own = PictureFocus.CENTER to MIN_ZOOM
        val accepted = squareWith(Picture(plainWindow, PictureMask.NONE, own.first, own.second))
        val product = listOf(
            LabeledFacts("product 1", "hero/hot-cake-mix", photo.copy(kind = PictureKind.PRODUCT, ground = null))
        )
        val asPackShot = fit(accepted)
        val fitted = fit(accepted, product)
        assertEquals(asPackShot.shapes, fitted.shapes)
        assertEquals(listOf(AspectClass.SQUARE), fitted.shapes.filter { it == AspectClass.SQUARE })
        val picture = pictureOf(fitted.accepted)
        assertEquals(pictureOf(asPackShot.accepted), picture)
        assertEquals(PictureFocus.BOTTOM to 130, picture.focus to picture.zoom)
        val found = pictureProblems(
            fitted.accepted.template,
            builtInFormats(),
            copy,
            migasol.tokens,
            exampleFonts,
            product
        )
        assertEquals(emptyList(), found.filter { it.startsWith("square ") })
        assertEquals(problems(asPackShot.accepted), found, "the rules judge the product as they judge the pack shot")
    }

    // ---- the same for a window with a mask: the whole product is inside the mask ----

    /**
     * The window of [area] with [mask] in [format]: the area's box, or for a circle the largest square in the middle of
     * it (every window used here is inside the artboard).
     */
    private fun windowOf(area: Area, mask: PictureMask, format: Format): Box {
        // The story is laid out at its virtual frame (StoryFrame.kt) and set below its covered top band.
        val built = layoutFormatOf(format)
        val shift = if (built != format) checkNotNull(format.safeArea).top else 0.0
        val w = built.width.toDouble()
        val h = built.height.toDouble()
        val box = Box(area.x / 12.0 * w, shift + area.y / 12.0 * h, area.w / 12.0 * w, area.h / 12.0 * h)
        if (mask != PictureMask.CIRCLE) return box
        val side = min(box.width, box.height)
        return Box(box.x + (box.width - side) / 2, box.y + (box.height - side) / 2, side, side)
    }

    /**
     * The best pair by the rules' own measures, one compiled template for each pair: whole, inside the mask, clear by
     * [margin]; with [grown] also with the four corners of the product, grown by 7 percent of the window's width and
     * height, inside the mask's outline. Null when no pair does, and with the pair's size.
     */
    private fun measured(
        area: Area,
        mask: PictureMask,
        own: Pair<PictureFocus, Int>,
        margin: Double,
        grown: Boolean
    ): Pair<Pair<PictureFocus, Int>, Double>? {
        val kind = if (mask == PictureMask.ARCH) ShapeKind.ARCH else ShapeKind.ELLIPSE
        val trials = PictureFocus.entries.flatMap { focus -> (MIN_ZOOM..MAX_ZOOM step 5).map { focus to it } }.plus(own).distinct().mapNotNull { (focus, zoom) ->
            val template = squareWith(Picture(area, mask, focus, zoom)).template
            val heroes = measurePictureRules(template, squares, copy, migasol.tokens, exampleFonts, packShot).heroes
            val whole = heroes.all { it.cut <= 1e-9 && it.masked <= 0.0 && (it.margin ?: 1.0) >= margin - 1e-9 }
            val clear = !grown || heroes.zip(squares).all { (hero, format) ->
                val window = windowOf(area, mask, format)
                val outline = shapePath(kind, window, 0.0, emptyList())
                val d = hero.drawn
                val dx = PICTURE_FIT_MARGIN * window.width
                val dy = PICTURE_FIT_MARGIN * window.height
                listOf(
                    d.x - dx to d.y - dy,
                    d.x + d.width + dx to d.y - dy,
                    d.x - dx to d.y + d.height + dy,
                    d.x + d.width + dx to d.y + d.height + dy
                ).all { outline.contains(it.first, it.second) }
            }
            if (whole && clear) Triple(focus, zoom, heroes.minOf { it.size }) else null
        }
        return trials
            .sortedWith(
                compareBy(
                    { -(it.third * 1e9).roundToLong() },
                    { if (it.first to it.second == own) 0 else 1 },
                    { it.second },
                    { it.first.ordinal }
                )
            )
            .firstOrNull()
            ?.let { (it.first to it.second) to it.third }
    }

    /**
     * The pair the fit is to choose, worked out from [measured]: the 7 percent tier when it draws the product at the
     * size floor, otherwise the largest with 3 percent clear.
     */
    private fun expectedFit(area: Area, mask: PictureMask, own: Pair<PictureFocus, Int>): Pair<PictureFocus, Int>? {
        val clear = measured(area, mask, own, PICTURE_FIT_MARGIN, grown = true)
        if (clear != null && clear.second >= PICTURE_MIN_SIZE - 1e-9) return clear.first
        return (measured(area, mask, own, PICTURE_MIN_MARGIN, grown = false) ?: clear)?.first
    }

    private fun maskCase(area: Area, mask: PictureMask, pinned: Pair<PictureFocus, Int>) {
        val own = PictureFocus.CENTER to MIN_ZOOM
        val fitted = fit(squareWith(Picture(area, mask, own.first, own.second)))
        val picture = pictureOf(fitted.accepted)
        assertEquals(assertNotNull(expectedFit(area, mask, own)), picture.focus to picture.zoom, mask.toString())
        assertEquals(pinned, picture.focus to picture.zoom, mask.toString())
        assertEquals(emptyList(), problems(fitted.accepted).filter { it.startsWith("square ") }, mask.toString())
    }

    // With 7 percent clear to the arch's outline at the carton's corners (not only to the window's box) the arch takes
    // CENTER 115, where the box alone gave BOTTOM 130.
    @Test
    fun `for an arch window the fit picks the pair that draws the product largest, whole and inside the arch`() = maskCase(archWindow, PictureMask.ARCH, PictureFocus.CENTER to 115)

    // The same clearance to the circle leaves no pair at the 7 percent tier that draws the product at the 28 percent
    // floor, so the largest with 3 percent clear is taken: BOTTOM 135, where BOTTOM 130 was the 7 percent pair when
    // only the box was measured.
    @Test
    fun `for a circle window the fit picks the pair that draws the product largest, whole and inside the circle`() = maskCase(circleWindow, PictureMask.CIRCLE, PictureFocus.BOTTOM to 135)

    // ---- nothing to fit ----

    @Test
    fun `when no pair keeps the product whole the answer's own zoom and focus stay, and the rules refuse the window as they did`() {
        val own = Picture(Area(6, 0, 6, 3), PictureMask.NONE, PictureFocus.LEFT, 137)
        val accepted = squareWith(own)
        val fitted = fit(accepted)
        assertEquals(emptyList(), fitted.shapes.filter { it == AspectClass.SQUARE })
        assertEquals(own, pictureOf(fitted.accepted))
        assertTrue(
            problems(fitted.accepted).any { it.startsWith("square picture") && "is cut at" in it },
            problems(fitted.accepted).toString()
        )
    }

    @Test
    fun `a scene is not fitted, and neither is a campaign with no photograph at all, and the plan that comes back is the one that went in`() {
        val accepted = squareWith(Picture(plainWindow, PictureMask.NONE, PictureFocus.CENTER, MIN_ZOOM))
        val sceneOnly = fit(accepted, listOf(LabeledFacts("product 1", "hero/syrup", scene)))
        assertEquals(emptyList(), sceneOnly.shapes)
        assertTrue(sceneOnly.accepted === accepted)
        val none = fit(accepted, emptyList())
        assertEquals(emptyList(), none.shapes)
        assertTrue(none.accepted === accepted)
    }

    @Test
    fun `a shape with no picture is left without one, and fitting a fitted plan changes nothing more`() {
        val noPicture = squareWith(null)
        assertNull(pictureOf0(noPicture))
        assertNull(pictureOf0(fit(noPicture).accepted))
        val once = fit(squareWith(Picture(plainWindow, PictureMask.NONE, PictureFocus.CENTER, MIN_ZOOM)))
        val twice = fit(once.accepted)
        assertEquals(emptyList(), twice.shapes)
        assertEquals(once.accepted.plan, twice.accepted.plan)
    }

    private fun pictureOf0(accepted: AcceptedPlan) = accepted.plan.layouts.square.picture

    @Test
    fun `a shape where the fitted pair would put a panel over the product that the answer's own pair left clear is left with the answer's own pair`() {
        // A window of 4 by 4 cells, the top row of it under a strip. The window is too small to draw the product at the
        // size floor with any pair (the largest that leaves 3 percent clear, BOTTOM 115, draws it at 21.3 percent), so
        // no pair at the floor is clear of the strip and the fit offers that pair, as it did before the clear choice.
        // In the 1080 square it draws the product from 252 to 482 pixels, under the strip's 180 to 270; the answer's
        // own pair draws it from 290 to 489 (CENTER 100, 18.5 percent, under the floor and clear of the strip).
        val own = Picture(Area(6, 2, 4, 4), PictureMask.NONE, PictureFocus.CENTER, MIN_ZOOM)
        val strip = Panel(PanelShape.RECT, Area(6, 2, 4, 1), Role.ACCENT, 100, overPicture = true)
        fun planWith(panel: Panel) = basePlan
            .withShape(AspectClass.SQUARE) { it.copy(panels = it.panels.take(1) + panel, picture = own) }
            .let { accept(it) }
        val covered = planWith(strip)
        assertTrue(measurePictureRules(covered.template, squares, copy, migasol.tokens, exampleFonts, packShot).heroes.all { it.covered <= PICTURE_MAX_COVERED }, "the answer's own pair leaves the product clear")
        val kept = fit(covered)
        assertEquals(emptyList(), kept.shapes.filter { it == AspectClass.SQUARE })
        assertEquals(own, pictureOf(kept.accepted))
        // The same strip drawn under the picture covers nothing, and the control with no strip at all: both are fitted.
        for (clear in listOf(planWith(strip.copy(overPicture = false)), squareWith(own))) {
            assertEquals(PictureFocus.BOTTOM to 115, pictureOf(fit(clear).accepted).let { it.focus to it.zoom })
        }
        // And what the fit would have done to the covered one is what it did to the control: the strip is the only
        // reason it stayed.
        val fittedWithStrip = measurePictureRules(compiled(basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = it.panels.take(1) + strip, picture = own.copy(focus = PictureFocus.BOTTOM, zoom = 115)) }), squares, copy, migasol.tokens, exampleFonts, packShot).heroes
        assertTrue(fittedWithStrip.any { it.covered > PICTURE_MAX_COVERED }, "the fitted pair would have put the strip over the product")
    }

    // ---- the product is kept clear of what is drawn over the picture ----

    /**
     * One pair as the rules measure it, plan by plan: the least margin, size and cover over every size, and whether the
     * located scene is whole, with 3 percent added to its box.
     */
    private class Measured(
        val pair: Pair<PictureFocus, Int>,
        val own: Boolean,
        val margin: Double,
        val size: Double,
        val whole: Boolean,
        val clear: Boolean,
        val sceneShown: Boolean
    )

    /**
     * What the fit's clear choice is worked out as from the rules' own measures: every pair of the grid and [own], each
     * in a compiled template of [panels] over a plain window [area].
     */
    private fun measuredPairs(
        area: Area,
        panels: List<Panel>,
        own: Pair<PictureFocus, Int>,
        pictures: List<LabeledFacts>
    ): List<Measured> {
        val padded = pictures.map { p ->
            val box = p.facts.subject!!
            if (!p.facts.located) p else LabeledFacts(p.label, p.asset, p.facts.locatedAt(Frac(maxOf(0.0, box.x - 0.03 * box.w), maxOf(0.0, box.y - 0.03 * box.h),
                minOf(1.0, box.x + box.w * 1.03) - maxOf(0.0, box.x - 0.03 * box.w), minOf(1.0, box.y + box.h * 1.03) - maxOf(0.0, box.y - 0.03 * box.h))))
        }
        return PictureFocus.entries.flatMap { focus -> (MIN_ZOOM..MAX_ZOOM step 5).map { focus to it } }.plus(own).distinct().map { (focus, zoom) ->
            val template = accept(basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = it.panels.take(1) + panels, picture = Picture(area, PictureMask.NONE, focus, zoom)) }).template
            val heroes = measurePictureRules(template, squares, copy, migasol.tokens, exampleFonts, pictures).heroes
            val shown = measurePictureRules(template, squares, copy, migasol.tokens, exampleFonts, padded).heroes
            val pack = heroes.filter { !it.scene }
            Measured(
                focus to zoom, (focus to zoom) == own, pack.minOf { it.margin ?: 1.0 }, pack.minOf { it.size }, pack.all { it.cut <= 1e-9 },
                heroes.all { it.covered <= PICTURE_MAX_COVERED }, shown.filter { it.scene }.all { it.cut <= 1e-9 && it.covered <= PICTURE_MAX_COVERED && it.masked <= 0.0 }
            )
        }
    }

    /**
     * The fit's choice among [pairs] that pass [accepts]: the largest with 7 percent clear when it draws the product at
     * the floor, else the largest with 3 percent clear.
     */
    private fun choiceOf(pairs: List<Measured>, accepts: (Measured) -> Boolean): Measured? {
        fun largest(margin: Double) = pairs.filter { it.whole && it.margin >= margin - 1e-9 && accepts(it) }
            .sortedWith(
                compareBy(
                    { -(it.size * 1e9).roundToLong() },
                    { if (it.own) 0 else 1 },
                    { it.pair.second },
                    { it.pair.first.ordinal }
                )
            ).firstOrNull()
        val clear = largest(PICTURE_FIT_MARGIN)
        return if (clear != null && clear.size >= PICTURE_MIN_SIZE - 1e-9) clear else largest(PICTURE_MIN_MARGIN) ?: clear
    }

    private val strip = Panel(PanelShape.RECT, Area(6, 3, 5, 1), Role.ACCENT, 100, overPicture = true)

    @Test
    fun `a panel over the picture that covers the product at the pair the fit would take moves the fit to the largest pair at the size floor that keeps the product clear of it`() {
        // The strip is the whole width of the window, in its fourth row: BOTTOM 130 draws the product from 250 to 770
        // pixels of the 1080 square, so the strip covers a sixth of it.
        val own = PictureFocus.CENTER to MIN_ZOOM
        val plan = accept(basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = it.panels.take(1) + strip, picture = Picture(plainWindow, PictureMask.NONE, own.first, own.second)) })
        val measured = measuredPairs(plainWindow, listOf(strip), own, packShot)
        val today = assertNotNull(choiceOf(measured) { true })
        assertEquals(PictureFocus.BOTTOM to 130, today.pair)
        assertTrue(!today.clear, "the pair the fit took before covers the product")
        val expected = assertNotNull(choiceOf(measured) { it.clear })
        assertTrue(
            expected.size >= PICTURE_MIN_SIZE - 1e-9,
            "a clear pair at the floor exists: ${expected.pair} at ${expected.size}"
        )
        assertNotEquals(today.pair, expected.pair)
        val fitted = fit(plan)
        assertTrue(AspectClass.SQUARE in fitted.shapes)
        assertEquals(expected.pair, pictureOf(fitted.accepted).let { it.focus to it.zoom })
        assertEquals(
            emptyList(),
            problems(fitted.accepted).filter { it.startsWith("square ") },
            "no panel covers the product in the fitted plan"
        )
        // By measure: CENTER 115 draws the product at 42.5 percent of the artboard, against 48.1 for BOTTOM 130, which
        // the strip covers.
        assertEquals(plainWindow, pictureOf(fitted.accepted).area, "the window is the answer's own")
    }

    @Test
    fun `where no pair at the size floor keeps the product clear of the panel the fit takes the pair it took before, and a panel under the picture or none changes nothing`() {
        // A panel across the middle of the window covers the product at every pair that is whole and large enough.
        val middle = Panel(PanelShape.RECT, Area(6, 4, 5, 4), Role.ACCENT, 100, overPicture = true)
        val own = PictureFocus.CENTER to MIN_ZOOM
        val measured = measuredPairs(plainWindow, listOf(middle), own, packShot)
        assertEquals(null, choiceOf(measured) { it.clear }?.takeIf { it.size >= PICTURE_MIN_SIZE - 1e-9 }, "no clear pair draws the product at the floor")
        fun planOf(panel: Panel?) = accept(basePlan.withShape(AspectClass.SQUARE) { it.copy(panels = it.panels.take(1) + listOfNotNull(panel), picture = Picture(plainWindow, PictureMask.NONE, own.first, own.second)) })
        val fitted = fit(planOf(middle))
        assertEquals(PictureFocus.BOTTOM to 130, pictureOf(fitted.accepted).let { it.focus to it.zoom })
        assertEquals(PictureFocus.BOTTOM to 130, pictureOf(fit(planOf(null)).accepted).let { it.focus to it.zoom })
        assertEquals(
            PictureFocus.BOTTOM to 130,
            pictureOf(fit(planOf(middle.copy(overPicture = false))).accepted).let { it.focus to it.zoom }
        )
    }

    // ---- a pack shot and a located scene together ----

    /**
     * The campaign's scene: its product lies in the left part of the photograph, which a zoomed-in window cuts when the
     * focus is not toward the left.
     */
    // 0.22 from the left, not 0.2: the story is a square-class size 1080 by 1138 (StoryFrame.kt), whose window is 5
    // percent taller and so shows a narrower slice of the photograph; at 0.2 no pair shows the scene's product whole in
    // all four square sizes.
    private val leftScene = LabeledFacts(
        "product 2",
        "hero/second",
        PictureFacts(photo.width, photo.height, PictureKind.SCENE, null, null).locatedAt(Frac(0.22, 0.2, 0.2, 0.5))
    )

    @Test
    fun `with a pack shot and a located scene the fit takes the largest pair that shows both products whole in every size, where the pair that is best for the pack shot cuts the scene's`() {
        // The plan starts at the pair the pack shot alone is fitted to, which cuts the scene's product at the left: a
        // fit that leaves it as it is fails below.
        val own = PictureFocus.BOTTOM to 130
        val plan = squareWith(Picture(plainWindow, PictureMask.NONE, own.first, own.second))
        val both = packShot + leftScene
        val alone = pictureOf(
            fit(squareWith(Picture(plainWindow, PictureMask.NONE, PictureFocus.CENTER, MIN_ZOOM)), packShot).accepted
        )
        assertEquals(PictureFocus.BOTTOM to 130, alone.focus to alone.zoom)
        // The rules' own measures of the square shape (pictureProblems gives at most 8 sentences over the five shapes,
        // and the other four shapes of the example plan have their own).
        fun heroes(accepted: AcceptedPlan) = measurePictureRules(
            accepted.template,
            squares,
            copy,
            migasol.tokens,
            exampleFonts,
            both
        ).heroes
        fun refused(accepted: AcceptedPlan) = heroes(accepted).filter { it.cut > PICTURE_MAX_CUT || it.masked > PICTURE_MAX_MASKED || it.covered > PICTURE_MAX_COVERED }
        val atAlone = heroes(accept(plan.plan.withShape(AspectClass.SQUARE) { it.copy(picture = alone) }))
        assertTrue(atAlone.filter { it.scene }.all { it.cut > PICTURE_MAX_CUT }, "the pair that is best for the pack shot cuts the scene's product in every square size: ${atAlone.map { it.cut }}")
        assertTrue(atAlone.filter { !it.scene }.all { it.cut <= PICTURE_MAX_CUT })
        val measured = measuredPairs(plainWindow, emptyList(), own, both)
        val expected = assertNotNull(choiceOf(measured) { it.clear && it.sceneShown })
        assertTrue(
            expected.size >= PICTURE_MIN_SIZE - 1e-9,
            "a pair at the floor shows both: ${expected.pair} at ${expected.size}"
        )
        val fitted = fit(plan, both)
        val picture = pictureOf(fitted.accepted)
        assertEquals(expected.pair, picture.focus to picture.zoom)
        assertTrue(AspectClass.SQUARE in fitted.shapes)
        assertNotEquals(alone.focus to alone.zoom, picture.focus to picture.zoom)
        assertNotEquals((PictureFocus.BOTTOM to 130), picture.focus to picture.zoom)
        assertEquals(
            emptyList(),
            refused(fitted.accepted).map { it.where + " " + it.label },
            "the rules find no cut, mask or cover of either product"
        )
        assertTrue(heroes(fitted.accepted).filter { !it.scene }.minOf { it.size } >= PICTURE_MIN_SIZE - 1e-9)
    }

    @Test
    fun `a campaign with a located scene and no panel over the picture, or with no located scene, is fitted for its pack shot as before`() {
        val own = PictureFocus.CENTER to MIN_ZOOM
        val plan = squareWith(Picture(plainWindow, PictureMask.NONE, own.first, own.second))
        // A scene with no located product is not asked about.
        val unlocated = LabeledFacts(
            "product 2",
            "hero/second",
            PictureFacts(photo.width, photo.height, PictureKind.SCENE, null, null)
        )
        assertEquals(
            PictureFocus.BOTTOM to 130,
            pictureOf(fit(plan, packShot + unlocated).accepted).let { it.focus to it.zoom }
        )
        // A scene whose product every pair shows (the whole photograph's middle) leaves the pack shot's pair as it was.
        val middle = LabeledFacts(
            "product 2",
            "hero/second",
            PictureFacts(photo.width, photo.height, PictureKind.SCENE, null, null).locatedAt(Frac(0.45, 0.4, 0.1, 0.2))
        )
        assertEquals(
            PictureFocus.BOTTOM to 130,
            pictureOf(fit(plan, packShot + middle).accepted).let { it.focus to it.zoom }
        )
    }

    // ---- the answers of the first live batch, judged again ----

    private fun answer(file: String) = assertIs<PlanOk<AcceptedPlan>>(
        acceptPlan(planText(PLAN_FOLDER + file + ".json"), "made-live-batch")
    ).value

    private val liveBatchArch = "live-batch-arch-product-too-small-in-tall-and-portrait"
    private val liveBatchDiagonal = "live-batch-diagonal-panels-over-the-product-in-five-shapes"
    private val liveBatchOrbit = "live-batch-orbit-product-too-small-in-tall-portrait-and-square"

    private val allShapes = planShapes.map { it.word }

    @Test
    fun `the arch answer of the live batch, whose products were too small, has its portrait window mended by the fit and its tall one, which is only four cells by three, passes the half-page once the story is a square size`() {
        val accepted = answer(liveBatchArch)
        // With the floors of 28 and 20 percent and no fit: the tall window and the portrait window.
        assertEquals(
            listOf(
                "tall picture (Half-page 300x600): the product is drawn at 16.6% of the artboard; it needs at least 20%; make the window larger",
                "portrait picture (Portrait social 1080x1350): the product is drawn at 24.3% of the artboard; it needs at least 28%; make the window larger"
            ),
            problems(accepted)
        )
        val fitted = fit(accepted)
        assertEquals(allShapes, fitted.shapes.map { it.word })
        // The story, a tall size, drew the product at 18.3% and kept the tall window refused; the half-page, the tall
        // shape alone, draws it above the floor once zoom and focus are fitted.
        assertEquals(emptyList(), problems(fitted.accepted))
        assertEquals(
            Area(4, 0, 4, 3),
            pictureOf(fitted.accepted, AspectClass.TALL).area,
            "the window is the answer's own"
        )
    }

    @Test
    fun `the diagonal answer of the live batch, whose panels lie over the product, is fitted and refused for the same panels, which no zoom or focus moves`() {
        val fitted = fit(answer(liveBatchDiagonal))
        assertEquals(allShapes, fitted.shapes.map { it.word })
        val found = problems(fitted.accepted)
        // The fit keeps the product clear of a panel where a pair at the size floor does: the landscape panel, which
        // covered 8 percent at the answer's own pair, no longer covers it.
        val covers = found.filter { " it covers " in it }
        assertEquals(
            listOf("skyscraper panel 1", "tall panel 3", "portrait panel 2", "square panel 1"),
            covers.map { it.substringBefore(" (") },
            found.toString()
        )
        // The thin leftover rule (R6a), which is newer than this answer, also finds a strip of the photograph in tall
        // and in portrait (PlanSliverRuleTest pins both for this answer): nothing else is found.
        val strips = found - covers.toSet()
        assertEquals(listOf("tall", "portrait"), strips.map { it.substringBefore(" (") }, found.toString())
        assertTrue(strips.all { " a strip of the photograph " in it }, found.toString())
        assertTrue(" between the background and panel 4 in row 8," in strips[0], strips[0])
        assertTrue(" between the background and panel 3 in row 7," in strips[1], strips[1])
        assertEquals(6, found.size, found.toString())
        // The answer's own values were refused for the same five panels (the live batch), at 29, 33, 21, 25 and 8
        // percent.
        assertEquals(
            listOf("29%", "33%", "21%", "25%", "8%"),
            problems(answer(liveBatchDiagonal)).filter { " it covers " in it }.map { Regex("covers (\\d+%)")
                .find(it)!!
                .groupValues[1] }
        )
    }

    @Test
    fun `the diagonal answer of the live batch has the landscape panel that covered 8 percent of the product cleared by the fit, which found a pair at the floor that leaves it clear`() {
        val accepted = answer(liveBatchDiagonal)
        assertTrue(
            problems(accepted).any { it.startsWith("landscape panel 1") && "covers 8%" in it },
            problems(accepted).toString()
        )
        val fitted = fit(accepted)
        assertTrue(AspectClass.LANDSCAPE in fitted.shapes)
        assertEquals(emptyList(), problems(fitted.accepted).filter { it.startsWith("landscape ") })
        val least = measurePictureRules(
            fitted.accepted.template,
            builtInFormats(),
            copy,
            migasol.tokens,
            exampleFonts,
            packShot
        ).heroes.filter { it.shape == AspectClass.LANDSCAPE }.minOf { it.size }
        assertTrue(least >= PICTURE_MIN_SIZE - 1e-9, least.toString())
    }

    @Test
    fun `the orbit answer of the live batch, whose products were a little too small, passes every picture rule once the studio has fitted zoom and focus`() {
        val accepted = answer(liveBatchOrbit)
        // Two shapes, not three: the half-page, the tall shape alone since the story is a square size, draws the
        // product at or above the floor of 20% where the story did not.
        assertEquals(
            listOf("portrait", "square"),
            problems(accepted).map { it.substringBefore(" picture") },
            problems(accepted).toString()
        )
        val fitted = fit(accepted)
        assertEquals(allShapes, fitted.shapes.map { it.word })
        assertEquals(emptyList(), problems(fitted.accepted))
        assertEquals(
            PictureFocus.BOTTOM to 130,
            pictureOf(fitted.accepted, AspectClass.PORTRAIT).let { it.focus to it.zoom }
        )
    }

    // ---- what the request says of the smallest window ----

    @Test
    fun `the request names, for each shape, the smallest window that draws the seeded product at the size floor, with each outline of window, and nothing for a scene`() {
        val sentences = windowGuides(photo).filter { "smallest window" in it }
        assertEquals(
            listOf(
                "skyscraper: the smallest window that draws the product at the least size of 20% of the artboard is, in cells (width by height), 4 by 2 with no mask or an arch, 5 by 2 with an oval and 6 by 2 with a circle.",
                "tall: the smallest window that draws the product at the least size of 20% of the artboard is, in cells (width by height), 3 by 3 with no mask or an arch, 5 by 3 with an oval and 6 by 3 with a circle.",
                "portrait: the smallest window that draws the product at the least size of 28% of the artboard is, in cells (width by height), 3 by 5 with no mask or an arch, 4 by 5 with an oval and 6 by 5 with a circle.",
                "square: the smallest window that draws the product at the least size of 28% of the artboard is, in cells (width by height), 3 by 5 with no mask or an arch, 3 by 6 with an oval and 5 by 5 with a circle.",
                "landscape: the smallest window that draws the product at the least size of 28% of the artboard is, in cells (width by height), 2 by 5 with no mask or an arch or an oval and 3 by 5 with a circle."
            ),
            sentences
        )
        assertEquals(emptyList(), windowGuides(scene))
        assertNull(smallestWindowSentence(scene, AspectClass.TALL))
        assertNull(fitSentence(scene))
        assertEquals(
            "The studio sets zoom and focus itself so the whole product shows as large as the window allows: choose the window; a window smaller than this is refused.",
            fitSentence(photo)
        )
    }

    private val outlineWords = listOf(
        PictureMask.NONE to "no mask",
        PictureMask.ARCH to "an arch",
        PictureMask.ELLIPSE to "an oval",
        PictureMask.CIRCLE to "a circle"
    )

    /** The columns and rows the sentence names for a window with [outline]. */
    private fun windowNamed(sentence: String, outline: PictureMask): Pair<Int, Int> {
        Regex("(\\d+) by (\\d+) with or without a mask").find(sentence)?.let { return it.groupValues[1].toInt() to it.groupValues[2].toInt() }
        val word = outlineWords.first { it.first == outline }.second
        val parts = Regex(
            "(\\d+) by (\\d+) with ((?:no mask|an arch|an oval|a circle)(?: or (?:no mask|an arch|an oval|a circle))*)"
        ).findAll(sentence)
        val part = assertNotNull(parts.firstOrNull { word in it.groupValues[3].split(" or ") }, "$word in $sentence")
        return part.groupValues[1].toInt() to part.groupValues[2].toInt()
    }

    @Test
    fun `a window of the size the sentence names is fitted to the floor in every size of its shape, for every shape and every outline of window`() {
        // The sentence is worked out over every built-in size of its shape (skyscraper and tall have a narrow one
        // besides the nominal), and the window the example plan is given is the sentence's, in integer cells, in the
        // middle of the artboard from side to side (an odd count of cells is half a cell off the middle) and clear of
        // its top: see windowOnly.
        for (shape in planShapes) {
            val sentence = assertNotNull(smallestWindowSentence(photo, shape), shape.word)
            for ((outline, word) in outlineWords) {
                val (cols, rows) = windowNamed(sentence, outline)
                val accepted = windowOnly(
                    shape,
                    Picture(Area((12 - cols) / 2, 1, cols, rows), outline, PictureFocus.CENTER, 100)
                )
                val fitted = fit(accepted)
                val heroes = measurePictureRules(
                    fitted.accepted.template,
                    builtInFormats(),
                    copy,
                    migasol.tokens,
                    exampleFonts,
                    packShot
                ).heroes.filter { it.shape == shape }
                assertTrue(heroes.size >= 1, "${shape.word} $word")
                for (hero in heroes) {
                    assertTrue(hero.cut <= 1e-9, "${shape.word} $word $cols by $rows: cut in ${hero.where}")
                    assertTrue(
                        hero.size >= sizeFloor(shape) - 1e-9,
                        "${shape.word} $word $cols by $rows: drawn at ${hero.size} in ${hero.where}"
                    )
                }
            }
        }
    }

    @Test
    fun `a window one column narrower than the sentence names for the skyscraper shape is not fitted to the floor in every size`() {
        // Skyscraper with no mask: the sentence names the window that the narrow 120 by 600 size also draws at 20
        // percent; one column fewer does not reach it there.
        val sentence = assertNotNull(smallestWindowSentence(photo, AspectClass.SKYSCRAPER))
        val (cols, rows) = windowNamed(sentence, PictureMask.NONE)
        val accepted = windowOnly(
            AspectClass.SKYSCRAPER,
            Picture(Area((12 - (cols - 1)) / 2, 1, cols - 1, rows), PictureMask.NONE, PictureFocus.CENTER, 100)
        )
        val heroes = measurePictureRules(
            fit(accepted).accepted.template,
            builtInFormats(),
            copy,
            migasol.tokens,
            exampleFonts,
            packShot
        ).heroes.filter { it.shape == AspectClass.SKYSCRAPER }
        assertTrue(
            heroes.any { it.cut > 1e-9 || it.size < sizeFloor(AspectClass.SKYSCRAPER) - 1e-9 },
            "${cols - 1} by $rows does not reach the floor in every size"
        )
    }

    // ---- the fit is never worse than the answer's own pair ----

    @Test
    fun `a tall window whose own pair passes the rules is not fitted below the size floor`() {
        // A window of 3 by 4 cells with CENTER 110 passes: whole, 3 percent clear and over 20 percent in both tall
        // sizes (20.6 in 1080 by 1920, 23.2 in 300 by 600). Only zoom 100 leaves 7 percent clear in the narrow size,
        // and that pair draws the product at 18.7 percent in the wide one, under the floor. The words of the example
        // plan sit on Area(4, 4, 3, 4), so the same window is taken from row 1 (windowOnly): the product's gaps and
        // size do not depend on where it is.
        val own = Picture(Area(4, 1, 3, 4), PictureMask.NONE, PictureFocus.CENTER, 110)
        val accepted = windowOnly(AspectClass.TALL, own)
        fun tallProblems(plan: AcceptedPlan) = problems(plan).filter { it.startsWith("tall picture") }
        assertEquals(emptyList(), tallProblems(accepted), "the answer's own pair passes")
        fun least(plan: AcceptedPlan) = measurePictureRules(
            plan.template,
            builtInFormats(),
            copy,
            migasol.tokens,
            exampleFonts,
            packShot
        ).heroes.filter { it.shape == AspectClass.TALL }.minOf { it.size }
        val fitted = fit(accepted)
        assertEquals(emptyList(), tallProblems(fitted.accepted), "the fit leaves the window as it passed")
        val picture = pictureOf(fitted.accepted, AspectClass.TALL)
        // The tall shape is the half-page alone (the story is a square size, StoryFrame.kt), so the pair with 7 percent
        // clear (CENTER 100, 21.1 percent) no longer fails a second, wider size and the fit takes it over the answer's
        // own pair (23.2 percent, 3 percent clear); what stays true is that it is never below the floor.
        assertTrue(picture.focus to picture.zoom == own.focus to own.zoom || picture.focus to picture.zoom == PictureFocus.CENTER to MIN_ZOOM, "${picture.focus} ${picture.zoom}")
        assertTrue(least(fitted.accepted) >= PICTURE_MIN_SIZE_NARROW - 1e-9, least(fitted.accepted).toString())
    }

    @Test
    fun `the smallest window is worked out over the custom sizes of the shape too, and a size of another shape does not change it`() {
        val narrow = customFormat(80, 600)
        assertEquals(AspectClass.SKYSCRAPER, aspectClassOf(narrow))
        val built = smallestWindowSentence(photo, AspectClass.SKYSCRAPER)
        assertNotNull(built)
        // A skyscraper of 80 by 600 shows a window of the same cells narrower still, so the sentence changes (a window
        // that no cells make large enough is none).
        assertNotEquals(built, smallestWindowSentence(photo, AspectClass.SKYSCRAPER, builtInFormats() + narrow))
        assertEquals(
            smallestWindowSentence(photo, AspectClass.TALL),
            smallestWindowSentence(photo, AspectClass.TALL, builtInFormats() + narrow)
        )
        assertEquals(windowGuides(photo), windowGuides(photo, builtInFormats()))
        assertTrue(windowGuides(photo, builtInFormats() + narrow).any { it.startsWith("skyscraper: the smallest window") && it != built })
    }

    @Test
    fun `a repair names the smallest window of each shape its reasons name, for each pack shot, and nothing for a reason that names no shape or a scene`() {
        val reasons = listOf(
            "tall picture (Vertical story 1080x1920): the product is drawn at 18.3% of the artboard; it needs at least 20%; make the window larger",
            "portrait panel 2 (Portrait social 1080x1350): it covers 21% of the product",
            "landscape layout (Widescreen 1920x1080): columns 0 to 3 hold only color"
        )
        val sentences = smallestWindowSentences(packShot, reasons)
        assertEquals(listOf("tall", "portrait", "landscape"), sentences.map { it.substringBefore(":") })
        assertEquals(windowGuides(photo).filter { "smallest window" in it && it.substringBefore(":") in listOf("tall", "portrait", "landscape") }, sentences)
        assertEquals(emptyList(), smallestWindowSentences(packShot, listOf("name: the name has 2 characters")))
        assertEquals(
            emptyList(),
            smallestWindowSentences(listOf(LabeledFacts("product 1", "hero/syrup", scene)), reasons)
        )
        val two = smallestWindowSentences(packShot + LabeledFacts("product 2", "hero/second", photo), reasons.take(1))
        assertEquals(listOf("product 1: ", "product 2: "), two.map { it.substringBefore("tall:") })
    }
}
