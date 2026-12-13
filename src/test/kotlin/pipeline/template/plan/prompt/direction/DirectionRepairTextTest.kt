package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.mend.Mend
import io.github.clacy44.creative.pipeline.template.plan.mend.MendKind
import io.github.clacy44.creative.pipeline.template.plan.proof.ProofFault
import io.github.clacy44.creative.pipeline.template.plan.rules.word
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The text that goes back to a model after a direction was refused: the faults by class, in direction words. */
class DirectionRepairTextTest {
    private val first = "FIRST REQUEST"

    private val previous = "{\"name\":\"Red Cut\",\"idea\":\"x\",\"direction\":{}}"

    private val mends = listOf(
        Mend(AspectClass.WIDE, MendKind.BANNER_FAMILY, "the wide banner is the family's: a headline does not fit at 728x90"),
        Mend(AspectClass.TALL, MendKind.RIDER_REMOVED, "tall: the band was left out because it covered the product")
    )

    private val faults = listOf(
        ProofFault(null, "name: has 40 characters; use 3 to 32"),
        ProofFault(AspectClass.STRIP, "strip photograph: it is cut by 15 percent at 320x50"),
        ProofFault(AspectClass.TALL, "tall text area: 4 by 3 cells; the smallest is 10 by 4"),
        ProofFault(AspectClass.TALL, "tall text area: 4 by 3 cells; the smallest is 10 by 4"),
        ProofFault(AspectClass.TALL, "tall button: the band covers it"),
        ProofFault(AspectClass.SQUARE, "square words: the photograph lies under them")
    )

    private val text = directionRepairText(first, previous, mends, faults, listOf("the tall shape at Half-page 300x600", "the square shape at Square social 1080x1080"))

    private fun keysLine(where: String, keys: String) = "In the $where, your direction decides this through: $keys."

    @Test
    fun `the text holds the first request, the previous direction and the corrections, in the specified words`() {
        val lines = text.lines()

        assertEquals(first, lines.first())
        assertEquals(previous, lines[lines.indexOf("Your previous direction:") + 1])
        assertTrue("The studio expanded it into a layout for every size by its laws. It changed or left out these, and it will do so again for the same words:" in lines)
        assertTrue("- wide: the wide banner is the family's: a headline does not fit at 728x90" in lines)
        assertTrue("- tall: the band was left out because it covered the product" in lines, "a correction that begins with its class is not prefixed twice")
        assertTrue("The layouts made from it were refused for these faults, by class of size. Where a sentence names cells, columns, rows, panels or windows, those are the studio's to set: change the words of your direction named after each class instead." in lines)
        assertEquals("Return the whole corrected direction as one JSON object: name, idea and direction. Keep this candidate's style, density and cell.", lines.last())
    }

    @Test
    fun `the faults are grouped by class in the order of the classes, the whole design last, each sentence unchanged and once`() {
        val lines = text.lines()
        val order = listOf("tall class", "square class", "strip class", "whole design").map { where -> lines.indexOfFirst { it.startsWith("In the $where,") } }

        assertTrue(order.all { it > 0 }, order.toString())
        assertEquals(order.sorted(), order)

        val tall = lines.indexOfFirst { it.startsWith("In the tall class,") }
        assertEquals(
            listOf("1. tall text area: 4 by 3 cells; the smallest is 10 by 4", "2. tall button: the band covers it"),
            lines.subList(tall - 2, tall)
        )
        assertEquals("1. strip photograph: it is cut by 15 percent at 320x50", lines[lines.indexOfFirst { it.startsWith("In the strip class,") } - 1])
        assertEquals("1. name: has 40 characters; use 3 to 32", lines[lines.indexOfFirst { it.startsWith("In the whole design,") } - 1])
        assertFalse(lines.any { it.startsWith("In the skyscraper class") || it.startsWith("In the landscape class") }, "a class with no fault is not named")
    }

    @Test
    fun `each class is followed by the keys of the direction that decide it`() {
        val common = "photo.share, arrangement, seam, riders, type.size, button.place and logo.size"
        val expected = mapOf(
            AspectClass.SKYSCRAPER to "photo.upright",
            AspectClass.TALL to "photo.upright",
            AspectClass.PORTRAIT to "photo.upright",
            AspectClass.SQUARE to "photo.square",
            AspectClass.LANDSCAPE to "photo.end",
            AspectClass.WIDE to "photo.end",
            AspectClass.STRIP to "photo.strip"
        )

        for (shape in AspectClass.entries) {
            val one = directionRepairText(first, previous, emptyList(), listOf(ProofFault(shape, "${shape.word}: a fault")), emptyList())

            assertTrue(keysLine("${shape.word} class", "${expected.getValue(shape)}, $common") in one.lines(), shape.word)
        }

        val whole = directionRepairText(first, previous, emptyList(), listOf(ProofFault(null, "name: a fault")), emptyList())

        assertTrue(keysLine("whole design", "name, idea, type.set, type.accent, type.accentFace, ground, photo.tone and photo.mask") in whole.lines())
    }

    @Test
    fun `without corrections the text does not say that the studio changed anything`() {
        val one = directionRepairText(first, previous, emptyList(), faults, emptyList())

        assertFalse("The studio expanded it" in one)
        assertFalse("The first" in one, "no pictures, so no paragraph about them")
    }

    @Test
    fun `the paragraph about the drawings is plural for several and singular for one`() {
        assertTrue(
            "The first 2 pictures sent with this request are your previous direction as the studio expanded, corrected and drew it: picture 1 is the tall shape at Half-page 300x600, picture 2 the square shape at Square social 1080x1080. Gray boxes stand in for the logo and for words this request does not send; they are not faults. The pictures after them are the campaign's photographs, as in the first request. Look at the drawings before you mend: they show the faults named below." in text.lines()
        )

        val one = directionRepairText(first, previous, mends, faults, listOf("the tall shape at Half-page 300x600"))

        assertTrue(
            "The first picture sent with this request is your previous direction as the studio expanded, corrected and drew it: it is the tall shape at Half-page 300x600. Gray boxes stand in for the logo and for words this request does not send; they are not faults. The pictures after it are the campaign's photographs, as in the first request. Look at the drawing before you mend: it shows the faults named below." in one.lines()
        )
    }

    @Test
    fun `an answer that is no direction gets the not-read sentence and the direction's return line`() {
        val reasons = (1..20).map { "reason $it " + "x".repeat(450) }
        val again = directionAnswerRepairText(first, "not json", reasons)
        val lines = again.lines()

        assertEquals(first, lines.first())
        assertEquals("not json", lines[lines.indexOf("Your previous answer:") + 1])
        assertTrue("The answer could not be read as an art direction for these reasons:" in lines)
        assertFalse("It was refused for these reasons:" in again || "Return the whole corrected plan as JSON only." in again)
        assertEquals("16. reason 16 " + "x".repeat(400 - "reason 16 ".length), lines.single { it.startsWith("16. ") })
        assertFalse(lines.any { it.startsWith("17. ") })
        assertEquals("Return the whole corrected direction as one JSON object: name, idea and direction. Keep this candidate's style, density and cell.", lines.last())
    }

    @Test
    fun `the recorded text is the one written`() {
        val written = text + "\n=====\n" + directionAnswerRepairText(first, "not json", listOf("The answer has 9000 characters; at most 8000 are read."))

        if (recording()) {
            record("direction-repair.txt", written)
            return
        }

        assertEquals(recorded("direction-repair.txt"), written)
    }
}
