package io.github.clacy44.creative

import io.github.clacy44.creative.model.BrandKit
import io.github.clacy44.creative.model.loadBrandKit
import java.awt.Color
import java.awt.image.BufferedImage
import java.nio.file.Path

/** The brand kit shipped in brand/, loaded the first time a test asks for it and then shared by all tests. */
internal val exampleBrandKit: BrandKit by lazy { loadBrandKit(Path.of("brand/brand.json")) }

/** An image of one colour, 400 by 300: smaller than every canvas, and 4:3, a shape none of the ratios has. */
internal fun solidImage(color: Color): BufferedImage {
    val image = BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB)
    val g = image.createGraphics()
    g.color = color
    g.fillRect(0, 0, image.width, image.height)
    g.dispose()
    return image
}
