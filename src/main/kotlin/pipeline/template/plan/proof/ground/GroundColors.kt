package io.github.clacy44.creative.pipeline.template.plan.proof.ground

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.document.style.ToneMode
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.contrastRatio
import io.github.clacy44.creative.pipeline.render.color.relativeLuminance
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.boxOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.lineOutline
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.maskOutline
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.nameOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.objectOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.opacityAt
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.outlineOf
import io.github.clacy44.creative.pipeline.template.plan.rules.tintExtremes
import java.awt.Color
import java.awt.Shape
import java.awt.geom.Point2D
import java.awt.geom.Rectangle2D
import kotlin.math.roundToInt

/** The most colors a ground keeps; past it they are thinned evenly by luminance, which keeps both extremes. */
private const val MAX_GROUND_COLORS = 64

/** What the background is called in a sentence. */
internal const val GROUND_NAME = "the ground"

/** What a picture is called in a sentence. */
private const val PICTURE_NAME = "the picture"

/** One color the ground under a line of words can have, and the name of the layer that put it there. */
internal class GroundColor(
    val color: Color,
    val layer: String
)

/**
 * A layer that lies under part of a line of words and not all of it, and how far it sets the ground apart from itself:
 * [ratio] is the contrast ratio between the ground and the same ground with the layer over it (1 for no difference).
 */
internal class GroundStep(
    val layer: String,
    val ratio: Double
)

/**
 * What lies under one box: every color the ground can have there, and the steps in it that shapes and lines make.
 * [photograph] is true when a photograph whose pixels are not known (one that is not tinted) shows through under the box:
 * geometry cannot certify pixels it has not seen, so the colors then say nothing about the photograph.
 */
internal class GroundUnder(
    val colors: List<GroundColor>,
    val steps: List<GroundStep>,
    val photograph: Boolean
)

/**
 * What one layer paints: its outline, the colors it can show, and how opaque it is over a box. A picture paints black and
 * white, or the extremes of its tint, because the photograph is not known (the proof never draws it); a line paints its
 * stroke and never covers what it lies on.
 */
internal class Coat(
    val name: String,
    val outline: Shape,
    val colors: List<Color>,
    val opacity: (Box) -> ClosedFloatingPointRange<Double>,
    val isLine: Boolean,
    val isPicture: Boolean,
    val isPhotograph: Boolean
)

/**
 * The colors that can lie under a box of [document], worked out from the geometry of its layers (no pixel is drawn):
 * the worst-case ground of a line of words. The layers are walked in drawing order; one whose outline meets the box
 * adds its colors blended over each color the ground had, and one whose outline holds the whole box (a line never does)
 * replaces the ground by those blends. A tinted picture counts as the extremes of its tint (PlanTint.kt), which are
 * colors the plan states. A picture that is not tinted is a photograph whose pixels are not known: it is counted as black
 * and white, and [GroundUnder.photograph] says that it shows through, so that the verdict is left to the rules that
 * already govern words on a photograph. Colors compose in sRGB per channel, rounded to whole numbers, as PlanTint does.
 * Only shapes, lines and pictures count: words, buttons, badges and logos are kept off the words by the overlap rules.
 * A document with no background color has no ground until a layer covers the box: the first layer is then taken as
 * opaque.
 */
