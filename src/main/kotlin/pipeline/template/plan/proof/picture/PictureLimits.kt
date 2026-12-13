package io.github.clacy44.creative.pipeline.template.plan.proof.picture

import io.github.clacy44.creative.pipeline.format.AspectClass

/** The most of the product's width or height a window may leave out of view. */
const val PICTURE_MAX_CUT = 0.02

/**
 * The most of the product (as a share of the points sampled over it) that the window's mask may hide, and that layers
 * drawn over the picture may cover.
 */
const val PICTURE_MAX_MASKED = 0.05

const val PICTURE_MAX_COVERED = 0.05

/**
 * The least gap between the product and a window edge that lies inside the artboard, as a share of the window's width
 * or height.
 */
const val PICTURE_MIN_MARGIN = 0.03

/**
 * The least the product may be drawn at: the larger of its width over the artboard's and its height over the
 * artboard's. 80 percent of what the tightest of the studio's four plan families draws on the seeded pack shot (its
 * arch in the portrait shape, 34.6 percent): a floor the studio's own designs do not meet is no floor.
 */
const val PICTURE_MIN_SIZE = 0.28

/**
 * The same for the tall and skyscraper shapes, which have little width to give (80 percent of the built-in orbit's 25.2
 * percent in the tall shape).
 */
const val PICTURE_MIN_SIZE_NARROW = 0.20

/**
 * A line (the stroke of an outline, a ring or arcs, drawn after the picture) crosses the product when it meets the
 * product's visible box less this share of its width and of its height on each side: a line that only grazes the edge
 * of the box is not a crossing.
 */
const val PICTURE_LINE_INSET = 0.02

/**
 * The least share of the artboard the product is drawn at in [shape]: [PICTURE_MIN_SIZE], or [PICTURE_MIN_SIZE_NARROW]
 * in the tall and skyscraper shapes.
 */
internal fun sizeFloor(shape: AspectClass): Double =
    if (shape == AspectClass.TALL || shape == AspectClass.SKYSCRAPER) PICTURE_MIN_SIZE_NARROW else PICTURE_MIN_SIZE

/** The points sampled along each side of the product when counting what hides it. */
const val PICTURE_SAMPLES = 24

/** The most sentences [pictureProblems] gives. */
const val MAX_PICTURE_PROBLEMS = 12

/** The reference every picture of a proof build carries; nothing is drawn, so no picture has to exist. */
internal const val PROOF_HERO = "hero/proof"
internal const val EDGE_TOLERANCE = 0.5
internal const val SIDE_REPORTED = 0.005
