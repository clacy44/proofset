package io.github.clacy44.creative.pipeline.template.plan.direct.model

/** The most riders an art direction may write. */
const val MAX_RIDERS = 3

/** The angles, in degrees, a diagonal seam may lean. */
val LEAN_CHOICES: List<Int> = listOf(12, 18, 24, 30, 36)

/** The lean of a diagonal seam that does not say one. */
const val DEFAULT_LEAN = 24

/** The shortest a rider may be, in percent of the seam's length. */
const val MIN_RIDER_LENGTH = 20

/** The opacity, in percent, of a ghost rider that does not say one. */
const val GHOST_OPACITY = 45

/** The opacity, in percent, of an echo rider that does not say one. */
const val ECHO_OPACITY = 35
