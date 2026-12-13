package io.github.clacy44.creative.pipeline.template.layout

import io.github.clacy44.creative.pipeline.document.Layer
import io.github.clacy44.creative.pipeline.render.Box
import io.github.clacy44.creative.pipeline.render.layerBox
import io.github.clacy44.creative.pipeline.template.layout.seam.subjectBox

/**
 * The box of the product as the layout draws it now: the Product layer's when the creative has one, else the box where
 * the located subject of the single photograph is drawn (the content's hero subject, in the hero layer's own crop), else
 * null when nothing says where the product is.
 */
internal fun LayoutBuilder.productBox(): Box? {
    val product = layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "product" }

    if (product != null)
        return layerBox(product)

    val subject = content.heroSubject ?: return null
    val hero = layers.filterIsInstance<Layer.Image>().firstOrNull { it.slot == "hero" && it.visible } ?: return null

    return subjectBox(subject, layerBox(hero), hero.crop)
}