internal class GroundColors(
    private val document: CreativeDocument,
    private val tokens: BrandTokens
) {

    private val coats: List<Lazy<List<Coat>>> = document.layers.mapIndexed { index, layer ->
        lazy { washCoatsAt(document.layers, index) { coatsOf(it, tokens) } ?: coatsOf(layer, tokens) }
    }

    /**
     * Whether a photograph whose pixels are not known shows through under [box] among the layers drawn before the one at [layerIndex]: the same answer as [under]'s
     * [GroundUnder.photograph], worked out without building any color.
     */
    fun showsPhotograph(layerIndex: Int, box: Box): Boolean {
        val rect = Rectangle2D.Double(box.x, box.y, box.width, box.height)
        var photograph = false

        for (index in 0 until layerIndex) {
            for (coat in coats[index].value) {
                if (!coat.outline.intersects(rect))
                    continue

                if (coat.isPhotograph)
                    photograph = true

                if (!coat.isLine && coat.outline.contains(rect) && coat.opacity(box).start >= 1.0)
                    photograph = coat.isPhotograph
            }
        }

        return photograph
    }

    /**
     * What lies under [box] among the layers drawn before the one at [layerIndex]. The colors are empty when the
     * document has no background and no layer covers the box, so that there is no ground to judge. The model has one limit: the
     * shapes that partly cover a line are laid over one another whether or not they meet, so a color it reports can be one no pixel
     * has; the bands of a wash, which never overlap, are the one exception, counted as a single shape ([washCoatsAt]).
     */
    fun under(layerIndex: Int, box: Box): GroundUnder {
        val rect = Rectangle2D.Double(box.x, box.y, box.width, box.height)
        var colors = listOfNotNull(
            document.artboard.background?.let { GroundColor(opaque(resolveColor(it, tokens)), GROUND_NAME) }
        )
        var steps = emptyList<GroundStep>()
        var photograph = false

        for (index in 0 until layerIndex) {
            for (coat in coats[index].value) {
                if (!coat.outline.intersects(rect))
                    continue

                val opacity = coat.opacity(box)
                val same = opacity.start.compareTo(opacity.endInclusive) == 0
                val reach = if (same) listOf(opacity.start) else listOf(opacity.start, opacity.endInclusive)

                val blended = if (colors.isEmpty()) {
                    coat.colors.map { GroundColor(it, coat.name) }
                } else {
                    colors.flatMap { under ->
                        coat.colors.flatMap { color ->
                            reach.map { alpha -> GroundColor(mix(color, alpha, under.color), coat.name) }
                        }
                    }
                }

                if (coat.isPhotograph)
                    photograph = true

                if (!coat.isLine && coat.outline.contains(rect)) {
                    colors = thinned(blended.distinctBy { it.color.rgb })

                    if (opacity.start >= 1.0) {
                        steps = emptyList()
                        photograph = coat.isPhotograph
                    }
                } else {
                    if (!coat.isPicture)
                        steps = steps + GroundStep(coat.name, stepOf(colors, coat, reach))

                    colors = thinned((colors + blended).distinctBy { it.color.rgb })
                }
            }
        }

        return GroundUnder(colors, steps, photograph)
    }
}

/**
 * The steepest step a partly covering coat makes: the contrast ratio between a color of the ground and the same color
 * with the coat over it, at the least and the most opaque the coat is; 1 when there is no ground yet.
 */
private fun stepOf(colors: List<GroundColor>, coat: Coat, reach: List<Double>): Double =
    colors.maxOfOrNull { under ->
        coat.colors.maxOf { color -> reach.maxOf { alpha -> contrastRatio(under.color, mix(color, alpha, under.color)) } }
    } ?: 1.0

/** [color] laid over [under] at [alpha] (0 to 1), channel by channel, rounded to whole numbers. */
internal fun mix(color: Color, alpha: Double, under: Color): Color {
    fun channel(top: Int, bottom: Int) = (alpha * top + (1 - alpha) * bottom).roundToInt().coerceIn(0, 255)

    return Color(channel(color.red, under.red), channel(color.green, under.green), channel(color.blue, under.blue))
}

/** [color] without its alpha, which the coat's opacity carries. */
private fun opaque(color: Color): Color = Color(color.red, color.green, color.blue)

