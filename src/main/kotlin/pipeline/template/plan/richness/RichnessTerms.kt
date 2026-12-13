package io.github.clacy44.creative.pipeline.template.plan.richness

/** The weight of the kinds term (K): how many different kinds of thing a size shows. */
const val KINDS_WEIGHT = 0.30

/** The weight of the crossing term (X): devices that run across the edge of the picture window. */
const val CROSSING_WEIGHT = 0.25

/** The weight of the layered term (L): devices that lie over one another. */
const val LAYERED_WEIGHT = 0.15

/** The weight of the type contrast term (T): how far the headline stands out from the line under it. */
const val TYPE_CONTRAST_WEIGHT = 0.15

/** The weight of the empty band term (E): the size has no wide band that holds only color. */
const val EMPTY_BAND_WEIGHT = 0.15

/**
 * The five terms of the richness of one built size, each from 0 to 1, with the weight each has in the size's score.
 * The weights add up to 1, so a size's score is from 0 to 1 too. A seam term or a
 * type contrast term of another seat is one more entry here and a run of the calibration test, which pins orderings and
 * not numbers.
 */
enum class RichnessTerm(val weight: Double) {
    /** The distinct kinds present among a solid, a see-through, a line and a texture device, a badge and a shaped window. */
    KINDS(KINDS_WEIGHT),

    /** Devices that lie partly in and partly out of the picture window. */
    CROSSING(CROSSING_WEIGHT),

    /** Pairs of devices that overlap. */
    LAYERED(LAYERED_WEIGHT),

    /** The headline's size and style against the line under it. */
    TYPE_CONTRAST(TYPE_CONTRAST_WEIGHT),

    /** The share of the size that is not held by an empty band of color. */
    EMPTY_BAND(EMPTY_BAND_WEIGHT)
}
