package io.github.clacy44.creative.pipeline.template.plan.richness

import io.github.clacy44.creative.pipeline.document.CreativeDocument
import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.boxOf
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.maskOutline
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.outlineOf
import io.github.clacy44.creative.pipeline.template.plan.rules.MIN_COVER_OPACITY
import java.awt.geom.Area as ShapeArea
import java.awt.geom.Rectangle2D

/** The slot of the product's own cut-out, whose outline is not known and which therefore hides nothing. */
private const val PRODUCT_SLOT = "product"

/**
 * A layer that hides what is drawn under it: its [layer], its place [index] in the draw order and the [area] it covers,
 * which is its outline (the picture's mask for an image, its box when it has none).
 */
internal class Hider(
    val index: Int,
    val layer: Layer,
    val area: ShapeArea
)

/**
 * The layers of [document] that hide what is drawn before them: an image, the product's cut-out apart, and a shape with a fill that is not a line, each opaque to at least
 * [MIN_COVER_OPACITY] percent. A gradient is taken at its most see-through stop, so a fade hides nothing here.
 */
internal fun hidersOf(document: CreativeDocument): List<Hider> = document.layers.mapIndexedNotNull { index, layer ->
    val area = when {
        !layer.visible || layer.opacity < MIN_COVER_OPACITY / 100.0 -> null
        layer is Layer.Image && layer.slot != PRODUCT_SLOT -> imageArea(layer)
        layer is Layer.Shape && isOpaqueFill(layer) -> ShapeArea(outlineOf(layer))
        else -> null
    }

    area?.let { Hider(index, layer, it) }
}

private fun imageArea(image: Layer.Image): ShapeArea {
    val box = boxOf(image)

    return ShapeArea(maskOutline(image) ?: Rectangle2D.Double(box.x, box.y, box.width, box.height))
}

/** Whether [shape] is filled with a color that is itself opaque enough, in every stop of a gradient, to hide. */
private fun isOpaqueFill(shape: Layer.Shape): Boolean = when (val fill = shape.fill) {
    is Fill.Solid -> true
    is Fill.Linear -> fill.stops.all { shape.opacity * it.opacity >= MIN_COVER_OPACITY / 100.0 }
    null -> false
}

/**
 * The part of [outline], at the place [index] of the draw order, that no layer of [hiders] drawn after it covers.
 * [own] are the layers of the same device, which do not hide one another.
 */
internal fun seenPart(outline: ShapeArea, index: Int, own: List<Layer>, hiders: List<Hider>): ShapeArea {
    val seen = ShapeArea(outline)

    hiders.filter { it.index > index && own.none { layer -> layer === it.layer } }.forEach { seen.subtract(it.area) }

    return seen
}
