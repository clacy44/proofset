package io.github.clacy44.creative.pipeline.check

import io.github.clacy44.creative.pipeline.model.BrandKit
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.createGraphics
import io.github.clacy44.creative.pipeline.render.draw.drawPicture
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.serialization.Serializable

private const val LOGO_OPAQUE_ALPHA = 200
private const val LOGO_MAX_DIFFERENCE = 12.0
private const val COLOR_TOLERANCE = 24
private const val ACCENT_MIN_PERCENT = 0.02

/**
 * One brand check on one creative: its name, whether it passed, and in words what is true (on a failure, the measured
 * value against the limit).
 */
@Serializable
data class CheckResult(
    val name: String,
    val passed: Boolean,
    val detail: String,
    val measured: String? = null,
    val limit: String? = null
)

/**
 * Runs the two pixel checks on a finished creative: the logo is where the document drew it and unchanged, and the
 * brand's accent color appears in the picture. [logoBox] is the logo's drawn rectangle in the image (a Rectangle is
 * accepted; the renderer's own metrics are fractional, and the check wants them as they are), or null when the document
 * has no logo to look at. [logo] is the picture of the logo variant the document draws, which is the brand's primary
 * logo unless the layout used another. [ground] is the same document drawn without the logo, at the scale of [image]:
 * the logo is expected over what it is really drawn on, so a plate or a panel behind a soft edge does not count as a
 * difference; null expects the logo alone, as before. [reviewCreative] maps the results to outcomes; the contrast check
 * is per layer and lives in DocumentChecks.kt.
 */
fun brandChecks(
    image: BufferedImage,
    logoBox: Rectangle2D?,
    brand: BrandKit,
    logo: BufferedImage = brand.logo,
    ground: BufferedImage? = null
): List<CheckResult> = listOf(
    logoPresent(
        image = image,
        box = logoBox,
        logo = logo,
        ground = ground
    ),
    brandColorUsed(image, brand)
)

private fun logoPresent(
    image: BufferedImage,
    box: Rectangle2D?,
    logo: BufferedImage,
    ground: BufferedImage?
): CheckResult {
    if (box == null || box.width <= 0.0 || box.height <= 0.0)
        return CheckResult(name = "logo_present", passed = false, detail = "the creative has no logo to compare")

    // The brand's logo drawn the way the renderer draws a logo layer, into a patch that covers the box to whole pixels.
    // Scaling it to whole pixels instead would sample differently from the picture, and a small, sharp logo would fail
    // by that alone.
    val x0 = floor(box.x).toInt()
    val y0 = floor(box.y).toInt()
    val width = ceil(box.maxX).toInt() - x0
    val height = ceil(box.maxY).toInt() - y0
    val inBox = Box(
        x = box.x - x0,
        y = box.y - y0,
        width = box.width,
        height = box.height
    )

    // The logo alone says which pixels are the logo's; the same logo over the ground says what they should look like.
    val alone = logoPatch(
        width = width,
        height = height,
        ground = null,
        x0 = 0,
        y0 = 0,
        logo = logo,
        box = inBox
    )

    val expected = if (ground == null) {
        alone
    } else {
        logoPatch(
            width = width,
            height = height,
            ground = ground,
            x0 = x0,
            y0 = y0,
            logo = logo,
            box = inBox
        )
    }

    var total = 0L
    var pixels = 0
    for (y in 0 until expected.height) {
        val iy = y0 + y

        if (iy < 0 || iy >= image.height)
            continue

        for (x in 0 until expected.width) {
            val ix = x0 + x

            if (ix < 0 || ix >= image.width)
                continue

            if (alone.getRGB(x, y) ushr 24 > LOGO_OPAQUE_ALPHA) {
                total += channelDifference(expected.getRGB(x, y), image.getRGB(ix, iy))
                pixels++
            }
        }
    }

    if (pixels == 0)
        return CheckResult(name = "logo_present", passed = false, detail = "the logo has no opaque pixels to compare")

    val mean = total.toDouble() / (pixels * 3)
    val matches = mean <= LOGO_MAX_DIFFERENCE

    // A pass says what is true in plain words; the measured sentence is kept for a failure, and the numbers stay in
    // measured and limit.
    val detail = if (matches) {
        "the logo matches the brand kit"
    } else {
        "logo differs by ${mean.format(decimals = 1)} per color channel (allows ${LOGO_MAX_DIFFERENCE.format(decimals = 1)})"
    }

    return CheckResult(
        name = "logo_present",
        passed = matches,
        detail = detail,
        measured = mean.format(decimals = 1),
        limit = LOGO_MAX_DIFFERENCE.format(decimals = 1)
    )
}

/**
 * A [width] x [height] patch with [logo] drawn into [box] the way the renderer draws a logo layer, over the pixels of
 * [ground] that start at ([x0], [y0]) when there is a ground, else on nothing.
 */
private fun logoPatch(
    width: Int,
    height: Int,
    ground: BufferedImage?,
    x0: Int,
    y0: Int,
    logo: BufferedImage,
    box: Box
): BufferedImage {
    val patch = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    if (ground != null) {
        for (y in 0 until height) {
            for (x in 0 until width) {
                val gx = x0 + x
                val gy = y0 + y

                if (gx in 0 until ground.width && gy in 0 until ground.height)
                    patch.setRGB(x, y, ground.getRGB(gx, gy))
            }
        }
    }

    val g = createGraphics(patch)
    drawPicture(
        g = g,
        image = logo,
        sx = 0.0,
        sy = 0.0,
        sw = logo.width.toDouble(),
        sh = logo.height.toDouble(),
        dest = box,
        scale = 1.0
    )
    g.dispose()

    return patch
}

private fun brandColorUsed(image: BufferedImage, brand: BrandKit): CheckResult {
    val width = image.width
    val height = image.height

    // One bulk read: a getRGB call per pixel would dominate a run of sixty creatives.
    val pixels = image.getRGB(0, 0, width, height, null, 0, width)
    val accent = brand.accentColor.rgb
    var matching = 0L

    for (pixel in pixels)
        if (isNear(pixel, accent))
            matching++

    val percent = matching * 100.0 / (width.toLong() * height)
    val used = percent >= ACCENT_MIN_PERCENT

    // Two decimals here: the limit is 0.02, which one decimal would print as 0.0.
    val detail = if (used) {
        "the brand's accent color is used"
    } else {
        "accent color covers ${percent.format(decimals = 2)} percent of the image " +
            "(needs ${ACCENT_MIN_PERCENT.format(decimals = 2)})"
    }

    return CheckResult(
        name = "brand_color_used",
        passed = used,
        detail = detail,
        measured = percent.format(decimals = 2),
        limit = ACCENT_MIN_PERCENT.format(decimals = 2)
    )
}

private fun isNear(pixel: Int, color: Int): Boolean =
    abs((pixel shr 16 and 0xFF) - (color shr 16 and 0xFF)) <= COLOR_TOLERANCE &&
        abs((pixel shr 8 and 0xFF) - (color shr 8 and 0xFF)) <= COLOR_TOLERANCE &&
        abs((pixel and 0xFF) - (color and 0xFF)) <= COLOR_TOLERANCE

private fun channelDifference(a: Int, b: Int): Int =
    abs((a shr 16 and 0xFF) - (b shr 16 and 0xFF)) +
        abs((a shr 8 and 0xFF) - (b shr 8 and 0xFF)) +
        abs((a and 0xFF) - (b and 0xFF))

