package io.github.clacy44.creative.compose

import io.github.clacy44.creative.model.AspectRatio
import io.github.clacy44.creative.model.BrandKit
import java.awt.Color
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// Every size is a fraction of unit, the shorter side of the output, so the layout scales.
private const val MARGIN = 0.06f
private const val LARGEST_TEXT_SIZE = 0.08f
private const val SMALLEST_TEXT_SIZE = 0.045f
private const val RULE_WIDTH = 0.10f
private const val RULE_HEIGHT = 0.01f
private const val RULE_TEXT_GAP = 0.025f
private const val FADE_LENGTH = 0.25f
private const val LOGO_WIDTH = 0.24f

// Fractions of the PORTRAIT height, kept clear because Stories and Reels draw their own controls there.
private const val PORTRAIT_TOP_CLEAR = 0.14f
private const val PORTRAIT_BOTTOM_CLEAR = 0.20f

private const val SCRIM_ALPHA = 153 // 60 percent of 255; over pure white it still leaves white text above 4.5 to 1

/** The finished creative, plus where the message and the logo were drawn so the brand checks know where to look. */
class Composition(val image: BufferedImage, val textBox: Rectangle, val logoBox: Rectangle)

/** Scales [image] to exactly [width] by [height] with bicubic interpolation, keeping transparency. */
fun scaleTo(image: BufferedImage, width: Int, height: Int): BufferedImage {
    val scaled = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    val g = hintedGraphics(scaled)
    g.drawImage(image, 0, 0, width, height, null)
    g.dispose()
    return scaled
}

/**
 * Draws one creative: the hero covering the canvas, a scrim, the accent rule, the [message] and the logo.
 * Throws [MessageTooLongException] if the message cannot be fitted.
 */
fun compose(hero: BufferedImage, ratio: AspectRatio, message: String, brand: BrandKit): Composition {
    val unit = min(ratio.width, ratio.height).toFloat()
    val safe = safeArea(ratio, unit)
    val text = fitMessage(message, brand.font, safe.width, unit * LARGEST_TEXT_SIZE, unit * SMALLEST_TEXT_SIZE)
    val textTop = safe.maxY.toFloat() - text.height
    val ruleTop = textTop - unit * RULE_TEXT_GAP - unit * RULE_HEIGHT
    val textBox = Rectangle(safe.x.toInt(), textTop.toInt(), ceil(text.width).toInt(), ceil(text.height).toInt())

    val logoWidth = (unit * LOGO_WIDTH).roundToInt()
    val logo = scaleTo(brand.logo, logoWidth, (logoWidth * brand.logo.height.toFloat() / brand.logo.width).roundToInt())
    val logoBox = Rectangle(safe.x.toInt(), safe.y.toInt(), logo.width, logo.height)

    val image = BufferedImage(ratio.width, ratio.height, BufferedImage.TYPE_INT_RGB)
    val g = hintedGraphics(image)
    drawHero(g, hero, ratio)
    drawScrim(g, ratio, ruleTop, unit * FADE_LENGTH)
    g.color = brand.accentColor
    g.fill(Rectangle2D.Float(safe.x, ruleTop, unit * RULE_WIDTH, unit * RULE_HEIGHT))
    drawLines(g, text, brand.textColor, safe.x, textTop)
    g.drawImage(logo, logoBox.x, logoBox.y, null)
    g.dispose()
    return Composition(image, textBox, logoBox)
}

/** The canvas inset by the margin, and on PORTRAIT also clear of the strips the platforms cover. */
private fun safeArea(ratio: AspectRatio, unit: Float): Rectangle2D.Float {
    val margin = unit * MARGIN
    val (clearTop, clearBottom) = when (ratio) {
        AspectRatio.PORTRAIT -> ratio.height * PORTRAIT_TOP_CLEAR to ratio.height * PORTRAIT_BOTTOM_CLEAR
        AspectRatio.SQUARE, AspectRatio.LANDSCAPE -> 0f to 0f
    }
    return Rectangle2D.Float(
        margin,
        clearTop + margin,
        ratio.width - 2 * margin,
        ratio.height - clearTop - clearBottom - 2 * margin,
    )
}

private fun hintedGraphics(image: BufferedImage): Graphics2D {
    val g = image.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON)
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
    return g
}

private fun drawHero(g: Graphics2D, hero: BufferedImage, ratio: AspectRatio) {
    val scale = max(ratio.width.toDouble() / hero.width, ratio.height.toDouble() / hero.height)
    val width = (hero.width * scale).roundToInt()
    val height = (hero.height * scale).roundToInt()
    val x = ((ratio.width - width) / 2.0).roundToInt()
    val y = ((ratio.height - height) / 2.0).roundToInt()
    g.drawImage(hero, x, y, width, height, null)
}

/** Black at 60 percent opacity from [top] to the bottom of the canvas, fading to transparent over [fade] pixels above it. */
private fun drawScrim(g: Graphics2D, ratio: AspectRatio, top: Float, fade: Float) {
    // One fill: past its end point the gradient stays solid, so a single rectangle leaves no seam at [top].
    g.paint = GradientPaint(0f, top - fade, Color(0, 0, 0, 0), 0f, top, Color(0, 0, 0, SCRIM_ALPHA))
    g.fill(Rectangle2D.Float(0f, top - fade, ratio.width.toFloat(), ratio.height - top + fade))
}

private fun drawLines(g: Graphics2D, text: FittedMessage, color: Color, x: Float, top: Float) {
    g.color = color
    var y = top
    for (line in text.lines) {
        y += line.ascent
        line.draw(g, x, y)
        y += line.descent + line.leading
    }
}
