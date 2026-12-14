package io.github.clacy44.creative.studio.picture.cutout

import java.awt.Color
import java.awt.image.BufferedImage
import java.awt.image.ConvolveOp
import java.awt.image.Kernel
import kotlin.math.ceil
import kotlin.math.exp

/**
 * A 512 x 512 picture of a dark bottle (120 x 220 at 196, 196) under a cap of one even shade, 40 pixels wide and 60 tall at 236,
 * [CAP_TOP], on [PALE_GROUND]. The cap is [darker] levels darker than the ground in every channel, and the whole picture is
 * blurred by a Gaussian of [sigma] pixels, as a lens softens every edge of a photograph.
 */
fun whiteCapBottle(darker: Int, sigma: Double): BufferedImage {
    val image = BufferedImage(512, 512, BufferedImage.TYPE_INT_RGB)
    val g = image.createGraphics()
    g.color = Color(PALE_GROUND)
    g.fillRect(0, 0, 512, 512)
    g.color = Color(0x3A2A1E)
    g.fillRect(196, 196, 120, 220)
    g.color = Color(((PALE_GROUND shr 16) and 0xFF) - darker, ((PALE_GROUND shr 8) and 0xFF) - darker, (PALE_GROUND and 0xFF) - darker)
    g.fillRect(236, CAP_TOP, 40, 60)
    g.dispose()

    return blurred(image, sigma)
}

private fun blurred(image: BufferedImage, sigma: Double): BufferedImage {
    val reach = ceil(sigma * 3).toInt()
    val weights = FloatArray(2 * reach + 1) { exp(-((it - reach) * (it - reach)) / (2 * sigma * sigma)).toFloat() }
    val total = weights.sum()
    val kernel = FloatArray(weights.size) { weights[it] / total }
    val across = ConvolveOp(Kernel(kernel.size, 1, kernel), ConvolveOp.EDGE_NO_OP, null)
    val down = ConvolveOp(Kernel(1, kernel.size, kernel), ConvolveOp.EDGE_NO_OP, null)

    return down.filter(across.filter(image, null), null)
}
