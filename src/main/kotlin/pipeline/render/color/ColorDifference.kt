package io.github.clacy44.creative.pipeline.render.color

import java.awt.Color
import kotlin.math.cbrt
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The CIE76 color difference (delta E) of two colors: the distance of their L*a*b* values under D65. Lime on cream has a WCAG ratio of
 * 1.05 yet differs by well over 20, which is why a plate of one on the other shows; a difference under about 20 is two colors that read
 * as one.
 */
fun colorDifference(a: Color, b: Color): Double {
    val (l1, a1, b1) = lab(a)
    val (l2, a2, b2) = lab(b)

    return sqrt((l1 - l2).pow(2) + (a1 - a2).pow(2) + (b1 - b2).pow(2))
}

private fun lab(color: Color): Triple<Double, Double, Double> {
    fun linear(channel: Int): Double {
        val c = channel / 255.0
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    val r = linear(color.red)
    val g = linear(color.green)
    val b = linear(color.blue)
    val x = (0.4124564 * r + 0.3575761 * g + 0.1804375 * b) / 0.95047
    val y = 0.2126729 * r + 0.7151522 * g + 0.0721750 * b
    val z = (0.0193339 * r + 0.1191920 * g + 0.9503041 * b) / 1.08883

    fun f(t: Double) = if (t > 216.0 / 24389.0) cbrt(t) else (24389.0 / 27.0 * t + 16.0) / 116.0

    return Triple(116.0 * f(y) - 16.0, 500.0 * (f(x) - f(y)), 200.0 * (f(y) - f(z)))
}
