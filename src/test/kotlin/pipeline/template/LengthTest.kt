package io.github.clacy44.creative.pipeline.template

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LengthTest {
    // A 1080 x 1920 artboard: w = 1080, h = 1920, u = 1080.
    private fun eval(text: String, w: Double = 1080.0, h: Double = 1920.0) = evaluateLength(text, w, h)

    @Test
    fun `each unit scales by its own base`() {
        assertEquals(540.0, eval("0.5w"), 1e-9)
        assertEquals(960.0, eval("0.5h"), 1e-9)
        assertEquals(54.0, eval("0.05u"), 1e-9)
        assertEquals(12.0, eval("12px"), 1e-9)
    }

    @Test
    fun `u is the shorter side, whichever it is`() {
        assertEquals(30.0, eval("0.1u", w = 728.0, h = 300.0), 1e-9)
        assertEquals(72.8, eval("0.1u", w = 728.0, h = 728.0 * 1.2), 1e-9)
    }

    @Test
    fun `terms are added and subtracted in order`() {
        assertEquals(0.62 * 1080 - 0.02 * 1080, eval("0.62w - 0.02u"), 1e-9)
        assertEquals(10.0 + 20.0 - 5.0, eval("10px+20px-5px"), 1e-9)
        assertEquals(1080.0 - 0.1 * 1920 + 4, eval("1w - 0.1h + 4px"), 1e-9)
    }

    @Test
    fun `a term may be negative, including after an operator`() {
        assertEquals(-0.1 * 1080, eval("-0.1w"), 1e-9)
        assertEquals(100.0 + 20.0, eval("100px - -20px"), 1e-9)
        assertEquals(100.0 - 20.0, eval("100px + -20px"), 1e-9)
    }

    @Test
    fun `spaces are allowed between tokens`() {
        assertEquals(eval("0.62w-0.02u"), eval("  0.62w  -   0.02u  "), 1e-9)
        assertEquals(eval("0.5w"), eval("0.5 w"), 1e-9)
    }

    @Test
    fun `whole numbers and decimals both parse`() {
        assertEquals(1080.0, eval("1w"), 1e-9)
        assertEquals(0.0, eval("0px"), 1e-9)
        assertEquals(0.016 * 1080, eval("0.016u"), 1e-9)
    }

    @Test
    fun `anything outside the grammar is an error`() {
        listOf(
            "",
            "  ",
            "5",
            "w",
            "0.5",
            "0.5x",
            "0.5W",
            "0.5 %",
            "1e3w",
            ".5w",
            "5.w",
            "+0.5w",
            "- 0.5w",
            "0.5w +",
            "0.5w 0.5u",
            "0.5w * 2",
            "(0.5w)",
            "0.5w - ",
            "0.5w--",
            "pill",
            "0.5ww",
            "0.5pxx",
            "1,5w",
            "0.5w+-",
            "0.5w / 2"
        ).forEach { text -> assertFailsWith<LengthException>("\"$text\" should be rejected") { parseLength(text) } }
    }

    @Test
    fun `the error names the text and the position`() {
        val ex = assertFailsWith<LengthException> { parseLength("0.5w + x") }
        assertEquals(
            "\"0.5w + x\" is not a length: expected a number and a unit (w, h, u or px) at position 8",
            ex.message
        )
    }

    @Test
    fun `lengthProblem reports a sentence or null`() {
        assertNull(lengthProblem("0.5w - 4px"))
        assertNotNull(lengthProblem("0.5 furlongs"))
    }

    @Test
    fun `a parsed length can be evaluated for many artboards`() {
        val length = parseLength("0.5w - 0.1u")
        assertEquals(2, length.terms.size)
        assertEquals(0.5 * 300 - 0.1 * 250, length.evaluate(300.0, 250.0), 1e-9)
        assertEquals(0.5 * 728 - 0.1 * 90, length.evaluate(728.0, 90.0), 1e-9)
    }
}
