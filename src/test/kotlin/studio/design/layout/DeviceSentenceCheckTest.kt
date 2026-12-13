package io.github.clacy44.creative.studio.design.layout

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.layout.seam.FrameCorner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The device-sentence check, run on constructed drawings: no build and no replay. */
class DeviceSentenceCheckTest {
    private fun wide(vararg drawn: Pair<DeviceWord, Set<FrameCorner>>) = SizeDrawing("widescreen of product 1", AspectClass.WIDE, mapOf(*drawn))

    private val topRight = DeviceWord.SWATH to setOf(FrameCorner.TOP_RIGHT)

    @Test
    fun `a sentence that names the corner opposite the drawn one is flagged with what is drawn`() {
        val result = checkDeviceSentences(listOf("The wide draws the swath at the top left corner: the corner it asks for would meet the words."), listOf(wide(topRight)))

        assertEquals(1, result.checked)
        assertEquals(1, result.falseCount)
        assertEquals(listOf("FALSE: The wide draws the swath at the top left corner: the corner it asks for would meet the words. at widescreen of product 1: drawn top right"), result.falseLines)
    }

    @Test
    fun `a sentence that names the corner drawn passes, and so does the word stroke for a swath`() {
        val result = checkDeviceSentences(
            listOf("The wide draws the swath at the top right corner: it keeps clear.", "The wide draws the stroke at the top right corner."),
            listOf(wide(topRight))
        )

        assertEquals(2, result.checked)
        assertEquals(emptyList(), result.falseLines)
        assertEquals("device sentences checked 2, false 0, not read 0", result.lines().last())
    }

    @Test
    fun `only this stroke with two corners drawn is flagged`() {
        val both = DeviceWord.SWATH to setOf(FrameCorner.TOP_RIGHT, FrameCorner.BOTTOM_LEFT)
        val sentence = "The wide draws the swath at the top right corner: it keeps clear. Only this stroke is drawn: the other would meet something."
        val result = checkDeviceSentences(listOf(sentence), listOf(wide(both)))

        assertEquals(listOf("FALSE: $sentence at widescreen of product 1: drawn top right and bottom left"), result.falseLines)
    }

    @Test
    fun `a class and device told both drawn and taken out is flagged`() {
        val band = DeviceWord.BAND to setOf(FrameCorner.TOP_LEFT)
        val drawn = "The wide draws the band rider on the photograph's side: it lies flush with the seam."
        val removed = "wide: rider 1, the band, was taken out because it lay under or beside the words."
        val result = checkDeviceSentences(listOf(drawn, removed), listOf(wide(band)))

        assertTrue(result.falseLines.any { it.startsWith("FALSE: $drawn at the wide: the same class and device is told taken out: $removed") }, result.falseLines.toString())
        assertEquals(2, result.falseCount)
    }

    @Test
    fun `a sentence that tells a device drawn where none is drawn, and one that tells it left out where it is drawn, are flagged`() {
        val drawn = "The wide draws the band rider on the photograph's side: it lies flush with the seam."
        val left = "The wide leaves out the swath rider: it carries one rider."
        val result = checkDeviceSentences(listOf(drawn, left), listOf(wide(topRight)))

        assertEquals(
            listOf("FALSE: $drawn at widescreen of product 1: drawn nothing", "FALSE: $left at widescreen of product 1: drawn top right"),
            result.falseLines
        )
    }

    @Test
    fun `a device sentence no form reads is listed as not read and a sentence of other things is left alone`() {
        val odd = "The dots is written in the secondary: in the accent it is 2.27 to 1 against the surface ground."
        val result = checkDeviceSentences(listOf(odd, "The headline is set at 70 percent of its size."), listOf(wide(topRight)))

        assertEquals(0, result.checked)
        assertEquals(listOf(odd), result.notRead)
        assertEquals(listOf("NOT READ: $odd", "device sentences checked 0, false 0, not read 1"), result.lines())
    }

    @Test
    fun `a class that has no built size is not read`() {
        val result = checkDeviceSentences(listOf("The tall draws the dots at the top left corner: no place keeps them clear."), listOf(wide(topRight)))

        assertEquals(0, result.checked)
        assertEquals(1, result.notRead.size)
    }

    private val band = DeviceWord.BAND to setOf(FrameCorner.TOP_LEFT)
    private val room = "The wide format draws the band rider where the words and the product leave it room."

