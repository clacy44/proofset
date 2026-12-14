package io.github.clacy44.creative.pipeline.template

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.ImageSource
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.draw.shapePath
import io.github.clacy44.creative.pipeline.render.renderDocument
import io.github.clacy44.creative.pipeline.template.layout.BuildResult
import io.github.clacy44.creative.pipeline.template.layout.buildDocument
import java.awt.Color
import java.awt.geom.Area
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.test.assertIs

/** How far around the box that the bounds of two shapes share, in pixels, the measure reaches. */
private const val NEIGHBORHOOD_PX = 3.0

private val white = BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB).also { image ->
    image.createGraphics().apply {
        color = Color.WHITE
        fillRect(0, 0, 64, 64)
        dispose()
    }
}

/** The brand with its accent set to its primary color, as a new brand kit starts. */
internal fun accentAsPrimary(tokens: BrandTokens) = BrandTokens(
    colors = tokens.colors + ("accent" to tokens.colors.getValue("primary")),
    display = tokens.display,
    text = tokens.text,
    logos = tokens.logos,
    logoAspects = tokens.logoAspects,
    revision = tokens.revision,
    logoInks = tokens.logoInks
)

/**
 * How far, in color levels of the channel that is farthest off, [color] lies from the straight run of colors between [from] and
 * [to]: the colors a pixel on the two shapes may blend to.
 */
private fun distanceFromRun(color: Color, from: Color, to: Color): Double {
    val run = doubleArrayOf((to.red - from.red).toDouble(), (to.green - from.green).toDouble(), (to.blue - from.blue).toDouble())
    val offset = doubleArrayOf((color.red - from.red).toDouble(), (color.green - from.green).toDouble(), (color.blue - from.blue).toDouble())
    val length = run.sumOf { it * it }
    val along = if (length == 0.0) 0.0 else (run.indices.sumOf { run[it] * offset[it] } / length).coerceIn(0.0, 1.0)

    return run.indices.maxOf { abs(offset[it] - along * run[it]) }
}

private fun outline(layer: Layer.Shape) = shapePath(layer.shape, Box(layer.x, layer.y, layer.width, layer.height), layer.cornerRadius, layer.points)

/**
 * Draws the layers of [template] named [first] and [second] (slots of two shapes that meet on an edge) at [format] over
 * a white picture, with the ground and the picture's window and nothing else, and measures every pixel inside the two. Null
 * where the layout has no such pair of shapes.
 */
internal fun seamLeak(template: Template, format: Format, content: CreativeContent, tokens: BrandTokens, first: String, second: String): SeamLeak? {
    val built = assertIs<BuildResult.Built>(buildDocument(template, format, content, tokens, exampleFonts)).document
    val shapes = built.layers.filterIsInstance<Layer.Shape>()
    val one = shapes.firstOrNull { it.slot == first } ?: return null
    val other = shapes.firstOrNull { it.slot == second } ?: return null
    val kept = setOf("background", one.id, other.id) + built.layers.filter { it is Layer.Image && it.slot in setOf("hero", "backdrop") }.map { it.id }
    val picture = RenderContext(tokens, exampleFonts, ImageSource { white }, Locale.US)
    val image = renderDocument(built, picture, 1.0, built.layers.map { it.id }.filter { it !in kept }.toSet()).image
    val together = Area(outline(one)).apply { add(Area(outline(other))) }
    val oneColor = resolveColor((one.fill as Fill.Solid).color, tokens)
    val otherColor = resolveColor((other.fill as Fill.Solid).color, tokens)
    val shared = outline(one).bounds2D.createIntersection(outline(other).bounds2D)
    val reach = Rectangle2D.Double(shared.x, shared.y, maxOf(shared.width, 0.0), maxOf(shared.height, 0.0))
    var pixels = 0
    var worst = 0.0
    var lightest = 0

    for (y in floor(reach.minY - NEIGHBORHOOD_PX).toInt()..ceil(reach.maxY + NEIGHBORHOOD_PX).toInt())
        for (x in floor(reach.minX - NEIGHBORHOOD_PX).toInt()..ceil(reach.maxX + NEIGHBORHOOD_PX).toInt()) {
            if (x !in 0 until image.width || y !in 0 until image.height)
                continue

            val color = Color(image.getRGB(x, y))
            lightest = maxOf(lightest, color.green)

            if (!together.contains(x.toDouble(), y.toDouble(), 1.0, 1.0))
                continue

            pixels++
            worst = maxOf(worst, distanceFromRun(color, oneColor, otherColor))
        }

    return SeamLeak(pixels, worst, lightest)
}
