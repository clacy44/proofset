package io.github.clacy44.creative.pipeline.template.plan.model

import io.github.clacy44.creative.pipeline.format.AspectClass
import kotlinx.serialization.Serializable

/**
 * The exact point of a photograph that a class's picture window is centered on, as fractions of the photograph's width and height (the image layer's own focus, 0 to 1): what the
 * studio's search for a full photograph's placement found (FullPlacement.kt), in place of the named focus.
 */
@Serializable
data class PictureAnchor(
    val x: Double,
    val y: Double
)

/**
 * The exact anchors of the classes whose full photograph the studio placed ([LayoutPlan.pictureAnchors]); a class with none draws its named focus as it always has. Every key may be
 * left out and none is ever written when absent, so a stored plan keeps its digest; a model's answer does not carry them (PlanForm.kt), and a plan with none is null, not empty.
 */
@Serializable
data class PictureAnchors(
    val skyscraper: PictureAnchor? = null,
    val tall: PictureAnchor? = null,
    val portrait: PictureAnchor? = null,
    val square: PictureAnchor? = null,
    val landscape: PictureAnchor? = null,
    val wide: PictureAnchor? = null,
    val strip: PictureAnchor? = null
) {

    operator fun get(shape: AspectClass): PictureAnchor? = when (shape) {
        AspectClass.SKYSCRAPER -> skyscraper
        AspectClass.TALL -> tall
        AspectClass.PORTRAIT -> portrait
        AspectClass.SQUARE -> square
        AspectClass.LANDSCAPE -> landscape
        AspectClass.WIDE -> wide
        AspectClass.STRIP -> strip
    }

    /** These anchors with the anchor of [shape] set to [anchor] (taken away when null); null when no class keeps one. */
    fun with(shape: AspectClass, anchor: PictureAnchor?): PictureAnchors? {
        val set = when (shape) {
            AspectClass.SKYSCRAPER -> copy(skyscraper = anchor)
            AspectClass.TALL -> copy(tall = anchor)
            AspectClass.PORTRAIT -> copy(portrait = anchor)
            AspectClass.SQUARE -> copy(square = anchor)
            AspectClass.LANDSCAPE -> copy(landscape = anchor)
            AspectClass.WIDE -> copy(wide = anchor)
            AspectClass.STRIP -> copy(strip = anchor)
        }

        return set.takeIf { it != PictureAnchors() }
    }
}
