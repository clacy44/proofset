package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.template.plan.model.Picture
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask

/** The shape of the picture window as the eye sorts it. */
enum class MaskClass {
    /** A plain rectangle. */
    RECT,

    /** An arch, outlined or not. */
    ARCH,

    /** An oval or a circle, outlined or not. */
    ROUND,

    /** A rectangle with a print's border. */
    FRAMED,

    /** The size has no picture. */
    NONE
}

/** The class of the window of [picture]; none without a picture. */
fun maskClassOf(picture: Picture?): MaskClass = when (picture?.mask) {
    null -> MaskClass.NONE
    PictureMask.NONE -> MaskClass.RECT
    PictureMask.ARCH,
    PictureMask.ARCH_OUTLINED -> MaskClass.ARCH
    PictureMask.ELLIPSE,
    PictureMask.CIRCLE,
    PictureMask.CIRCLE_OUTLINED -> MaskClass.ROUND
    PictureMask.FRAMED -> MaskClass.FRAMED
}