    @Test
    fun `a sentence that says the device is drawn where there is room is true when some creatives draw it and some do not`() {
        val result = checkDeviceSentences(listOf(room), listOf(wide(band), wide()))

        assertEquals(1, result.checked)
        assertEquals(emptyList(), result.falseLines)
        assertEquals(0, result.notRead.size)
    }

    @Test
    fun `a sentence that says the device is drawn where there is room is false when every creative draws it and when none does`() {
        val all = checkDeviceSentences(listOf(room), listOf(wide(band), wide(band)))
        val none = checkDeviceSentences(listOf(room), listOf(wide(), wide()))

        assertEquals(listOf("FALSE: $room drawn at all of the 2 creatives of the class"), all.falseLines)
        assertEquals(listOf("FALSE: $room drawn at none of the 2 creatives of the class"), none.falseLines)
    }

    @Test
    fun `a sentence that says where it stands follows the words claims that every creative draws the device and names no corner`() {
        val sentence = "The tall format draws the swath; where it stands follows the words and the product."
        fun tall(vararg corners: FrameCorner) = SizeDrawing("1080x1920", AspectClass.TALL, if (corners.isEmpty()) emptyMap() else mapOf(DeviceWord.SWATH to corners.toSet()))

        val every = checkDeviceSentences(listOf(sentence), listOf(tall(FrameCorner.TOP_RIGHT), tall(FrameCorner.BOTTOM_LEFT)))
        val missing = checkDeviceSentences(listOf(sentence), listOf(tall(FrameCorner.TOP_RIGHT), tall()))

        assertEquals(1, every.checked)
        assertEquals(emptyList(), every.falseLines)
        assertEquals(listOf("FALSE: $sentence at 1080x1920: drawn nothing"), missing.falseLines)
    }

    private fun sized(size: String, vararg drawn: Pair<DeviceWord, Set<FrameCorner>>) = SizeDrawing("$size of product 1", AspectClass.WIDE, mapOf(*drawn), size)

    @Test
    fun `a class named with its noun is read as the class, and a sentence of another thing is left alone`() {
        val left = "The wide format leaves out the dots: the photograph is set in a window beside the words."
        val result = checkDeviceSentences(listOf(left, "The accent is set on one line."), listOf(wide(topRight)))

        assertEquals(1, result.checked)
        assertEquals(emptyList(), result.falseLines)
        assertEquals(emptyList(), result.notRead)
    }

    @Test
    fun `a sentence that names sizes is read for the sizes it names and for the other sizes of the class`() {
        val naming = "At 728x90 the wide format leaves out the band rider; at the other wide sizes it draws the band rider."
        val right = listOf(sized("728x90"), sized("970x250", band), sized("1920x1000", band))
        val wrong = listOf(sized("728x90", band), sized("970x250", band), sized("1920x1000"))

        val held = checkDeviceSentences(listOf(naming), right)
        val broken = checkDeviceSentences(listOf(naming), wrong)

        assertEquals(1, held.checked)
        assertEquals(emptyList(), held.falseLines)
        assertEquals(emptyList(), held.notRead)
        assertEquals(1, broken.falseCount)
        assertEquals(
            listOf("FALSE: $naming at 728x90 of product 1: drawn top left", "FALSE: $naming at 1920x1000 of product 1: drawn nothing"),
            broken.falseLines
        )
    }

    @Test
    fun `the parts of a sentence that names sizes may say where the corners are and where there is room`() {
        val naming = "At 160x600 and 300x1050 the skyscraper draws the swath at the top left and bottom right corners; at the other skyscraper sizes it draws the swath where the words and the product leave it room."
        val both = DeviceWord.SWATH to setOf(FrameCorner.TOP_LEFT, FrameCorner.BOTTOM_RIGHT)
        fun sky(size: String, vararg drawn: Pair<DeviceWord, Set<FrameCorner>>) = SizeDrawing(size, AspectClass.SKYSCRAPER, mapOf(*drawn), size)

        val result = checkDeviceSentences(listOf(naming), listOf(sky("160x600", both), sky("300x1050", both), sky("120x600", both), sky("120x600")))

        assertEquals(emptyList(), result.falseLines)
        assertEquals(1, result.checked)
    }

    @Test
    fun `a class and device told drawn where there is room and taken out are flagged`() {
        val removed = "wide: rider 1, the band, was taken out because it lay under or beside the words."
        val result = checkDeviceSentences(listOf(room, removed), listOf(wide(band), wide()))

        assertTrue(result.falseLines.any { it.contains("the same class and device is told taken out") }, result.falseLines.toString())
    }
}
