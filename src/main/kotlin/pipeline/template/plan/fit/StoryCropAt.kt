package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.document.style.Crop
import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.format.Format
import io.github.clacy44.creative.pipeline.template.plan.AcceptedPlan
import io.github.clacy44.creative.pipeline.template.plan.model.LayoutPlan

/**
 * The crop a story is drawn with when its plan gives it a crop of its own ([LayoutPlan.storyCrop]), which the story's law chose and which holds whatever pair the tall layout has; null for [shape] other than the tall class, for a size that
 * is not a story, and for a plan whose story has no crop or is not the plan's own.
 */
internal fun storyCropAt(accepted: AcceptedPlan, shape: AspectClass, format: Format): Crop? {
    val crop = accepted.plan.storyCrop ?: return null

    if (shape != AspectClass.TALL || accepted.template.story == null || format.safeArea == null || format.height <= format.width)
        return null

    return if (crop.anchorX != null && crop.anchorY != null) Crop(crop.anchorX, crop.anchorY, crop.zoom / 100.0) else cropOf(crop.focus, crop.zoom)
}
