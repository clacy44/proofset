package io.github.clacy44.creative.studio.picture.cutout

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/** The pale ground of [cappedBottle], as a photograph of a product on a light table has. */
const val PALE_GROUND = 0xEBF2F9

/** The top row of the cap of [cappedBottle]. */
const val CAP_TOP = 136

/**
 * A 512 x 512 picture of an amber bottle ([bodyWidth] x [bodyHeight], centered, its top at row 196) under a cap 40 pixels wide
 * and 60 tall at 236, [CAP_TOP], on [PALE_GROUND]. The cap is shaded from the top down: its top row is [capStart] levels darker
 * than the ground in every channel, and each row below is half a level darker than the one above it.
 */
fun cappedBottle(capStart: Int, bodyWidth: Int = 120, bodyHeight: Int = 220): BufferedImage {
    val image = BufferedImage(512, 512, BufferedImage.TYPE_INT_RGB)
    val g = image.createGraphics()
    g.color = Color(PALE_GROUND)
    g.fillRect(0, 0, 512, 512)
    g.color = Color(0x8C4A14)
    g.fillRect(256 - bodyWidth / 2, 196, bodyWidth, bodyHeight)

    for (row in 0 until 60) {
        val dark = capStart + row / 2
        g.color = Color(((PALE_GROUND shr 16) and 0xFF) - dark, ((PALE_GROUND shr 8) and 0xFF) - dark, (PALE_GROUND and 0xFF) - dark)
        g.fillRect(236, CAP_TOP + row, 40, 1)
    }

    g.dispose()

    return image
}

/** [cappedBottle] as the bytes of a PNG file. */
fun cappedBottlePng(capStart: Int): ByteArray =
    ByteArrayOutputStream().also { ImageIO.write(cappedBottle(capStart), "png", it) }.toByteArray()
