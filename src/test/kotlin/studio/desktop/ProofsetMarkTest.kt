package io.github.clacy44.creative.studio.desktop

import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ProofsetMarkTest {
    private fun decode(png: ByteArray): BufferedImage = assertNotNull(ImageIO.read(ByteArrayInputStream(png)))

    private fun assertColour(expectedRgb: Int, image: BufferedImage, x: Int, y: Int) {
        val argb = image.getRGB(x, y)
        assertEquals(255, argb ushr 24, "pixel $x,$y is not opaque")
        listOf(16, 8, 0).forEach { shift ->
            val got = (argb shr shift) and 0xff
            val want = (expectedRgb shr shift) and 0xff
            assertTrue(abs(got - want) <= 6, "pixel $x,$y is %06x, wanted %06x".format(argb and 0xffffff, expectedRgb))
        }
    }

    @Test
    fun `each size decodes to a picture of that size`() {
        markSizes.forEach { size ->
            val image = decode(markPng(size))
            assertEquals(size, image.width)
            assertEquals(size, image.height)
        }
        assertEquals(listOf(16, 32, 48, 256), markSizes)
    }

    @Test
    fun `the picture is paper with a red ring and four dark ticks, and its corners are cut`() {
        val image = decode(markPng(256))
        val unit = 256 / MARK_VIEW_BOX
        assertColour(MARK_PAPER_COLOUR, image, 128, 128)
        val diagonal = (128 + MARK_RADIUS * unit * sqrt(0.5)).toInt() // on the ring, between two ticks
        assertColour(MARK_RING_COLOUR, image, diagonal, diagonal)
        assertColour(MARK_TICK_COLOUR, image, 128, (6.5 * unit).toInt())
        assertColour(MARK_TICK_COLOUR, image, (25.5 * unit).toInt(), 128)
        assertEquals(0, image.getRGB(0, 0) ushr 24, "the corner of the rounded square is transparent")
    }

    @Test
    fun `the icon holds the four pictures as PNG, each entry saying where its picture is`() {
        val ico = markIco()
        val bytes = ByteBuffer.wrap(ico).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0, bytes.getShort(0).toInt())
        assertEquals(1, bytes.getShort(2).toInt(), "type 1 is an icon")
        assertEquals(4, bytes.getShort(4).toInt(), "four entries")
        val sizes = (0 until 4).map { i ->
            val entry = 6 + 16 * i
            val declared = bytes.get(entry).toInt().and(0xff).let { if (it == 0) 256 else it }
            val length = bytes.getInt(entry + 8)
            val offset = bytes.getInt(entry + 12)
            val picture = ico.copyOfRange(offset, offset + length)
            assertEquals(
                listOf<Byte>(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte()),
                picture.take(4)
            )
            assertEquals(declared, decode(picture).width)
            declared
        }
        assertEquals(markSizes, sizes)
        assertEquals(ico.size, 6 + 16 * 4 + (0 until 4).sumOf { bytes.getInt(6 + 16 * it + 8) })
    }

    @Test
    fun `the numbers of the mark are the numbers of the page's own icon`() {
        val page = Files.readString(Path.of("studio-web/index.html"))
        fun number(value: Double) = if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()
        fun colour(value: Int) = "%23" + "%06x".format(value)
        val centre = number(MARK_CENTRE)
        val width = number(MARK_STROKE_WIDTH)
        val box = number(MARK_VIEW_BOX)
        assertTrue("viewBox='0 0 $box $box'" in page, "view box")
        assertTrue("cx='$centre' cy='$centre' r='${number(MARK_RADIUS)}' fill='none' stroke='${colour(MARK_RING_COLOUR)}' stroke-width='$width'" in page, "ring")
        assertTrue("d='$MARK_TICKS' stroke='${colour(MARK_TICK_COLOUR)}' stroke-width='$width' stroke-linecap='round'" in page, "ticks")
        val theme = Files.readString(Path.of("studio-web/src/app/theme.css"))
        assertTrue("--paper: #%06x;".format(MARK_PAPER_COLOUR) in theme, "paper colour")
    }
}
