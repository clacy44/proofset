package io.github.clacy44.creative.pipeline.render

import java.awt.Color
import java.awt.image.BufferedImage
import kotlin.math.abs

internal fun BufferedImage.argb(x: Int, y: Int) = getRGB(x, y)
internal fun BufferedImage.alphaAt(x: Int, y: Int) = getRGB(x, y) ushr 24
internal fun BufferedImage.rgbAt(x: Int, y: Int) = Color(getRGB(x, y), true)

internal fun near(a: Color, b: Color, tolerance: Int = 3) =
    abs(a.red - b.red) <= tolerance && abs(a.green - b.green) <= tolerance && abs(a.blue - b.blue) <= tolerance

/** A 400 x 300 picture: left half red, right half blue, the shape no ratio has (the old ComposerTest fixture). */
internal fun redBlue(): BufferedImage {
    val image = BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB)
    val g = image.createGraphics()
    g.color = Color.RED
    g.fillRect(0, 0, 200, 300)
    g.color = Color.BLUE
    g.fillRect(200, 0, 200, 300)
    g.dispose()
    return image
}

internal val fixtureImages = ImageSource { ref -> if (ref == "redblue") redBlue() else seedImages.image(ref) }
internal fun ctx() = migasolContext(fixtureImages)