/** [colors] as they are, or at most [MAX_GROUND_COLORS] of them spread evenly by luminance, the two extremes among them. */
private fun thinned(colors: List<GroundColor>): List<GroundColor> {
    if (colors.size <= MAX_GROUND_COLORS)
        return colors

    val byLuminance = colors.sortedBy { relativeLuminance(it.color) }

    return List(MAX_GROUND_COLORS) { byLuminance[it * (byLuminance.size - 1) / (MAX_GROUND_COLORS - 1)] }
}

/** What [layer] paints: nothing for a layer that is hidden or is not a shape, a line or a picture. */
private fun coatsOf(layer: Layer, tokens: BrandTokens): List<Coat> {
    if (!layer.visible || layer.opacity <= 0.0)
        return emptyList()

    return when (layer) {
        is Layer.Image -> listOf(pictureCoat(layer, tokens))
        is Layer.Shape -> listOfNotNull(fillCoat(layer, tokens), strokeCoat(layer, tokens))
        else -> emptyList()
    }
}

private fun pictureCoat(layer: Layer.Image, tokens: BrandTokens): Coat {
    val tint = layer.tone.tint?.takeIf { layer.tone.mode == ToneMode.TINTED }
    val extremes = tint?.let { tintExtremes(resolveColor(it, tokens), layer.tone.amount.coerceIn(0, 100)) }
    val shown = layer.opacity..layer.opacity

    return Coat(
        name = PICTURE_NAME,
        outline = maskOutline(layer) ?: outlineOf(layer),
        colors = extremes?.let { listOf(it.overBlack, it.overWhite) } ?: listOf(Color.BLACK, Color.WHITE),
        opacity = { shown },
        isLine = false,
        isPicture = true,
        isPhotograph = extremes == null
    )
}

private fun fillCoat(layer: Layer.Shape, tokens: BrandTokens): Coat? {
    val fill = layer.fill ?: return null

    val colors = when (fill) {
        is Fill.Solid -> listOf(resolveColor(fill.color, tokens))
        is Fill.Linear -> fill.stops.map { resolveColor(it.color, tokens) }
    }

    val own = boxOf(layer)

    return Coat(
        name = shapeName(layer),
        outline = outlineOf(layer),
        colors = colors.map { opaque(it) },
        opacity = { box -> fillOpacity(layer, fill, own, box, colors.first().alpha / 255.0) },
        isLine = false,
        isPicture = false,
        isPhotograph = false
    )
}

private fun strokeCoat(layer: Layer.Shape, tokens: BrandTokens): Coat? {
    val stroke = layer.stroke?.takeIf { it.width > 0.0 } ?: return null
    val color = resolveColor(stroke.color, tokens)

    if (color.alpha == 0)
        return null

    val shown = layer.opacity * color.alpha / 255.0

    return Coat(
        name = shapeName(layer),
        outline = lineOutline(layer),
        colors = listOf(opaque(color)),
        opacity = { shown..shown },
        isLine = true,
        isPicture = false,
        isPhotograph = false
    )
}

/**
 * How opaque a fill of [layer] is over [box], least to most: its opacity times the opacity of the fill, which for a
 * gradient is read at the four corners of [box]. [solid] is the alpha of a flat color.
 */
private fun fillOpacity(layer: Layer.Shape, fill: Fill, own: Box, box: Box, solid: Double): ClosedFloatingPointRange<Double> {
    if (fill is Fill.Solid)
        return (layer.opacity * solid)..(layer.opacity * solid)

    val corners = listOf(
        Point2D.Double(box.x, box.y),
        Point2D.Double(box.x + box.width, box.y),
        Point2D.Double(box.x, box.y + box.height),
        Point2D.Double(box.x + box.width, box.y + box.height)
    )
    val shown = corners.map { layer.opacity * opacityAt(fill, own, it) }

    return shown.min()..shown.max()
}

/** What a shape is called in a sentence: "the ground" for the background, otherwise the name the picture rules use. */
private fun shapeName(layer: Layer.Shape): String =
    if (layer.slot == "background") GROUND_NAME else objectOf(nameOf(layer))
