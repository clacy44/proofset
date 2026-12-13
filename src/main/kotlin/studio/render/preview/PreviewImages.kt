package io.github.clacy44.creative.studio.render.preview

import io.github.clacy44.creative.pipeline.render.ImageSource
import java.awt.image.BufferedImage

/** The reference a preview gives the plain backdrop it draws from memory, for a product that has no backdrop yet. */
const val PLAIN_BACKDROP_REF = "preview-plain-backdrop"

/** [this] answering [plain] for [PLAIN_BACKDROP_REF] and what [this] answers for every other reference. */
fun ImageSource.withPlain(plain: BufferedImage): ImageSource {
    val inner = this

    return ImageSource { ref -> if (ref == PLAIN_BACKDROP_REF) plain else inner.image(ref) }
}
