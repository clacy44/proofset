package io.github.clacy44.creative.studio.asset

import java.awt.Color
import java.awt.image.BufferedImage

/** The side, in pixels, of the plain backdrop the studio makes for a product that is shown alone. */
const val PLAIN_BACKDROP_SIDE = 64

/** A [PLAIN_BACKDROP_SIDE] square picture that is all [color] (its alpha is left out). */
fun plainBackdropImage(color: Color): BufferedImage {
    val image = BufferedImage(PLAIN_BACKDROP_SIDE, PLAIN_BACKDROP_SIDE, BufferedImage.TYPE_INT_RGB)
    val graphics = image.createGraphics()
    graphics.color = Color(color.red, color.green, color.blue)
    graphics.fillRect(0, 0, PLAIN_BACKDROP_SIDE, PLAIN_BACKDROP_SIDE)
    graphics.dispose()

    return image
}
