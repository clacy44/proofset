package io.github.clacy44.creative.pipeline.template.plan.proof.ground

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.objectOf
import java.awt.geom.Area

/** The slot prefix of the bands of a wash. */
private const val WASH_SLOT = "wash-"

/** What a wash is called in a sentence: "the wash". */
private const val WASH_NAME = "wash"

/** This layer as a band of a wash that paints: a visible shape of a "wash-" slot with a fill, an opacity and no stroke; otherwise null. */
private fun Layer.washBand(): Layer.Shape? = (this as? Layer.Shape)?.takeIf {
    it.visible && it.opacity > 0.0 && it.fill != null && it.stroke == null && it.slot.orEmpty().startsWith(WASH_SLOT)
}

/** Whether [layer] is a band written like [first]: the same fill and the same opacity, so that the two are one paint. */
private fun alike(first: Layer, layer: Layer): Boolean {
    val one = first.washBand() ?: return false
    val other = layer.washBand() ?: return false

    return one.fill == other.fill && one.opacity == other.opacity
}

/**
 * What the wash paints at the layer [index] of [layers]: null for a layer that is not a band of a wash, so that it paints what any
 * layer does ([coatOf]); the bands of one wash, which are written one after the other with the same fill and the same opacity, as one
 * coat held at the first of them (the others paint nothing), whose outline is the union of theirs and which is called "the wash".
 * The bands never overlap: each is cut to its own width, the second starts WASH_GAP of the short side past the first, and the long edges
 * of a band wander WASH_RAGGED of its width at the most (seam/WashBand.kt), so that no pixel is one band laid over the other, and the
 * ground a line of words lies on is the ground or one band. Counting the bands as separate coats would blend the second over the first
 * and report a color that no pixel of the drawn design has.
 */
internal fun washCoatsAt(layers: List<Layer>, index: Int, coatOf: (Layer) -> List<Coat>): List<Coat>? {
    val first = layers[index]

    if (first.washBand() == null)
        return null

    if (index > 0 && alike(layers[index - 1], first))
        return emptyList()

    val bands = layers.drop(index).takeWhile { alike(first, it) }
    val coats = bands.map { band -> coatOf(band).first() }
    val outline = Area()
    coats.forEach { outline.add(Area(it.outline)) }
    val one = coats.first()

    return listOf(
        Coat(
            name = objectOf(WASH_NAME),
            outline = outline,
            colors = one.colors,
            opacity = one.opacity,
            isLine = false,
            isPicture = false,
            isPhotograph = false
        )
    )
}
