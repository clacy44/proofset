package io.github.clacy44.creative.pipeline.render.draw

import io.github.clacy44.creative.pipeline.render.ShadowSpec
import java.awt.image.BufferedImage
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val BLUR_PASSES = 3

/**
 * The silhouette of [content] (its alpha), tinted and blurred, offset by the shadow's dx and dy: a box blur of three
 * passes of radius blur / 3, which approximates a Gaussian. The result has the size of [content].
 */
internal fun shadowOf(content: BufferedImage, shadow: ShadowSpec, scale: Double): BufferedImage {
    val w = content.width
    val h = content.height
    val argb = content.getRGB(0, 0, w, h, null, 0, w)
    val alpha = FloatArray(w * h) { (argb[it] ushr 24) / 255f }
    val radius = (shadow.blur * scale / BLUR_PASSES).roundToInt()

    if (radius > 0) {
        val scratch = FloatArray(max(w, h))
        repeat(BLUR_PASSES) {
            for (y in 0 until h)
                boxBlur(
                    a = alpha,
                    start = y * w,
                    stride = 1,
                    n = w,
                    r = radius,
                    scratch = scratch
                )

            for (x in 0 until w)
                boxBlur(
                    a = alpha,
                    start = x,
                    stride = w,
                    n = h,
                    r = radius,
                    scratch = scratch
                )
        }
    }

    val dx = (shadow.dx * scale).roundToInt()
    val dy = (shadow.dy * scale).roundToInt()
    val rgb = shadow.color.rgb and 0xFFFFFF
    val strength = shadow.color.alpha / 255f
    val out = IntArray(w * h)

    for (y in max(0, dy) until min(h, h + dy)) {
        for (x in max(0, dx) until min(w, w + dx)) {
            val a = alpha[(y - dy) * w + (x - dx)] * strength
            out[y * w + x] = ((a * 255f + 0.5f).toInt().coerceIn(0, 255) shl 24) or rgb
        }
    }

    val result = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    result.setRGB(0, 0, w, h, out, 0, w)

    return result
}

/**
 * One box blur of radius [r] along a row or column of [n] samples starting at [start], samples [stride] apart; outside
 * is zero.
 */
private fun boxBlur(a: FloatArray, start: Int, stride: Int, n: Int, r: Int, scratch: FloatArray) {
    val inverse = 1f / (2 * r + 1)
    var sum = 0f

    for (i in 0..min(r, n - 1))
        sum += a[start + i * stride]

    for (x in 0 until n) {
        scratch[x] = sum * inverse
        val entering = x + r + 1
        val leaving = x - r

        if (entering < n)
            sum += a[start + entering * stride]

        if (leaving >= 0)
            sum -= a[start + leaving * stride]
    }

    for (x in 0 until n)
        a[start + x * stride] = scratch[x]
}
