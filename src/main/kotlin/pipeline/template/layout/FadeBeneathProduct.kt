package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.template.ClassLayout
import io.github.clacy44.creative.pipeline.template.ShapeSpec

/** The slot prefix of a plan's panels, the scrim among them. */
private const val PANEL_SLOT = "panel-"

/** How far, in pixels, a picture's edge may lie inside the artboard's and still cover it. */
private const val EDGE_SLACK = 0.5

/** True for the shape of a fade a plan draws: a panel whose fill is a gradient. */
internal fun ShapeSpec.isFadePanel(): Boolean = slot.startsWith(PANEL_SLOT) && fill?.gradient != null

/**
 * True for a fade a build draws between the Backdrop and the Product of a full photograph ([fadesBeneathProduct]): a panel whose fill is a gradient. No other layer
 * lies between the two with such a fill, so the picture rules read the fade by this when they judge it as if it lay over the product.
 */
internal fun Layer.Shape.isFadePanel(): Boolean = slot.orEmpty().startsWith(PANEL_SLOT) && fill is Fill.Linear

/** True when [this] picture lies over the whole artboard of [width] by [height]. */
private fun Layer.Image.coversArtboard(width: Double, height: Double): Boolean =
    x <= EDGE_SLACK && y <= EDGE_SLACK && x + this.width >= width - EDGE_SLACK && y + this.height >= height - EDGE_SLACK

/**
 * The fades, among [aboveHero], that [LayoutBuilder.build] draws under a cut-out product and not over it: the layout's picture is a Backdrop and a Product
 * and lies over the whole artboard, so the words stand on a scrim over the photograph and the product stands over the scrim, never tinted by it
 * (the layers are then the backdrop, the scrim, the product and the words). Empty for every other layout: a split layout's soft edges and panels keep the
 * order they were drawn in, and so does a single photograph's scrim, which is over the product that is in the photograph.
 */
internal fun LayoutBuilder.fadesBeneathProduct(layout: ClassLayout, aboveHero: List<ShapeSpec>): List<ShapeSpec> {
    val backdrop = layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "backdrop" } ?: return emptyList()
    val hasProduct = layers.any { it is Layer.Image && it.slot == "product" }

    return if (layout.hero != null && hasProduct && backdrop.coversArtboard(frame.width, frame.height)) aboveHero.filter { it.isFadePanel() } else emptyList()
}
