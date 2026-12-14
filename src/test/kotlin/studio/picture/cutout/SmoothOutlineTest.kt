package io.github.clacy44.creative.studio.picture.cutout

import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

private const val KEY_GREEN = 0x00B140

class SmoothOutlineTest {
    @Test
    fun `a cap whose top fades smoothly into a pale ground is refused as lost, not cut with its top missing`() {
        assertEquals(CutOutcome.NotCut(EDGE_LOST), cutOut(cappedBottle(capStart = 0)))
    }

    @Test
    fun `the same bottle with a cap that stands clear of the ground is cut out with its whole cap`() {
        val result = assertIs<CutOutcome.CutOut>(cutOut(cappedBottle(capStart = 30)))
        assertEquals(CAP_TOP - 2, result.facts.y, "the cut-out starts two pixels above the top of the cap")
        assertEquals(194, result.facts.x)
    }

    @Test
    fun `a cap that is a little darker than the ground is cut out whole, its soft rim being no part of the product`() {
        val result = assertIs<CutOutcome.CutOut>(cutOut(cappedBottle(capStart = 12)))
        assertEquals(CAP_TOP - 1, result.facts.y, "the cut-out starts one pixel above the top row of the cap, where its soft edge is")
        assertEquals(194, result.facts.x)
    }

    @Test
    fun `a soft white cap that is a little darker than the ground is cut out, its blurred rim being no part of the product`() {
        assertIs<CutOutcome.CutOut>(cutOut(whiteCapBottle(darker = 18, sigma = 1.5)))
    }

    @Test
    fun `a fault of the size the real photograph showed is refused`() {
        // This bottle's share is 0.044, between the limit and the 0.046 of the photograph that showed the fault, and under 0.05.
        assertEquals(CutOutcome.NotCut(EDGE_LOST), cutOut(cappedBottle(capStart = 0, bodyWidth = 160, bodyHeight = 260)))
    }

    @Test
    fun `a cap that fades into a key color is not refused by this check, a key having its own edge steps`() {
        val image = BufferedImage(512, 512, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Color(KEY_GREEN)
        g.fillRect(0, 0, 512, 512)
        g.color = Color(0x8C4A14)
        g.fillRect(196, 196, 120, 220)

        for (row in 0 until 60) {
            val dark = row / 2
            g.color = Color(0, ((KEY_GREEN shr 8) and 0xFF) - dark, (KEY_GREEN and 0xFF) - dark)
            g.fillRect(236, CAP_TOP + row, 40, 1)
        }

        g.dispose()

        assertIs<CutOutcome.CutOut>(cutOut(image))
    }

    @Test
    fun `a pale product with a sharp edge on a pale ground is cut out whole`() {
        val image = BufferedImage(512, 512, BufferedImage.TYPE_INT_RGB)
        val g = image.createGraphics()
        g.color = Color(PALE_GROUND)
        g.fillRect(0, 0, 512, 512)
        // A pale body 18 levels darker than the ground, near its color but with a sharp edge, and a dark label on it.
        g.color = Color(0xD9E0E7)
        g.fillRect(196, 156, 120, 200)
        g.color = Color(0x5A6E82)
        g.fillRect(206, 176, 100, 160)
        g.dispose()

        val result = assertIs<CutOutcome.CutOut>(cutOut(image))
        assertEquals(194, result.facts.x)
        assertEquals(154, result.facts.y)
        assertEquals(124, result.cutout.width)
        assertEquals(204, result.cutout.height)
    }
}
