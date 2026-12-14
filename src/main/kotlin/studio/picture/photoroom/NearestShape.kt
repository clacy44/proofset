package io.github.clacy44.creative.studio.picture.photoroom

import io.github.clacy44.creative.pipeline.model.AspectRatio
import kotlin.math.abs
import kotlin.math.ln

/** The shape of a creative that is nearest, by the ratio of its width to its height, to a picture of [width] by [height]. */
internal fun nearestShape(width: Int, height: Int): AspectRatio {
    val ratio = width.toDouble() / height

    return AspectRatio.entries.minBy { abs(ln(ratio / (it.width.toDouble() / it.height))) }
}
