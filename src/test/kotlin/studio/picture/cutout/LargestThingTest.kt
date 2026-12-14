package io.github.clacy44.creative.studio.picture.cutout

import io.github.clacy44.creative.studio.asset.model.CutoutFacts
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val SOLID_RED = 0xFFC83C28.toInt()

private const val SOLID_GREEN = 0xFF28C83C.toInt()

private const val SOFT_RED = 0x60C83C28

class LargestThingTest {
    /** A see-through picture with an opaque block in each of [blocks] (x, y, width, height), the first of them red. */
    private fun picture(width: Int, height: Int, vararg blocks: List<Int>): BufferedImage {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)

        blocks.forEachIndexed { i, (bx, by, bw, bh) ->
            for (y in by until by + bh)
                for (x in bx until bx + bw)
                    image.setRGB(x, y, if (i == 0) SOLID_RED else SOLID_GREEN)
        }

        return image
    }

    private fun facts(x: Int = 40, y: Int = 30) = CutoutFacts(
        canvasWidth = 500,
        canvasHeight = 400,
        x = x,
        y = y,
        ground = null,
        pieces = 3
    )

    @Test
    fun `a big shape and two smaller ones keep only the big one, in its box, with the facts moved`() {
        val three = picture(200, 100, listOf(10, 10, 80, 70), listOf(110, 20, 30, 30), listOf(160, 60, 20, 20))

        val kept = keepLargest(three, facts())

        assertEquals(84, kept.cutout.width, "the box is the shape and two pixels around it")
        assertEquals(74, kept.cutout.height)
        assertEquals(8, kept.facts.x - 40, "the corner moved by the trim")
        assertEquals(8, kept.facts.y - 30)
        assertEquals(500, kept.facts.canvasWidth)
        assertEquals(400, kept.facts.canvasHeight)
        assertNull(kept.facts.ground)
        assertEquals(1, kept.facts.pieces)
        assertNull(kept.plate)
        assertEquals(SOLID_RED, kept.cutout.getRGB(2, 2), "the shape keeps its own color")
        assertEquals(1, piecesOf(kept.cutout))
    }

    @Test
    fun `the pixels of the smaller shapes are gone and the picture given is not changed`() {
        val three = picture(200, 100, listOf(10, 10, 80, 70), listOf(110, 20, 30, 30), listOf(160, 60, 20, 20))

        keepLargest(three, facts())

        assertEquals(SOLID_GREEN, three.getRGB(120, 30), "the source picture still holds the second shape")
        assertEquals(3, piecesOf(three))
    }

    @Test
    fun `the soft edge of the largest shape is kept and the soft edge of a smaller one is not`() {
        val image = picture(200, 100, listOf(20, 20, 60, 60), listOf(140, 40, 20, 20))

        for (y in 20 until 80)
            image.setRGB(19, y, SOFT_RED)

        for (y in 40 until 60)
            image.setRGB(139, y, SOFT_RED)

        val kept = keepLargest(image, facts())

        val edgeX = 19 - (kept.facts.x - 40)
        val edgeY = 50 - (kept.facts.y - 30)
        assertEquals(SOFT_RED, kept.cutout.getRGB(edgeX, edgeY), "the soft pixel beside the largest shape stays")
        assertEquals(65, kept.cutout.width, "the box ends at the soft pixel, and the smaller shape is not in it")
        assertEquals(1, piecesOf(kept.cutout))
    }

    @Test
    fun `a picture of one shape holds one piece and keeps its shape and its facts`() {
        val one = picture(84, 84, listOf(2, 2, 80, 80))
        val given = CutoutFacts(canvasWidth = 500, canvasHeight = 400, x = 40, y = 30, ground = "#C8BEAA", pieces = 1)

        val kept = keepLargest(one, given)

        assertEquals(1, piecesOf(one))
        assertEquals(84, kept.cutout.width)
        assertEquals(84, kept.cutout.height)
        assertEquals(given, kept.facts)

        for (y in 0 until 84)
            for (x in 0 until 84)
                assertEquals(one.getRGB(x, y), kept.cutout.getRGB(x, y), "at $x, $y")
    }

    @Test
    fun `a speck beside a shape is not counted as a piece`() {
        val image = picture(300, 200, listOf(10, 10, 200, 150), listOf(250, 190, 2, 2))

        assertEquals(1, piecesOf(image))
    }

    @Test
    fun `two shapes of one size are two pieces and the first met is kept`() {
        val image = picture(200, 100, listOf(10, 10, 50, 50), listOf(120, 10, 50, 50))

        assertEquals(2, piecesOf(image))
        assertEquals(1, piecesOf(keepLargest(image, facts()).cutout))
    }
}
