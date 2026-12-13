package io.github.clacy44.creative.pipeline.template.layout.seam

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.aspectClassOf
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.template.seam.RiderPlace
import io.github.clacy44.creative.pipeline.template.seam.RiderShape
import kotlin.math.max
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A corner stroke that fits only under the floor at its own corner and at any free corner slides along one of its own corner's two edges, entering the
 * frame mid-side: the geometry of a slid stroke, the search that finds the slide, and the rules a slide keeps (the frame's two edges, the seam's layers).
 */
class CornerSlideTest {
    private val square = allFrames.first { it.first.id == "social-square" }.second
    private val u = square.u

    private fun swath() = riderOf(1, RiderShape.SWATH, RiderPlace.CORNER, length = 1.0).copy(at = 0.0)

    private fun reach(part: CornerPart): Double = max(part.box.width, part.box.height)

    // The traced square, in shares of the short side: the logo and the badge at the top corners, the words down the left, the product on the right.
    private val logo = Box(0.06 * u, 0.06 * u, 0.14 * u, 0.12 * u)
    private val badge = Box(0.80 * u, 0.06 * u, 0.14 * u, 0.06 * u)
    private val eyebrow = Box(0.06 * u, 0.22 * u, 0.30 * u, 0.06 * u)
    private val words = Box(0.06 * u, 0.30 * u, 0.50 * u, 0.62 * u)
    private val product = Box(0.66 * u, 0.30 * u, 0.32 * u, 0.62 * u)
    private val crowded = listOf(logo, badge, eyebrow, words)

    @Test
    fun `a slide of nothing is today's stroke, and a slide moves it inward along its own edge alone`() {
        val corner = FrameCorner.TOP_LEFT
        val plain = checkNotNull(swathStroke(corner, 0.3 * u, square, FIT_STROKE_THICKNESS))
        val none = checkNotNull(swathStroke(corner, 0.3 * u, square, FIT_STROKE_THICKNESS, Slide(SlideEdge.ALONG_HORIZONTAL, 0.0)))
        val slid = checkNotNull(swathStroke(corner, 0.3 * u, square, FIT_STROKE_THICKNESS, Slide(SlideEdge.ALONG_HORIZONTAL, 0.2 * u)))

        assertEquals(plain.box, none.box)
        assertEquals(plain.points, none.points)
        assertEquals(0.0, slid.box.y, 1e-6, "it still bleeds off the edge it slides along")
        assertTrue(slid.box.x > plain.box.x + 0.1 * u, "and has moved inward along it: ${slid.box.x} against ${plain.box.x}")
    }

    @Test
    fun `where the corners are all taken the stroke slides along the top edge, meets nothing and is not left out`() {
        val trace = mutableListOf<String>()
        val moves = mutableListOf<String>()
        val slid = fittedParts(swath(), square, AspectClass.SQUARE, crowded, product, moved = moves, trace = trace)
        val still = fittedParts(swath(), square, AspectClass.SQUARE, crowded, product, slides = false)

        assertTrue(trace.any { " slid " in it }, "the trace says a stroke slid: $trace")
        assertEquals(emptyList(), moves, "a slide is no move and no left-out entry: the builder writes none")
        assertTrue(slid.none { part -> crowded.any { part.meets(it, 0.0) } || part.meets(product, 0.06 * u) }, "it meets nothing")
        assertTrue(slid.maxOf { reach(it) } > still.maxOf { reach(it) } + 0.05 * u, "positive control: without the slide the stroke is the specks: ${still.map { reach(it) / u }}")
        assertTrue(slid.any { it.box.y <= 1e-6 && it.box.x >= 0.06 * u - 1e-6 && square.width - (it.box.x + it.box.width) >= 0.06 * u - 1e-6 }, "it enters from the top edge, 0.06u off both side edges")
    }

    @Test
    fun `a second rider's stroke keeps off the stroke the first rider slid`() {
        val first = fittedParts(swath(), square, AspectClass.SQUARE, crowded, product)
        val alone = fittedParts(swath(), square, AspectClass.SQUARE, crowded, product)
        val second = fittedParts(swath(), square, AspectClass.SQUARE, crowded, product, earlier = first)

        assertTrue(first.isNotEmpty() && alone.any { part -> first.any { part.meets(it.box, 0.0) } }, "positive control: told nothing of the first, the second draws over it")
        assertTrue(second.none { part -> first.any { part.meets(it.box, 0.0) } }, "told of the first, the second keeps off it: ${second.map { it.box }}")
    }

