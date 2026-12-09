package io.github.clacy44.creative.pipeline.render.draw

import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.blit
import io.github.clacy44.creative.pipeline.render.createGraphics
import java.awt.AlphaComposite
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.Shape
import java.awt.geom.AffineTransform
import java.awt.geom.Line2D
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import java.util.WeakHashMap
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

private const val HATCH_SPACING = 18.0
private val HATCH_BACKGROUND = Color(0xE6, 0xE6, 0xE6)
private val HATCH_LINE = Color(0xA8, 0xA8, 0xA8)

// Halved copies of big pictures, so a large photograph drawn small is averaged, not point-sampled. Weak keys: they go
// with the picture.
private val reductions = WeakHashMap<BufferedImage, MutableList<BufferedImage>>()

/**
 * [image] halved as many times as keeps the result at least [ratio] source pixels per device pixel (ratio under 2 gives
 * the image itself).
 */
private fun reducedFor(image: BufferedImage, ratio: Double): BufferedImage {
    val levels = if (ratio < 2.0) 0 else (ln(ratio) / ln(2.0)).toInt()

    if (levels == 0)
        return image

    synchronized(reductions) {
        val chain = reductions.getOrPut(image) { mutableListOf() }

        while (chain.size < levels) {
            val previous = chain.lastOrNull() ?: image

            if (previous.width <= 1 || previous.height <= 1)
                break

            chain += reduceTo(previous, (previous.width + 1) / 2, (previous.height + 1) / 2)
        }

        return chain.getOrNull(levels - 1) ?: chain.lastOrNull() ?: image
    }
}

internal fun reduceTo(image: BufferedImage, width: Int, height: Int): BufferedImage {
    var current = image

    // Halve at most by two per step; a bigger single step skips pixels.
    while (current.width / 2 > width || current.height / 2 > height)
        current = reduceStep(current, max(width, current.width / 2), max(height, current.height / 2))

    return reduceStep(current, width, height)
}

private fun reduceStep(image: BufferedImage, width: Int, height: Int): BufferedImage {
    val out = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    val g = out.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
    g.drawImage(image, 0, 0, width, height, null)
    g.dispose()

    return out
}

/**
 * Draws the part of [image] given by the source window (sx, sy, sw, sh) into the destination box [dest], at [scale]
 * device pixels per user pixel. A picture much bigger than the destination is averaged down first.
 */
internal fun drawPicture(
    g: Graphics2D,
    image: BufferedImage,
    sx: Double,
    sy: Double,
    sw: Double,
    sh: Double,
    dest: Box,
    scale: Double
) {
    val ratio = max(sw / (dest.width * scale), sh / (dest.height * scale))
    val source = reducedFor(image, ratio)
    val fx = image.width.toDouble() / source.width
    val fy = image.height.toDouble() / source.height

    val at = AffineTransform()
    at.translate(dest.x, dest.y)
    at.scale(dest.width / sw, dest.height / sh)
    at.translate(-sx, -sy)
    at.scale(fx, fy)
    g.drawImage(source, at, null)
}

/** The gray 45 degree hatch a missing picture draws, clipped to [box]. */
internal fun drawHatch(g: Graphics2D, box: Box) {
    val saved = g.clip
    val savedStroke = g.stroke

    g.clip(Rectangle2D.Double(box.x, box.y, box.width, box.height))
    g.color = HATCH_BACKGROUND
    g.fill(Rectangle2D.Double(box.x, box.y, box.width, box.height))

    g.color = HATCH_LINE
    g.stroke = BasicStroke(max(1.5f, (min(box.width, box.height) / 150).toFloat()))
    var offset = -box.height

    while (offset < box.width) {
        g.draw(Line2D.Double(box.x + offset, box.y + box.height, box.x + offset + box.height, box.y))
        offset += HATCH_SPACING
    }

    g.stroke = savedStroke
    g.clip = saved
}

/**
 * Draws [content] into an offscreen copy of [box] and cuts it with an antialiased [mask] using DstIn, never
 * Graphics2D.clip, which leaves jagged edges. The mask is drawn into its own image because DstIn on a shape fill leaves
 * pixels outside the shape untouched.
 */
internal fun drawThroughMask(g: Graphics2D, box: Box, mask: Shape, scale: Double, content: (Graphics2D) -> Unit) {
    val x0 = floor(box.x * scale - 1e-9).toInt()
    val y0 = floor(box.y * scale - 1e-9).toInt()
    val x1 = ceil((box.x + box.width) * scale + 1e-9).toInt()
    val y1 = ceil((box.y + box.height) * scale + 1e-9).toInt()
    val w = max(1, x1 - x0)
    val h = max(1, y1 - y0)
    val layer = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    val lg = createGraphics(layer)
    lg.scale(scale, scale)
    lg.translate(-x0 / scale, -y0 / scale)
    content(lg)
    lg.dispose()

    val coverage = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    val mg = createGraphics(coverage)
    mg.scale(scale, scale)
    mg.translate(-x0 / scale, -y0 / scale)
    mg.color = Color.WHITE
    mg.fill(mask)
    mg.dispose()

    val cut = createGraphics(layer)
    cut.composite = AlphaComposite.DstIn
    cut.drawImage(coverage, 0, 0, null)
    cut.dispose()

    blit(
        g = g,
        image = layer,
        originX = x0 / scale,
        originY = y0 / scale,
        scale = scale
    )
}

