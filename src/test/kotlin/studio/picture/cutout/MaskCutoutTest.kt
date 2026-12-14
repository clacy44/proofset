package io.github.clacy44.creative.studio.picture.cutout

import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val MAGENTA = 0xFFFF00FF.toInt()

private const val SEE_THROUGH = 0x00FF00FF

class MaskCutoutTest {
    /** A picture in which every pixel has a color of its own. */
    private fun original(width: Int = 200, height: Int = 100): BufferedImage {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)

        for (y in 0 until height)
            for (x in 0 until width)
                image.setRGB(x, y, (x shl 16) or (y shl 8) or ((x * 3 + y) % 256))

        return image
    }

    /** A magenta picture, see-through except in the [blocks] (x, y, width, height), where it is opaque. */
    private fun answer(width: Int, height: Int, vararg blocks: List<Int>): BufferedImage {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)

        for (y in 0 until height) {
            for (x in 0 until width) {
                val opaque = blocks.any { (bx, by, bw, bh) -> x in bx until bx + bw && y in by until by + bh }
                image.setRGB(x, y, if (opaque) MAGENTA else SEE_THROUGH)
            }
        }

        return image
    }

    private fun cutOf(outcome: MaskOutcome): MaskOutcome.Cut = assertIs<MaskOutcome.Cut>(outcome)

    private fun BufferedImage.alphaAt(x: Int, y: Int) = getRGB(x, y) ushr 24

    @Test
    fun `an answer of the photograph's size keeps the photograph's own color inside its block and nothing outside it`() {
        val photo = original()

        val cut = cutOf(cutOutWithMask(photo, answer(200, 100, listOf(60, 20, 80, 60))))

        val facts = cut.made.facts
        assertEquals(200, facts.canvasWidth)
        assertEquals(100, facts.canvasHeight)
        assertEquals(58, facts.x, "the trim keeps two pixels")
        assertEquals(18, facts.y)
        assertNull(facts.ground)
        assertNull(cut.made.plate)
        assertFalse(cut.severalThings)
        val picture = cut.made.cutout
        assertEquals(BufferedImage.TYPE_INT_ARGB, picture.type)
        assertEquals(84, picture.width)
        assertEquals(64, picture.height)

        for (y in 0 until picture.height) {
            for (x in 0 until picture.width) {
                val px = facts.x + x
                val py = facts.y + y
                val inside = px in 60..139 && py in 20..79

                if (inside)
                    assertEquals(0xFF000000.toInt() or (photo.getRGB(px, py) and 0xFFFFFF), picture.getRGB(x, y), "at $px, $py")
                else
                    assertEquals(0, picture.alphaAt(x, y), "at $px, $py")
            }
        }
    }

    @Test
    fun `an answer of half the size is drawn to the photograph's size and still keeps the photograph's color`() {
        val photo = original()

        val cut = cutOf(cutOutWithMask(photo, answer(100, 50, listOf(30, 10, 40, 30))))

        val facts = cut.made.facts
        assertEquals(200, facts.canvasWidth)
        assertEquals(100, facts.canvasHeight)
        val middle = cut.made.cutout.getRGB(100 - facts.x, 50 - facts.y)
        assertEquals(0xFF000000.toInt() or (photo.getRGB(100, 50) and 0xFFFFFF), middle)
    }

    @Test
    fun `an answer with no see-through part is unusable`() {
        val flat = BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB)

        val outcome = assertIs<MaskOutcome.Unusable>(cutOutWithMask(original(), flat))

        assertEquals(MaskProblem.NO_ALPHA, outcome.problem)
    }

    @Test
    fun `an answer with an alpha channel that is opaque everywhere is unusable, as one with no alpha is`() {
        val whole = assertIs<MaskOutcome.Unusable>(cutOutWithMask(original(), answer(200, 100, listOf(0, 0, 200, 100))))
        assertEquals(MaskProblem.NO_ALPHA, whole.problem)

        val nearly = assertIs<MaskOutcome.Unusable>(cutOutWithMask(original(), answer(200, 100, listOf(0, 0, 199, 100))))
        assertEquals(MaskProblem.NO_ALPHA, nearly.problem)

        cutOf(cutOutWithMask(original(), answer(200, 100, listOf(0, 0, 200, 98))))
    }

    @Test
    fun `an answer of another shape is unusable, and one within one percent is used`() {
        val other = assertIs<MaskOutcome.Unusable>(cutOutWithMask(original(), answer(100, 100, listOf(20, 20, 40, 40))))

        assertEquals(MaskProblem.OTHER_SHAPE, other.problem)
        cutOf(cutOutWithMask(original(), answer(199, 100, listOf(60, 20, 80, 60))))
        val gap = assertIs<MaskOutcome.Unusable>(cutOutWithMask(original(), answer(197, 100, listOf(60, 20, 80, 60))))
        assertEquals(MaskProblem.OTHER_SHAPE, gap.problem)
    }

    @Test
    fun `an answer that keeps nothing is unusable`() {
        val outcome = assertIs<MaskOutcome.Unusable>(cutOutWithMask(original(), answer(200, 100)))

        assertEquals(MaskProblem.NOTHING_KEPT, outcome.problem)
    }

    @Test
    fun `an answer that keeps two things of one size keeps both and says so`() {
        val cut = cutOf(cutOutWithMask(original(), answer(200, 100, listOf(20, 20, 50, 60), listOf(120, 20, 50, 60))))

        assertTrue(cut.severalThings)
        val facts = cut.made.facts
        val picture = cut.made.cutout

        for ((x, y) in listOf(30 to 30, 160 to 70))
            assertEquals(255, picture.alphaAt(x - facts.x, y - facts.y), "at $x, $y")

        assertEquals(18, facts.x)
        assertEquals(18, facts.y)
        assertEquals(154, picture.width)
    }

    @Test
    fun `a speck beside the one thing is dropped and is not said to be a second thing`() {
        val cut = cutOf(cutOutWithMask(original(), answer(200, 100, listOf(60, 20, 80, 60), listOf(10, 90, 2, 2))))

        assertFalse(cut.severalThings)
        val facts = cut.made.facts
        assertEquals(58, facts.x, "the speck is not in the box")
        assertEquals(18, facts.y)
        assertEquals(84, cut.made.cutout.width)
        assertEquals(64, cut.made.cutout.height)
        assertEquals(1, facts.pieces)
    }

    @Test
    fun `the facts of an answer that keeps one thing say one piece`() {
        val cut = cutOf(cutOutWithMask(original(), answer(200, 100, listOf(60, 20, 80, 60))))

        assertEquals(1, cut.made.facts.pieces)
    }

    @Test
    fun `the facts of an answer that keeps two things of one size say two pieces`() {
        val cut = cutOf(cutOutWithMask(original(), answer(200, 100, listOf(20, 20, 50, 60), listOf(120, 20, 50, 60))))

        assertEquals(2, cut.made.facts.pieces)
    }

    @Test
    fun `a small second thing is a piece and is said, although the first is the main thing`() {
        val cut = cutOf(cutOutWithMask(original(), answer(200, 100, listOf(20, 10, 100, 80), listOf(150, 40, 12, 12))))

        assertEquals(2, cut.made.facts.pieces)
        assertTrue(cut.severalThings)
        assertEquals(255, cut.made.cutout.alphaAt(156 - cut.made.facts.x, 46 - cut.made.facts.y), "the small thing is in the cut-out")
    }

    @Test
    fun `a speck is not a piece`() {
        val cut = cutOf(cutOutWithMask(original(), answer(200, 100, listOf(60, 20, 80, 60), listOf(10, 90, 2, 2))))

        assertEquals(1, cut.made.facts.pieces)
    }

    @Test
    fun `two things a pixel apart that merge when the picture is made smaller are stored as one`() {
        val cut = cutOf(cutOutWithMask(original(), answer(200, 100, listOf(20, 20, 42, 40), listOf(63, 20, 40, 40))))
        assertEquals(2, cut.made.facts.pieces, "control: one pixel of ground between the two things")

        val smaller = cut.made.scaledBy(0.25)
        assertEquals(2, smaller.facts.pieces, "scaling alone copies the number")

        assertEquals(1, piecesOf(smaller.cutout), "control: the smaller picture holds one thing")
        assertEquals(1, smaller.recounted().facts.pieces)
    }

    @Test
    fun `two things far apart stay two when the picture is made smaller`() {
        val cut = cutOf(cutOutWithMask(original(), answer(200, 100, listOf(20, 20, 42, 40), listOf(130, 20, 40, 40))))

        val smaller = cut.made.scaledBy(0.25).recounted()

        assertEquals(2, smaller.facts.pieces)
        assertEquals(2, piecesOf(smaller.cutout))
    }

    @Test
    fun `scaling by one half halves the picture and the four facts, rounding down`() {
        val cut = cutOf(cutOutWithMask(original(), answer(200, 100, listOf(60, 20, 80, 61))))
        assertEquals(65, cut.made.cutout.height, "control: an odd height before scaling")

        val half = cut.made.scaledBy(0.5)

        assertEquals(42, half.cutout.width)
        assertEquals(32, half.cutout.height)
        assertEquals(100, half.facts.canvasWidth)
        assertEquals(50, half.facts.canvasHeight)
        assertEquals(29, half.facts.x)
        assertEquals(9, half.facts.y)
        assertNull(half.facts.ground)
        assertTrue(half.facts.x + half.cutout.width <= half.facts.canvasWidth)
        assertTrue(half.facts.y + half.cutout.height <= half.facts.canvasHeight)
    }
}
