package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.document.style.Stroke
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.shapeLayer
import io.github.clacy44.creative.pipeline.template.Template
import io.github.clacy44.creative.pipeline.template.exampleFonts
import io.github.clacy44.creative.pipeline.template.layout.frameOf
import io.github.clacy44.creative.pipeline.template.layout.seam.seamTemplate
import io.github.clacy44.creative.pipeline.template.layout.seam.sheetSeam
import io.github.clacy44.creative.pipeline.template.migasol
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.heroWindowsOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.measureHero
import io.github.clacy44.creative.pipeline.template.seam.BAND_ON_PHOTO
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import io.github.clacy44.creative.pipeline.template.seam.RiderSpec
import io.github.clacy44.creative.pipeline.template.seam.SeamKind
import java.awt.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The fit measures every pair with the crop the builder draws for it (a single photograph whose product the content
 * locates is moved clear of a seam), and a line that crosses the product counts as covering it.
 */
class PlanFitSubjectTest {
    private val format = builtInFormats().first { it.id == "social-square" }
    /**
     * The sheet's diagonal seam with its band as thick as the band reached the photograph before the band lay across the seam:
     * only BAND_ON_PHOTO of a band's thickness is on the photograph now, so the thickness that reaches the product as the old
     * one did is the sheet's divided by that share.
     */
    private val template = seamTemplate(
        sheetSeam(SeamKind.DIAGONAL).let { sheet ->
            val reaching = { rider: RiderSpec -> "${frameOf(format).length(rider.thickness) / BAND_ON_PHOTO / frameOf(format).u}u" }

            sheet.copy(riders = sheet.riders.map { if (it.kind == RiderShape.BAND) it.copy(thickness = reaching(it)) else it })
        }
    )
    private val content = migasol.content(migasol.products.first(), "en")
    private val layout = template.layouts.getValue(AspectClass.SQUARE)
    private val spec = checkNotNull(layout.hero)
    private val own = Crop(spec.focusX, spec.focusY, spec.zoom)

    /** A product of 0.2 by 0.5 of a square photograph, in its middle: the seam's band reaches it at the template's own crop. */
    private val located = LabeledFacts("product 1", "hero/located", PictureFacts(1000, 1000, PictureKind.PACK_SHOT, Frac(0.4, 0.25, 0.2, 0.5), null))

    /** The same photograph for a cut-out pair, whose product the builder places itself and so knows no subject of. */
    private val cutOut = LabeledFacts("product 1", "hero/cutout", located.facts.copy(kind = PictureKind.PRODUCT))

    private fun windowsOf(pictures: List<LabeledFacts>, of: Template = template): List<HeroWindow> =
        heroWindowsOf(of, AspectClass.SQUARE, listOf(format), content, migasol.tokens, exampleFonts, pictures)

    @Test
    fun `a window of a single photograph with a located subject draws the crop the document draws, for any pair`() {
        val window = windowsOf(listOf(located)).single()

        assertNotEquals(own, window.crop, "positive control: the seam moves the photograph off the template's own crop")
        assertEquals(window.crop, window.drawnCrop(own), "the template's own pair")

        val pair = cropOf(PictureFocus.BOTTOM, 120)
        val moved = layout.copy(hero = spec.copy(focusX = pair.focusX, focusY = pair.focusY, zoom = pair.zoom))
        val retargeted = template.copy(layouts = template.layouts + (AspectClass.SQUARE to moved))
        val drawn = windowsOf(listOf(located), retargeted).single().crop

        assertEquals(drawn, window.drawnCrop(pair), "another pair: the crop of a document whose template has that pair")
    }

    @Test
    fun `with no subject the crop of every pair is the template's own`() {
        val window = windowsOf(listOf(cutOut)).single()

        assertEquals(own, window.crop)

        for (focus in PictureFocus.entries)
            assertEquals(cropOf(focus, 130), window.drawnAt(focus, 130), "$focus")
    }

    @Test
    fun `bestFit measures each pair with the crop the window draws`() {
        val window = windowsOf(listOf(located)).single()
        val asked = mutableListOf<Crop>()
        val spy = windowLike(window) { crop ->
            asked += crop

            window.drawnCrop(crop)
        }

        val chosen = assertNotNull(bestFit(listOf(spy), listOf(located), own = null, floor = 0.0), "a pair is fitted")

        assertTrue(cropOf(PictureFocus.CENTER, 100) in asked, "the grid's pairs were asked for: ${asked.size}")
        assertEquals(
            chosen.size,
            measureHero(window, located, window.drawnAt(chosen.focus, chosen.zoom), alone = true).size,
            "the size is that of the drawn crop"
        )

        val cutting = windowLike(window) { crop -> Crop(0.0, 0.0, crop.zoom) }

        assertNull(bestFit(listOf(cutting), listOf(located), own = null, floor = 0.0), "positive control: a crop that cuts the product keeps every pair out")
    }

    /** [window] with [drawnCrop] in its place. */
    private fun windowLike(window: HeroWindow, drawn: (Crop) -> Crop) = HeroWindow(
        shape = window.shape,
        where = window.where,
        window = window.window,
        artboard = window.artboard,
        mask = window.mask,
        maskWord = window.maskWord,
        crop = window.crop,
        over = window.over,
        lines = window.lines,
        product = window.product,
        picture = window.picture,
        drawnCrop = drawn
    )

    // A product of 200 by 200 in the middle of a photograph of 1000 by 1000, in a window that is the whole artboard.
    private val carton = LabeledFacts("product 1", "hero/carton", PictureFacts(1000, 1000, PictureKind.PACK_SHOT, Frac(0.4, 0.4, 0.2, 0.2), Color.WHITE))

    private fun lineWindow(lines: List<Layer.Shape>): HeroWindow {
        val artboard = Box(0.0, 0.0, 1000.0, 1000.0)

        return HeroWindow(AspectClass.SQUARE, "test", artboard, artboard, null, null, Crop(), emptyList(), lines)
    }

    @Test
    fun `bestFit leaves a pair whose line crosses the product for the largest pair that does not cross`() {
        // The left edge of this rectangle is a vertical line at x = 500, through the middle of the window; the rest of it is off the artboard.
        val line = shapeLayer("panel-1", ShapeKind.RECT, 500.0, -500.0, 1000.0, 2000.0, stroke = Stroke("#FF0000", 4.0))
        val crossed = lineWindow(listOf(line))

        val plain = assertNotNull(bestFit(listOf(lineWindow(emptyList())), listOf(carton), own = null, floor = 0.0))
        val avoiding = assertNotNull(bestFit(listOf(crossed), listOf(carton), own = null, floor = 0.0))

        val plainAcross = measureHero(crossed, carton, cropOf(plain.focus, plain.zoom), alone = true, lines = true)
        val avoidingAcross = measureHero(crossed, carton, cropOf(avoiding.focus, avoiding.zoom), alone = true, lines = true)

        assertNotNull(plainAcross.crossedBy, "positive control: the largest pair with no line in the way (${plain.focus} ${plain.zoom}) crosses it")
        assertNull(avoidingAcross.crossedBy, "the pair taken with the line in the way (${avoiding.focus} ${avoiding.zoom}) does not")
        assertTrue(avoidingAcross.cut <= EPSILON, "and keeps the product whole")
        assertTrue(avoiding.size < plain.size, "the price of clearing the line is size: ${avoiding.size} against ${plain.size}")
    }
}
