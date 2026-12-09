package io.github.clacy44.creative.studio.render

import io.github.clacy44.creative.pipeline.model.AspectRatio
import io.github.clacy44.creative.pipeline.template.heroShapeFor
import io.github.clacy44.creative.studio.document.store.DocKey
import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

/**
 * A PNG of [image]. With [fast] the writer is told to deflate as little as possible (D.4: on localhost latency matters
 * more than size), which is what a sprite or a preview wants; an export wants the default.
 */
fun encodePng(image: BufferedImage, fast: Boolean = false): ByteArray {
    val writer = ImageIO.getImageWritersByFormatName("png").next()
    val out = ByteArrayOutputStream()

    try {
        ImageIO.createImageOutputStream(out).use { stream ->
            writer.output = stream
            val param = writer.defaultWriteParam

            if (fast && param.canWriteCompressed()) {
                param.compressionMode = ImageWriteParam.MODE_EXPLICIT
                param.compressionQuality = 1.0f
            }

            writer.write(null, IIOImage(image, null, null), param)
        }
    } finally {
        writer.dispose()
    }

    return out.toByteArray()
}

/** A JPEG of [image] flattened on white (JPEG has no alpha), at [quality] (G.4: 0.92). */
fun encodeJpeg(image: BufferedImage, quality: Float = 0.92f): ByteArray {
    val flat = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_RGB)
    val g = flat.createGraphics()
    g.color = Color.WHITE
    g.fillRect(0, 0, flat.width, flat.height)
    g.drawImage(image, 0, 0, null)
    g.dispose()

    val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
    val out = ByteArrayOutputStream()

    try {
        ImageIO.createImageOutputStream(out).use { stream ->
            writer.output = stream
            val param = writer.defaultWriteParam
            param.compressionMode = ImageWriteParam.MODE_EXPLICIT
            param.compressionQuality = quality

            writer.write(null, IIOImage(flat, null, null), param)
        }
    } finally {
        writer.dispose()
    }

    return out.toByteArray()
}

/** G.4: the file name of one exported creative, `<campaignId>_<productId>_<formatId>_<W>x<H>_<locale>.<png|jpg>`. */
fun exportFileName(campaignId: String, key: DocKey, width: Int, height: Int, jpeg: Boolean): String =
    "${campaignId}_${key.productId}_${key.formatId}_${width}x${height}_${key.locale}." + if (jpeg) "jpg" else "png"

/**
 * The engine's ratio folder ("1x1", "9x16" or "16x9") of the hero shape nearest this size, the same choice the engine
 * makes for a format's hero, so every export has at most three ratio folders per product and the file name keeps the
 * exact size.
 */
fun ratioFolder(width: Int, height: Int): String {
    val aspect = width.toDouble() / height
    val shapes = AspectRatio.entries.toSet()

    return heroShapeFor(aspect, shapes).folder
}

/**
 * The path of one exported creative inside an export: `<productId>/<ratio folder>/<file name>`, with "/" between the
 * parts (also inside the ZIP).
 */
fun exportRelativePath(key: DocKey, width: Int, height: Int, fileName: String): String =
    "${key.productId}/${ratioFolder(width, height)}/$fileName"
