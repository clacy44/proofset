package io.github.clacy44.creative.pipeline.render

import java.awt.image.BufferedImage

/** Where the renderer gets pictures: a reference such as an asset id or "hero/<productId>/<ratio folder>". */
fun interface ImageSource {
    /** The decoded image for [ref], or null when it is missing. */
    fun image(ref: String): BufferedImage?
}
