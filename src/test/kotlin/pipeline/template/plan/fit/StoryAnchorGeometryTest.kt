package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.ShapeKind
import io.github.clacy44.creative.pipeline.format.builtInFormats
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.plan.fill.platformShare
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.Frac
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.PictureFacts
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The geometry of the story's exact anchor: for a window and a zoom, the anchors at which every located product stands whole, clear of the bands the apps cover and
 * covered by the layers over the picture by no more than the picture rules allow. A flat window 800 px deep on a 1080 by 1920 frame, a head band of 333.6 px and a foot band of
 * 448.9 px, and a square photograph of 2048 px, whose window shows 1517 px of its height at zoom 100 and draws 0.527 px for each of its pixels.
 */
class StoryAnchorGeometryTest {
    private val window = Box(0.0, 0.0, 1080.0, 800.0)
    private val artboard = Box(0.0, 0.0, 1080.0, 1920.0)
    private val focus = 0.5 to 0.7

    private fun picture(label: String, x: Double, y: Double, w: Double, h: Double) =
        LabeledFacts(label, "hero/$label", PictureFacts(2048, 2048, PictureKind.SCENE, Frac(x, y, w, h), null))

    private fun plate(x: Double, y: Double, width: Double, height: Double) = Layer.Shape(
        id = "plate",
        name = "plate",
        slot = "logo-plate",
        x = x,
        y = y,
        width = width,
        height = height,
        shape = ShapeKind.RECT,
        fill = Fill.Solid("#112233")
    )

    private fun place(over: List<Layer> = emptyList(), overEach: List<List<Layer>> = emptyList()) = AnchorPlace(window, artboard, 333.6, 448.9, over, overEach) { _, _ -> true }

    @Test
    fun `a product in the middle with room above it has an anchor, and the nearest to the named focus is kept`() {
        val clean = cleanAnchors(listOf(picture("one", 0.4, 0.35, 0.2, 0.2)), place(), 100, focus)

        assertTrue(clean.isNotEmpty(), "positive control: an anchor stands the product whole below the band")
        assertEquals(0.5, clean.first().focusX, 1e-9)
        assertEquals(0.4, clean.first().focusY, 1e-9, "the nearest clean anchor to the focus (0.5, 0.7) is the largest focus that still clears the head band")
        assertTrue(clean.all { it.focusY <= 0.4 + 1e-9 }, "no anchor below the band's edge is clean: ${clean.map { it.focusY }.distinct()}")
        assertTrue(clean.zipWithNext().all { (a, b) -> a.distanceTo(focus) <= b.distanceTo(focus) + 1e-9 }, "sorted nearest first")
    }

    @Test
    fun `a product taller than the room between the band and the window's foot has no anchor`() {
        val tall = picture("tall", 0.4, 0.2, 0.2, 0.5)

        assertEquals(emptyList(), cleanAnchors(listOf(tall), place(), 100, focus).map { it.focusY to it.focusX }, "540 px do not fit in the 466 px below the band")
        assertTrue(cleanAnchors(listOf(picture("small", 0.4, 0.35, 0.2, 0.2)), place(), 100, focus).isNotEmpty(), "control: a shorter product does")
    }

    @Test
    fun `two pictures whose clean anchors do not meet have none, each alone has some`() {
        val high = picture("high", 0.4, 0.35, 0.2, 0.2)
        val low = picture("low", 0.4, 0.70, 0.2, 0.2)

        assertTrue(cleanAnchors(listOf(high), place(), 100, focus).isNotEmpty())
        assertTrue(cleanAnchors(listOf(low), place(), 100, focus).isNotEmpty())
        assertEquals(0, cleanAnchors(listOf(high, low), place(), 100, focus).size)
    }

    @Test
    fun `a plate over a corner of the box is counted, and a small one is not held against it`() {
        val one = listOf(picture("one", 0.4, 0.35, 0.2, 0.2))
        val reading = anchorReading(one, place(), 100, 0.5, 0.35)
        val drawnTop = 333.6
        val covered = anchorReading(one, place(listOf(plate(0.0, drawnTop - 20.0, 1080.0 * 0.5, 100.0))), 100, 0.5, 0.35)
        val speck = anchorReading(one, place(listOf(plate(0.0, drawnTop - 20.0, 1080.0 * 0.5, 22.0))), 100, 0.5, 0.35)

        assertEquals(0.0, reading.covered, 1e-9)
        assertTrue(covered.covered > 0.05, "the plate lies over a corner of the box: ${covered.covered}")
        assertTrue(!covered.clean, "an anchor whose product the plate covers is not clean")
        assertTrue(abs(speck.covered) <= 0.05, "a sliver within the limit is allowed: ${speck.covered}")
    }

    @Test
    fun `a layer that lies over the second product in its own document is counted for the second product, and not held against the first`() {
        val pictures = listOf(picture("one", 0.4, 0.35, 0.2, 0.2), picture("two", 0.4, 0.35, 0.2, 0.2))
        val over = plate(0.0, 333.6 - 20.0, 1080.0 * 0.5, 100.0)

        val own = anchorReading(pictures, place(over = emptyList(), overEach = listOf(emptyList(), listOf(over))), 100, 0.5, 0.35)
        val first = anchorReading(pictures, place(over = emptyList(), overEach = listOf(listOf(over), emptyList())), 100, 0.5, 0.35)
        val none = anchorReading(pictures, place(), 100, 0.5, 0.35)

        assertTrue(own.covered > 0.05, "the second product's own plate covers it: ${own.covered}")
        assertTrue(first.covered > 0.05, "the first product's own plate covers it: ${first.covered}")
        assertEquals(0.0, none.covered, 1e-9, "control: with no layer over either there is no cover")
    }

    @Test
    fun `a product that stands within the air of a band's line is not clean, and one the air leaves clear is`() {
        val one = listOf(picture("one", 0.4, 0.35, 0.2, 0.2))
        val aired = AnchorPlace(window, artboard, 333.6, 448.9, emptyList(), emptyList(), 21.6) { _, _ -> true }
        val bare = place()
        val grid = anchorGrid(0.01).map { it.second }.distinct()
        val inAir = grid.filter { y -> anchorReading(one, bare, 100, 0.5, y).platform <= PLATFORM_NONE && anchorReading(one, aired, 100, 0.5, y).platform > PLATFORM_NONE }

        assertTrue(inAir.isNotEmpty(), "positive control: some anchor stands the product within the air of the head band's line, clear of the band itself")
        assertTrue(grid.none { y -> anchorReading(one, aired, 100, 0.5, y).platform <= PLATFORM_NONE && anchorReading(one, bare, 100, 0.5, y).platform > PLATFORM_NONE }, "no anchor is clean in the air that is not clean out of it")
    }

    @Test
    fun `the meter reads a product within the air of a band as under it, at the story only`() {
        val story = builtInFormats().first { it.safeArea != null }
        val square = builtInFormats().first { it.id == "social-square" }
        val inAir = Box(100.0, 340.0, 100.0, 400.0)

        assertTrue(platformShare(inAir, story) > PLATFORM_NONE, "a product 6 px under the band's line is within the air")
        assertEquals(0.0, platformShare(inAir, square), 1e-9, "a size with no safe area of its own reads no band")
    }

    @Test
    fun `a campaign with no located product has no reading to fail on`() {
        val unlocated = LabeledFacts("none", "hero/none", PictureFacts(2048, 2048, PictureKind.SCENE, null, null))

        assertTrue(cleanAnchors(listOf(unlocated), place(), 100, focus).isNotEmpty(), "nothing is located, nothing is cut or covered, and no exception is thrown")
    }
}
