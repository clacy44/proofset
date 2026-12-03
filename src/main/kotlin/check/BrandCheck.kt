package io.github.clacy44.creative.check

import io.github.clacy44.creative.compose.Composition
import io.github.clacy44.creative.compose.scaleTo
import io.github.clacy44.creative.model.BrandKit
import java.awt.Color
import java.awt.image.BufferedImage
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

private const val LOGO_OPAQUE_ALPHA = 200
private const val LOGO_MAX_DIFFERENCE = 12.0
private const val COLOR_TOLERANCE = 24
private const val ACCENT_MIN_PERCENT = 0.02
private const val MIN_CONTRAST = 4.5

/** One brand check on one creative: its name, whether it passed, and the measured value against the limit in words. */
@Serializable
data class CheckResult(val name: String, val passed: Boolean, val detail: String)

/** Runs the three brand checks on the finished pixels of [composition], in the order logo, accent colour, text contrast. */
fun brandChecks(composition: Composition, brand: BrandKit): List<CheckResult> = listOf(
    logoPresent(composition, brand),
    brandColorUsed(composition.image, brand),
    textContrast(composition, brand),
)

private fun logoPresent(composition: Composition, brand: BrandKit): CheckResult {
    val box = composition.logoBox
    val expected = scaleTo(brand.logo, box.width, box.height)
    var total = 0L
    var pixels = 0
    for (y in 0 until box.height) {
        for (x in 0 until box.width) {
            val want = Color(expected.getRGB(x, y), true)
            if (want.alpha > LOGO_OPAQUE_ALPHA) {
                total += channelDifference(want, Color(composition.image.getRGB(box.x + x, box.y + y)))
                pixels++
            }
        }
    }
    if (pixels == 0) return CheckResult("logo_present", false, "the logo has no opaque pixels to compare")
    val mean = total.toDouble() / (pixels * 3)
    return CheckResult(
        "logo_present",
        mean <= LOGO_MAX_DIFFERENCE,
        "logo differs by ${mean.format(1)} per colour channel (allows ${LOGO_MAX_DIFFERENCE.format(1)})",
    )
}

private fun brandColorUsed(image: BufferedImage, brand: BrandKit): CheckResult {
    var matching = 0
    for (y in 0 until image.height) {
        for (x in 0 until image.width) {
            if (isNear(Color(image.getRGB(x, y)), brand.accentColor)) matching++
        }
    }
    val percent = matching * 100.0 / (image.width * image.height)
    return CheckResult(
        "brand_color_used",
        percent >= ACCENT_MIN_PERCENT,
        // Two decimals here: the limit is 0.02, which one decimal would print as 0.0.
        "accent colour covers ${percent.format(2)} percent of the image (needs ${ACCENT_MIN_PERCENT.format(2)})",
    )
}

private fun textContrast(composition: Composition, brand: BrandKit): CheckResult {
    val box = composition.textBox
    var red = 0L
    var green = 0L
    var blue = 0L
    var pixels = 0
    for (y in box.y until box.y + box.height) {
        for (x in box.x until box.x + box.width) {
            val pixel = Color(composition.image.getRGB(x, y))
            if (!isNear(pixel, brand.textColor)) {
                red += pixel.red
                green += pixel.green
                blue += pixel.blue
                pixels++
            }
        }
    }
    if (pixels == 0) return CheckResult("text_contrast", false, "no background pixels inside the text box to measure against")
    val background = Color(
        (red.toDouble() / pixels).roundToInt(),
        (green.toDouble() / pixels).roundToInt(),
        (blue.toDouble() / pixels).roundToInt(),
    )
    val ratio = contrastRatio(brand.textColor, background)
    return CheckResult(
        "text_contrast",
        ratio >= MIN_CONTRAST,
        "contrast ${ratio.format(1)} to 1 (needs ${MIN_CONTRAST.format(1)})",
    )
}

/** The WCAG contrast ratio of two colours, from 1 (identical) to 21 (black on white). Internal so the tests can check the 21. */
internal fun contrastRatio(a: Color, b: Color): Double {
    val (lighter, darker) = listOf(luminance(a), luminance(b)).sortedDescending()
    return (lighter + 0.05) / (darker + 0.05)
}

// WCAG 2 relative luminance: sRGB channels linearised, then weighted by how bright the eye sees each.
private fun luminance(color: Color): Double {
    fun linear(channel: Int): Double {
        val c = channel / 255.0
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)
}

private fun isNear(pixel: Color, color: Color): Boolean =
    abs(pixel.red - color.red) <= COLOR_TOLERANCE &&
        abs(pixel.green - color.green) <= COLOR_TOLERANCE &&
        abs(pixel.blue - color.blue) <= COLOR_TOLERANCE

private fun channelDifference(a: Color, b: Color): Int =
    abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue)

private fun Double.format(decimals: Int): String = String.format(Locale.ROOT, "%.${decimals}f", this)
