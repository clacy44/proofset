package io.github.clacy44.creative.pipeline.render

import io.github.clacy44.creative.pipeline.document.BadgeLayer
import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.CtaLayer
import io.github.clacy44.creative.pipeline.document.GroupLayer
import io.github.clacy44.creative.pipeline.document.ImageLayer
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.LogoLayer
import io.github.clacy44.creative.pipeline.document.ShapeLayer
import io.github.clacy44.creative.pipeline.document.TextLayer
import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.render.draw.ctaHugSize
import io.github.clacy44.creative.pipeline.render.draw.planBadge
import io.github.clacy44.creative.pipeline.render.draw.planCta
import io.github.clacy44.creative.pipeline.render.draw.planImage
import io.github.clacy44.creative.pipeline.render.draw.planLogo
import io.github.clacy44.creative.pipeline.render.draw.planShape
import io.github.clacy44.creative.pipeline.render.draw.planText
import io.github.clacy44.creative.pipeline.render.text.FontRegistry
import java.awt.Graphics2D
import java.awt.image.BufferedImage
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

class RenderContext(
    val tokens: BrandTokens,
    val fonts: FontRegistry,
    val images: ImageSource,
    val locale: Locale
)

/**
 * Draws the document at [scale]; the image is TYPE_INT_ARGB and round(w * scale) by round(h * scale). [hide] names
 * layers left out (the background pass of the contrast check hides every text, CTA and badge layer). Layers draw in
 * list order, rotated about their box center, at their opacity times their group's; the metrics cover every layer that
 * is not in [hide], visible or not.
 */
fun renderDocument(
    document: CreativeDocument,
    renderContext: RenderContext,
    scale: Double = 1.0,
    hide: Set<String> = emptySet()
): RenderedDocument {
    val artboard = document.artboard
    val image = BufferedImage(
        max(1, (artboard.width * scale).roundToInt()),
        max(1, (artboard.height * scale).roundToInt()),
        BufferedImage.TYPE_INT_ARGB
    )
    val g = createGraphics(image)
    artboard.background?.let {
        g.color = resolveColor(it, renderContext.tokens)
        g.fillRect(0, 0, image.width, image.height)
    }
    g.scale(scale, scale)
    val groups = document.layers.filterIsInstance<GroupLayer>().associateBy { it.id }
    val metrics = LinkedHashMap<String, LayerMetrics>()
    for (layer in document.layers) {
        if (layer.id in hide) continue
        val plan = planLayer(layer, renderContext)
        metrics[layer.id] = plan.metrics
        if (layer is GroupLayer) continue
        val group = layer.groupId?.let { groups[it] }
        if (!layer.visible || group?.visible == false || group?.id in hide) continue
        val opacity = layer.opacity * (group?.opacity ?: 1.0)
        if (opacity <= 0.0) continue
        val layerGraphics = g.create() as Graphics2D
        if (layer.rotation != 0.0) layerGraphics.rotate(
            Math.toRadians(layer.rotation),
            layer.x + layer.width / 2,
            layer.y + layer.height / 2
        )
        if (opacity >= 1.0 && plan.shadow == null) {
            plan.paint(layerGraphics, scale)
        } else {
            // Opacity applies to the layer as a whole (fill, stroke and text together), so it is drawn alone first.
            val sprite = plan.metrics.sprite
            blit(layerGraphics, spriteImage(plan, scale), sprite.x, sprite.y, scale, opacity)
        }
        layerGraphics.dispose()
    }
    g.dispose()
    return RenderedDocument(image, metrics)
}

class RenderedDocument(
    val image: BufferedImage,
    val metrics: Map<String, LayerMetrics>
)

/**
 * One layer alone, for the editor's sprites; null for a GroupLayer. See [LayerMetrics.sprite] for what the image
 * covers.
 */
fun renderLayer(layer: Layer, renderContext: RenderContext, scale: Double): LayerSprite? {
    if (layer is GroupLayer) return null
    val plan = planLayer(layer, renderContext)
    return LayerSprite(spriteImage(plan, scale), plan.metrics)
}

class LayerSprite(
    val image: BufferedImage,
    val metrics: LayerMetrics
)

/** Layout and measurement without pixels; used for text layout and CTA hugging (see [ctaHugSize]). */
fun measureLayer(layer: Layer, renderContext: RenderContext): LayerMetrics = planLayer(layer, renderContext).metrics

internal fun planLayer(layer: Layer, renderContext: RenderContext): LayerPlan = when (layer) {
    is TextLayer -> planText(layer, renderContext)
    is ShapeLayer -> planShape(layer, renderContext)
    is ImageLayer -> planImage(layer, renderContext)
    is LogoLayer -> planLogo(layer, renderContext)
    is CtaLayer -> planCta(layer, renderContext)
    is BadgeLayer -> planBadge(layer, renderContext)
    is GroupLayer -> LayerPlan(metricsFor(layer, layerBox(layer), null), null) { _, _ -> }
}
