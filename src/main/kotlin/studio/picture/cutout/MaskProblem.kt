package io.github.clacy44.creative.studio.picture.cutout

/** Why a service's answer could not be used as a mask. */
enum class MaskProblem {
    /** The answer has no see-through part to read a mask from. */
    NO_ALPHA,

    /** The answer's shape (its width over its height) is not the photograph's. */
    OTHER_SHAPE,

    /** The answer keeps nothing of the picture. */
    NOTHING_KEPT
}
