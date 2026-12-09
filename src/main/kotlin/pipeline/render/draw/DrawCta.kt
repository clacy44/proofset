package io.github.clacy44.creative.pipeline.render.draw

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.CtaIcon
import io.github.clacy44.creative.pipeline.render.LayerPlan
import io.github.clacy44.creative.pipeline.render.RenderContext
import io.github.clacy44.creative.pipeline.render.TextMetrics
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.grow
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.render.metricsFor
import io.github.clacy44.creative.pipeline.render.shadowSpec
import io.github.clacy44.creative.pipeline.render.text.applyTransform
import io.github.clacy44.creative.pipeline.render.text.styledFont
import io.github.clacy44.creative.pipeline.render.text.textRenderContext
import java.awt.BasicStroke
import java.awt.Font
import java.awt.Graphics2D
import java.awt.Shape
import java.awt.font.TextLayout
import java.awt.geom.Path2D
import java.awt.geom.RoundRectangle2D
import kotlin.math.max
import kotlin.math.min

private const val ICON_WIDTH = 0.6 // em
private const val ICON_GAP = 0.4 // em
private const val HUG_LINE = 1.2 // the hug height is 1.2 x font size + 2 x paddingY
private const val SHRINK_FLOOR = 0.6

/** One line of text at `size`: its layout and its width without the trailing tracking. */
internal class OneLine(
    val layout: TextLayout,
    val width: Double
)

internal fun oneLine(text: String, font: Font, size: Double, letterSpacing: Double): OneLine {
    val layout = TextLayout(text.ifEmpty { " " }, styledFont(font, size, letterSpacing), textRenderContext)
    return OneLine(layout, (layout.visibleAdvance - letterSpacing * size).coerceAtLeast(0.0))
}

/**
 * Height of a capital H at [size]: labels are centered on it, which looks centered whatever the font's ascent and
 * descent.
 */
internal fun capHeight(font: Font, size: Double): Double =
    styledFont(font, size).createGlyphVector(textRenderContext, "H").visualBounds.height

private fun iconSlot(icon: CtaIcon, size: Double) = if (icon == CtaIcon.NONE) 0.0 else (ICON_GAP + ICON_WIDTH) * size

/** Label plus icon at [size]: what the button's content needs between its paddings. */
private fun contentWidth(label: String, font: Font, layer: Layer.Cta, size: Double): Double {
    val line = oneLine(
        text = label,
        font = font,
        size = size,
        letterSpacing = layer.letterSpacing
    )

    return line.width + iconSlot(layer.icon, size)
}

/** The [width] and [height], in px, a hugging button wants. */
data class HugSize(
    val width: Double,
    val height: Double
)

/**
 * The size a hugging button wants: label, icon and horizontal padding wide; 1.2 x font size plus vertical padding tall.
 * A HugSize of width and height in px.
 */
fun ctaHugSize(layer: Layer.Cta, renderContext: RenderContext): HugSize {
    val font = renderContext.fonts.resolve(layer.font, renderContext.tokens).font
    val label = applyTransform(layer.text, layer.transform, renderContext.locale)
    val labelWidth = contentWidth(
        label = label,
        font = font,
        layer = layer,
        size = layer.fontSize
    )
    val width = labelWidth + 2 * layer.paddingX
    val height = HUG_LINE * layer.fontSize + 2 * layer.paddingY

    return HugSize(width, height)
}

internal fun planCta(layer: Layer.Cta, renderContext: RenderContext): LayerPlan {
    val box = layerBox(layer)
    val resolved = renderContext.fonts.resolve(layer.font, renderContext.tokens)
    val font = resolved.font
    val label = applyTransform(layer.text, layer.transform, renderContext.locale)

    // A fixed box shrinks the label, down to 0.6 of the size, until label and icon fit between the paddings.
    var size = layer.fontSize
    val room = box.width - 2 * layer.paddingX

    if (!layer.hug)
        repeat(3) {
            val needed = contentWidth(
                label = label,
                font = font,
                layer = layer,
                size = size
            )
            val shrinkable = needed > room && size > layer.fontSize * SHRINK_FLOOR

            if (shrinkable)
                size = max(layer.fontSize * SHRINK_FLOOR, size * room / needed)
        }

    val line = oneLine(
        text = label,
        font = font,
        size = size,
        letterSpacing = layer.letterSpacing
    )
    val content = line.width + iconSlot(layer.icon, size)
    val cap = capHeight(font, size)
    val baseline = box.y + box.height / 2 + cap / 2
    val left = box.x + (box.width - content) / 2
    val arc = 2 * min(layer.cornerRadius, min(box.width, box.height) / 2)
    val pill: Shape = RoundRectangle2D.Double(box.x, box.y, box.width, box.height, arc, arc)

    val shadow = shadowSpec(layer.shadow, renderContext)
    val fill = layer.fill?.let { paintOf(it, box, renderContext) }
    val textColor = resolveColor(layer.textColor, renderContext.tokens)
    val textMetrics = TextMetrics(
        fontSize = size,
        lines = 1,
        contentHeight = HUG_LINE * size,
        baselines = listOf(baseline),
        lineWidths = listOf(content),
        overflow = content > room + 0.5 || cap > box.height,
        missingGlyphs = font.canDisplayUpTo(label) != -1,
        fontFallback = resolved.fallback
    )
    val metrics = metricsFor(
        layer = layer,
        bounds = box.grow(strokeReach(layer.stroke)),
        shadow = shadow,
        text = textMetrics
    )

    return LayerPlan(metrics, shadow) { g, _ ->
        if (fill != null) {
            g.paint = fill
            g.fill(pill)
        }

        layer.stroke?.let {
            drawStroke(
                g = g,
                path = pill,
                stroke = it,
                renderContext = renderContext
            )
        }
        g.color = textColor
        line.layout.draw(g, left.toFloat(), baseline.toFloat())
        drawIcon(
            g = g,
            icon = layer.icon,
            x = left + line.width + ICON_GAP * size,
            cy = baseline - cap / 2,
            size = size
        )
    }
}

/** The vector glyph after the label: an arrow or a chevron, 0.6 em wide, centered on [cy]. */
private fun drawIcon(g: Graphics2D, icon: CtaIcon, x: Double, cy: Double, size: Double) {
    if (icon == CtaIcon.NONE)
        return

    val width = ICON_WIDTH * size
    g.stroke = BasicStroke(max(1.0, 0.1 * size).toFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND)
    val path = Path2D.Double()

    when (icon) {
        CtaIcon.ARROW -> {
            path.moveTo(x, cy)
            path.lineTo(x + width, cy)
            path.moveTo(x + width - 0.24 * size, cy - 0.2 * size)
            path.lineTo(x + width, cy)
            path.lineTo(x + width - 0.24 * size, cy + 0.2 * size)
        }
        CtaIcon.CHEVRON -> {
            val mid = x + width / 2
            path.moveTo(mid - 0.11 * size, cy - 0.22 * size)
            path.lineTo(mid + 0.11 * size, cy)
            path.lineTo(mid - 0.11 * size, cy + 0.22 * size)
        }
    }

    g.draw(path)
}
