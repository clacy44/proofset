package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.template.plan.model.PictureFocus
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.HeroWindow
import io.github.clacy44.creative.pipeline.template.plan.proof.picture.LabeledFacts

/**
 * The crop a window gets from a [focus] word and a [zoom] percent: what the compiler writes into the hero of the
 * template (PlanCompiler.kt), as PlanFitTest checks.
 */
internal fun cropOf(focus: PictureFocus, zoom: Int): Crop = when (focus) {
    PictureFocus.CENTER -> Crop(focusX = 0.5, focusY = 0.5, zoom = zoom / 100.0)
    PictureFocus.TOP -> Crop(focusX = 0.5, focusY = 0.3, zoom = zoom / 100.0)
    PictureFocus.BOTTOM -> Crop(focusX = 0.5, focusY = 0.7, zoom = zoom / 100.0)
    PictureFocus.LEFT -> Crop(focusX = 0.3, focusY = 0.5, zoom = zoom / 100.0)
    PictureFocus.RIGHT -> Crop(focusX = 0.7, focusY = 0.5, zoom = zoom / 100.0)
}


/**
 * The crop the builder draws [this] window with when the pair is [focus] and [zoom]: the template's own crop for the
 * pair, which a layout with a seam moves clear of the seam's band when the picture's subject is known, and which is then
 * drawn closer on a located product that is small in it ([HeroWindow.drawnCrop], which is the builder's own function).
 */
internal fun HeroWindow.drawnAt(focus: PictureFocus, zoom: Int): Crop = drawnCrop(cropOf(focus, zoom))

/**
 * The crop the plan has for the pair [focus] and [zoom]: the template's own crop for it, moved clear of a seam, and not drawn closer ([HeroWindow.plannedCrop]). What chooses a plan value by the product's size reads this one.
 */
internal fun HeroWindow.plannedAt(focus: PictureFocus, zoom: Int): Crop = plannedCrop(cropOf(focus, zoom))

/** Whether [picture] is judged in [this] window: a window built for one picture ([HeroWindow.picture]) is its alone. */
internal fun HeroWindow.judges(picture: LabeledFacts): Boolean = this.picture == null || this.picture == picture.label
