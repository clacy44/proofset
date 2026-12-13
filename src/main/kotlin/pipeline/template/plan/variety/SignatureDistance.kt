package io.github.clacy44.creative.pipeline.template.plan.variety

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.model.planShapes
import kotlin.math.abs
import kotlin.math.min

/** The picture lies in another place against the words. */
const val PLACE_WEIGHT = 2.0

/** The picture's share of the artboard differs by [SHARE_SPAN] or more; a smaller difference counts in proportion. */
const val SHARE_WEIGHT = 0.75

/** The difference of share that counts in full. */
const val SHARE_SPAN = 0.4

/** The window has another shape. */
const val MASK_WEIGHT = 1.0

/** The words sit on another ground. */
const val GROUND_WEIGHT = 1.25

/** The seen device families differ, in proportion to how little they share (one less their Jaccard index). */
const val DEVICES_WEIGHT = 1.5

/** The picture has another tone. */
const val TONE_WEIGHT = 0.75

/** The words are aligned another way. */
const val ALIGN_WEIGHT = 0.75

/** The logo is in another corner. */
const val LOGO_WEIGHT = 0.4

/** The button has another shape or another icon. */
const val BUTTON_WEIGHT = 0.4

/** The badge has another style, or one has a badge and the other has none. */
const val BADGE_WEIGHT = 0.2

/** The weight of the square class in the distance. */
const val SQUARE_WEIGHT = 2.0

/** The weight of the landscape class in the distance. */
const val LANDSCAPE_WEIGHT = 1.5

/** The weight of the portrait class in the distance. */
const val PORTRAIT_WEIGHT = 1.0

/** The weight of the tall class in the distance. */
const val TALL_WEIGHT = 1.0

/** The weight of the skyscraper class in the distance. */
const val SKYSCRAPER_WEIGHT = 0.5

/** The weight of the wide class, for the day a plan writes it. */
const val WIDE_WEIGHT = 1.0

/** The weight of the strip class, for the day a plan writes it. */
const val STRIP_WEIGHT = 0.5

/** What the two designs' type sets being different adds, before the scale. */
const val TYPE_SET_WEIGHT = 0.6

/** What the two designs' headline accents being different adds, before the scale. */
const val HEADLINE_ACCENT_WEIGHT = 0.4

/** The sum of the weights of the axes of one class and of the two plan axes, so that a distance is from 0 to 1. */
const val DISTANCE_SCALE = 10.0

/** The least distance between two candidates of one request (siblings that have passed). */
const val MIN_SIBLING_DISTANCE = 0.45

/**
 * The least distance between a candidate and a design already made for the campaign by an earlier request: a repeat, not
 * mere likeness, so that repeated requests cannot exhaust the space.
 */
const val MIN_SHOWN_DISTANCE = 0.30

private fun weightOf(shape: AspectClass): Double = when (shape) {
    AspectClass.SQUARE -> SQUARE_WEIGHT
    AspectClass.LANDSCAPE -> LANDSCAPE_WEIGHT
    AspectClass.PORTRAIT -> PORTRAIT_WEIGHT
    AspectClass.TALL -> TALL_WEIGHT
    AspectClass.SKYSCRAPER -> SKYSCRAPER_WEIGHT
    AspectClass.WIDE -> WIDE_WEIGHT
    AspectClass.STRIP -> STRIP_WEIGHT
}

private fun weightIf(differs: Boolean, weight: Double): Double = if (differs) weight else 0.0

/** One less the share of the union that both sets hold; 0 when both are empty. */
private fun jaccardDistance(a: Set<DeviceFamily>, b: Set<DeviceFamily>): Double =
    if (a.isEmpty() && b.isEmpty()) 0.0 else 1.0 - (a intersect b).size.toDouble() / (a union b).size

/**
 * How far apart [a] and [b] look in the class [shape], from 0 to 9: the weights of the
 * axes in which the two differ. Both must carry the class.
 */
fun classDistance(a: PlanSignature, b: PlanSignature, shape: AspectClass): Double {
    val x = a.classes.getValue(shape)
    val y = b.classes.getValue(shape)

    return weightIf(x.place != y.place, PLACE_WEIGHT) +
        SHARE_WEIGHT * min(1.0, abs(x.share - y.share) / SHARE_SPAN) +
        weightIf(x.mask != y.mask, MASK_WEIGHT) +
        weightIf(x.ground != y.ground, GROUND_WEIGHT) +
        DEVICES_WEIGHT * jaccardDistance(x.devices, y.devices) +
        weightIf(x.tone != y.tone, TONE_WEIGHT) +
        weightIf(x.align != y.align, ALIGN_WEIGHT) +
        weightIf(x.logo != y.logo, LOGO_WEIGHT) +
        weightIf(x.buttonShape != y.buttonShape || x.buttonIcon != y.buttonIcon, BUTTON_WEIGHT) +
        weightIf(x.badge != y.badge, BADGE_WEIGHT)
}

/**
 * How different two designs look, from 0 (the same look) to 1 (nothing in common): the
 * mean of the class distances weighted by class, plus the type set and the headline accent, over [DISTANCE_SCALE].
 * Symmetric.
 */
fun distanceOf(a: PlanSignature, b: PlanSignature): Double {
    val total = planShapes.sumOf { weightOf(it) }
    val classes = planShapes.sumOf { weightOf(it) * classDistance(a, b, it) } / total

    val type = weightIf(a.typeSet != b.typeSet, TYPE_SET_WEIGHT)
    val accent = weightIf(a.headlineAccent != b.headlineAccent, HEADLINE_ACCENT_WEIGHT)

    return (classes + type + accent) / DISTANCE_SCALE
}
