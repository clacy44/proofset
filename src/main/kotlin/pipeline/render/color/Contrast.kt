package io.github.clacy44.creative.pipeline.render.color

import java.awt.Color
import kotlin.math.pow

/** The contrast ratio that text of a normal size needs against what is behind it: 4.5 to 1 (WCAG 2). */
private const val MIN_CONTRAST = 4.5

/** The contrast ratio that large text needs: 3 to 1 (WCAG 2). */
private const val MIN_LARGE_CONTRAST = 3.0

private const val LARGE_TEXT_PX = 24.0
private const val LARGE_BOLD_TEXT_PX = 18.67
private const val BOLD_WEIGHT = 700

/**
 * The contrast the text of [sizePx] and [weight] needs: 3.0 to 1 for large text, 4.5 to 1 otherwise. The rule of the
 * review and of the compiler's choice of an accent.
 */
internal fun neededContrast(sizePx: Double, weight: Int): Double =
    if (sizePx >= LARGE_TEXT_PX || (sizePx >= LARGE_BOLD_TEXT_PX && weight >= BOLD_WEIGHT)) {
        MIN_LARGE_CONTRAST
    } else {
        MIN_CONTRAST
    }

/** The WCAG contrast ratio of two colors, from 1 (identical) to 21 (black on white). */
internal fun contrastRatio(a: Color, b: Color): Double {
    val (lighter, darker) = listOf(relativeLuminance(a), relativeLuminance(b)).sortedDescending()

    return (lighter + 0.05) / (darker + 0.05)
}

/** WCAG 2 relative luminance: sRGB channels linearized, then weighted by how bright the eye sees each. */
internal fun relativeLuminance(color: Color): Double {
    fun linear(channel: Int): Double {
        val c = channel / 255.0
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    return 0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)
}
