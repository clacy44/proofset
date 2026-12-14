package io.github.clacy44.creative.studio.picture.photoroom

import io.github.clacy44.creative.studio.render.encodePng
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val EXIF_MARKER = "Exif"

class SentPictureTest {
    private fun colored(width: Int, height: Int, type: Int = BufferedImage.TYPE_INT_RGB): BufferedImage {
        val image = BufferedImage(width, height, type)
        val g = image.createGraphics()
        g.color = Color(200, 120, 40)
        g.fillRect(0, 0, width, height)
        g.dispose()

        return image
    }

    private fun contains(bytes: ByteArray): Boolean = String(bytes, Charsets.ISO_8859_1).contains(EXIF_MARKER)

    @Test
    fun `a picture within both limits is sent at its own size`() {
        assertNull(sentSizeOf(4000, 3000))
        assertNull(sentSizeOf(5000, 5000), "25 megapixels exactly is within the limit")
        assertNull(sentSizeOf(6000, 4000))
        assertNull(sentSizeOf(1, 1))
    }

    @Test
    fun `a picture over a limit is made smaller by the tighter one, in its own shape`() {
        assertEquals(6000 to 857, sentSizeOf(7000, 1000), "the side limit")
        assertEquals(5477 to 4564, sentSizeOf(6000, 5000), "the pixel limit")
        assertEquals(6000 to 9, sentSizeOf(7000, 10), "a short side is rounded, not floored")
        assertEquals(6000 to 1, sentSizeOf(60000, 1), "a side is at least one pixel")
    }

    @Test
    fun `a very wide picture is sent as a JPEG of the scaled size`() {
        val sent = sentPictureOf(colored(7000, 10))

        val decoded = assertNotNull(ImageIO.read(ByteArrayInputStream(sent)))
        assertEquals(6000, decoded.width)
        assertEquals(9, decoded.height)
    }

    @Test
    fun `a small PNG is sent as a new JPEG of the same size with no metadata`() {
        val png = encodePng(colored(300, 200))

        val sent = sentPictureOf(ImageIO.read(ByteArrayInputStream(png)))

        assertEquals(0xFF.toByte(), sent[0])
        assertEquals(0xD8.toByte(), sent[1])
        assertTrue(!contains(sent), "the JPEG carries no Exif block")
        val decoded = assertNotNull(ImageIO.read(ByteArrayInputStream(sent)))
        assertEquals(300, decoded.width)
        assertEquals(200, decoded.height)
        val middle = Color(decoded.getRGB(150, 100))
        assertTrue(abs(middle.red - 200) < 12 && abs(middle.green - 120) < 12, "the color survives the encoding")
    }

    @Test
    fun `a see-through picture is sent on white`() {
        val sent = sentPictureOf(BufferedImage(40, 40, BufferedImage.TYPE_INT_ARGB))

        val decoded = assertNotNull(ImageIO.read(ByteArrayInputStream(sent)))
        val corner = Color(decoded.getRGB(2, 2))
        assertTrue(corner.red > 240 && corner.green > 240 && corner.blue > 240, "the corner is $corner")
    }
}