    @Test
    fun `a slid stroke says the edge it enters by, in the form of the laws' notes`() {
        val entered = mutableListOf<String>()
        fittedParts(swath(), square, AspectClass.SQUARE, crowded, product, slidAlong = entered)

        // The other stroke has no place at the floor or above in this square, and now slides along the right edge at a smaller reach (a stroke under the floor, told as smaller).
        assertEquals(listOf("top edge", "right edge$SMALLER_WORDS"), entered)
        assertEquals("left edge", entryWords(FrameCorner.TOP_LEFT, SlideEdge.ALONG_VERTICAL))
        assertEquals("bottom edge", entryWords(FrameCorner.BOTTOM_RIGHT, SlideEdge.ALONG_HORIZONTAL))
        assertEquals("right edge", entryWords(FrameCorner.TOP_RIGHT, SlideEdge.ALONG_VERTICAL))
        assertEquals(
            "The square draws the swath along the top edge and, smaller than it asks for, along the right edge: the corner it asks for would meet the words, the button, the logo, the badge or the product.",
            slideSentence(AspectClass.SQUARE, entered)
        )
        assertEquals(null, slideSentence(AspectClass.SQUARE, emptyList()))
    }

    @Test
    fun `the end of a slid stroke that stays on the artboard is the brush's end, narrower than the stroke and notched, not a straight cut`() {
        val corner = FrameCorner.TOP_LEFT
        val plain = checkNotNull(swathStroke(corner, 0.3 * u, square, FIT_STROKE_THICKNESS))
        val slid = checkNotNull(swathStroke(corner, 0.3 * u, square, FIT_STROKE_THICKNESS, Slide(SlideEdge.ALONG_HORIZONTAL, 0.4 * u)))
        val vertical = checkNotNull(swathStroke(corner, 0.3 * u, square, FIT_STROKE_THICKNESS, Slide(SlideEdge.ALONG_VERTICAL, 0.4 * u)))

        assertEquals(plain.points.size, swathStroke(corner, 0.3 * u, square, FIT_STROKE_THICKNESS, Slide(SlideEdge.ALONG_HORIZONTAL, 0.0))?.points?.size, "a stroke not slid keeps its own outline")
        assertTrue(slid.points.size > plain.points.size, "the free end adds the points of the brush's end: ${slid.points.size} against ${plain.points.size}")
        assertTrue(vertical.points.size > plain.points.size, "and so does one slid along the vertical edge: ${vertical.points.size}")
    }

    @Test
    fun `a corner that fits is never slid, so a design with room keeps exactly the strokes it had`() {
        val with = fittedParts(swath(), square, AspectClass.SQUARE, emptyList(), null)
        val without = fittedParts(swath(), square, AspectClass.SQUARE, emptyList(), null, slides = false)

        assertEquals(without.map { it.box }, with.map { it.box })
    }

    @Test
    fun `every slid stroke of every fitted size keeps six hundredths of the short side off both edges across its slide`() {
        for ((format, frame) in allFrames.filter { cornerFitted(aspectClassOf(it.first)) }) {
            val shape = aspectClassOf(format)
            val gap = 0.06 * frame.u
            val boxes = listOf(
                Box(0.06 * frame.u, 0.06 * frame.u, 0.14 * frame.u, 0.12 * frame.u),
                Box(frame.width - 0.20 * frame.u, 0.06 * frame.u, 0.14 * frame.u, 0.06 * frame.u),
                Box(0.06 * frame.u, 0.22 * frame.u, 0.5 * frame.u, 0.7 * frame.u)
            )

            for (part in fittedParts(swath(), frame, shape, boxes, null)) {
                val b = part.box
                val touchesTop = b.y <= 1e-6
                val touchesBottom = b.y + b.height >= frame.height - 1e-6
                val touchesLeft = b.x <= 1e-6
                val touchesRight = b.x + b.width >= frame.width - 1e-6
                val corner = (touchesTop || touchesBottom) && (touchesLeft || touchesRight)

                if (corner)
                    continue

                if (touchesTop || touchesBottom)
                    assertTrue(b.x >= gap - 1e-6 && frame.width - (b.x + b.width) >= gap - 1e-6, "${format.id}: a slide along a horizontal edge keeps off both sides: $b")
                else if (touchesLeft || touchesRight)
                    assertTrue(b.y >= gap - 1e-6 && frame.height - (b.y + b.height) >= gap - 1e-6, "${format.id}: a slide along a vertical edge keeps off both ends: $b")
            }
        }
    }

    @Test
    fun `a slid stroke keeps clear of the seam's layers and the window, or crosses an edge of one wholly`() {
        val gap = 0.06 * u
        val seam = Box(100.0, 0.0, 40.0, 300.0)

        assertTrue(clearOfSeam(Box(300.0, 0.0, 100.0, 100.0), listOf(seam), gap), "far off")
        assertFalse(clearOfSeam(Box(150.0, 0.0, 100.0, 100.0), listOf(seam), gap), "a sliver of 10 px between the stroke and the seam")
        assertTrue(clearOfSeam(Box(20.0, 0.0, 300.0, 100.0), listOf(seam), gap), "crossing both edges wholly, with the gap on each side")
        assertFalse(clearOfSeam(Box(95.0, 0.0, 200.0, 100.0), listOf(seam), gap), "an edge crossed with less than the gap behind it leaves a sliver")
    }
}
