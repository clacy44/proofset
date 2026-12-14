package io.github.clacy44.creative.pipeline.check.document

import java.awt.image.BufferedImage

/**
 * Whether every pixel of this picture, its alpha included, is the same. Such a picture cannot look soft however far it
 * is enlarged. The picture is read row by row and the scan stops after the first row that holds a pixel that differs, so
 * a picture with a flat band at the top is read until its first row with detail, and a flat picture is read whole.
 */
internal fun BufferedImage.isOneColor(): Boolean {
    val row = IntArray(width)
    val first = getRGB(0, 0)

    for (y in 0 until height) {
        getRGB(0, y, width, 1, row, 0, width)

        if (row.any { it != first })
            return false
    }

    return true
}
