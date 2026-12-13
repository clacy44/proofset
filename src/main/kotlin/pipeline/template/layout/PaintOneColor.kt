package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.document.PICTURE_WINDOW_SLOTS
import io.github.clacy44.creative.pipeline.document.style.Fill
import io.github.clacy44.creative.pipeline.render.color.resolveColor
import io.github.clacy44.creative.pipeline.template.plan.proof.ground.mix
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.maskOutline
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.outlineOf
import java.awt.Color
import java.awt.geom.Area
import java.util.Locale

/** The slot of a part of a seam's paint: a stroke of a swath or a dot of a fan, "rider-N-swath-k" or "rider-N-dots-k". */
private val paintPart = Regex("rider-\\d+-(swath|dots)-\\d+")

/** The opacity from which a layer is taken for solid: what the rounding of a share of 255 leaves out. */
private const val SOLID = 0.999

/**
 * Paint is one color wherever it lies. A part of a swath or of a fan of dots that is set in a tint (a color at an opacity under 100 percent: the accent at a
 * quarter of its strength, where the law found no other role that reaches the floor) and that lies wholly or partly on the photograph is drawn instead in the
 * one opaque color its tint shows on the ground the law judged it against, the tint composited over the ground's color ([mix], the arithmetic the contrast
 * check uses). It is then the same paint on the ground and on the photograph: on the ground it looks as it did, and on the photograph it is not a film
 * the picture shows through. A part that lies wholly on the ground, or that is solid already, is not touched; nor is its place, so what keeps paint clear of the
 * words, the logo, the badge and the product is unchanged. A layer lies on the photograph where its outline meets the part of a picture window that no opaque
 * shape between the picture and the layer covers. Runs after the parts are final.
 */
internal fun LayoutBuilder.paintOneColor() {
    if (!options.paintOneColor)
        return

    val ground = layers.firstOrNull { it is Layer.Shape && it.slot == "background" } as? Layer.Shape ?: return
    val base = (ground.fill as? Fill.Solid)?.color?.let { resolveColor(it, tokens) } ?: return

    layers.forEachIndexed { index, layer ->
        if (layer !is Layer.Shape || !layer.visible || !paintPart.matches(layer.slot.orEmpty()))
            return@forEachIndexed

        val fill = layer.fill as? Fill.Solid ?: return@forEachIndexed
        val paint = resolveColor(fill.color, tokens)
        val shown = layer.opacity * paint.alpha / 255.0

        if (shown >= SOLID || !liesOnPhotograph(index, layer))
            return@forEachIndexed

        layers[index] = layer.copy(fill = Fill.Solid(hex(mix(paint, shown, base))), opacity = 1.0)
    }
}

/** Whether [stroke], the layer at [index], shares any area with a picture window drawn before it that no opaque shape between the two covers. */
private fun LayoutBuilder.liesOnPhotograph(index: Int, stroke: Layer.Shape): Boolean {
    val own = Area(outlineOf(stroke))

    for (below in 0 until index) {
        val picture = layers[below] as? Layer.Image ?: continue

        if (!picture.visible || picture.slot !in PICTURE_WINDOW_SLOTS)
            continue

        val bare = Area(maskOutline(picture) ?: outlineOf(picture))

        for (between in below + 1 until index)
            if (coversPicture(layers[between]))
                bare.subtract(Area(outlineOf(layers[between])))

        bare.intersect(own)

        if (!bare.isEmpty)
            return true
    }

    return false
}

/** Whether [layer] is a shape of one solid color at full opacity, which hides whatever lies under it. */
private fun LayoutBuilder.coversPicture(layer: Layer): Boolean {
    if (layer !is Layer.Shape || !layer.visible || layer.opacity < SOLID || layer.slot.orEmpty().startsWith("rider-"))
        return false

    val fill = layer.fill as? Fill.Solid ?: return false

    return resolveColor(fill.color, tokens).alpha == 255
}

/** [color] as a six-digit hex reference. */
private fun hex(color: Color): String = String.format(Locale.ROOT, "#%02X%02X%02X", color.red, color.green, color.blue)
