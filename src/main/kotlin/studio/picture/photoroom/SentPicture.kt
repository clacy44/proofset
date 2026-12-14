package io.github.clacy44.creative.studio.picture.photoroom

import io.github.clacy44.creative.pipeline.generate.photoroom.PHOTOROOM_MAX_BYTES
import io.github.clacy44.creative.pipeline.generate.photoroom.PHOTOROOM_MAX_PIXELS
import io.github.clacy44.creative.pipeline.generate.photoroom.PHOTOROOM_MAX_SIDE
import io.github.clacy44.creative.studio.api.ApiException
import io.github.clacy44.creative.studio.render.encodeJpeg
import io.ktor.http.HttpStatusCode
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The size at which a picture of [width] by [height] is sent to Photoroom, or null when it is sent at its own size. The
 * picture is made smaller, keeping its shape, only as far as the service's limits need: [PHOTOROOM_MAX_SIDE] on the
 * widest side and [PHOTOROOM_MAX_PIXELS] in all. It is never made larger.
 */
internal fun sentSizeOf(width: Int, height: Int): Pair<Int, Int>? {
    val bySide = PHOTOROOM_MAX_SIDE.toDouble() / max(width, height)
    val byPixels = sqrt(PHOTOROOM_MAX_PIXELS.toDouble() / (width.toLong() * height))
    val scale = min(bySide, byPixels)

    if (scale >= 1.0)
        return null

    return Pair((width * scale).roundToInt().coerceAtLeast(1), (height * scale).roundToInt().coerceAtLeast(1))
}

/**
 * The picture [image] as it is sent to Photoroom: a new JPEG on white, at the size [sentSizeOf] says. It carries none of
 * the file's metadata (camera, place, name). A JPEG over [PHOTOROOM_MAX_BYTES] is refused with 422 photoroom_limit and
 * nothing is sent.
 */
internal fun sentPictureOf(image: BufferedImage): ByteArray {
    val size = sentSizeOf(image.width, image.height)
    val width = size?.first ?: image.width
    val height = size?.second ?: image.height
    val flat = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
    val g = flat.createGraphics()
    g.color = Color.WHITE
    g.fillRect(0, 0, width, height)

    if (size != null)
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)

    g.drawImage(image, 0, 0, width, height, null)
    g.dispose()

    val jpeg = encodeJpeg(flat)

    if (jpeg.size > PHOTOROOM_MAX_BYTES)
        throw ApiException(HttpStatusCode.UnprocessableEntity, "photoroom_limit", PHOTOROOM_TOO_LARGE_SENTENCE)

    return jpeg
}
