package io.github.clacy44.creative.pipeline.template.plan.fit

import io.github.clacy44.creative.pipeline.template.plan.fill.WordsReading

// The stage never buys type with the product: a photograph share is refused when, at any size of the class,
// the product is cut or covered more than at the given share, or is drawn smaller than a fixed part of its size at the given share. It
// is read from what the picture rules measure of the product as drawn (HeroMeasure, through a meter made to see the product), the
// same measure the proof, the ladder's cover checks and the enlargement use.

/** The share of its size at the given photograph that the product must keep at every size of a class. */
internal const val PRODUCT_KEPT_SIZE = 0.8

/**
 * The share of the product that may be cut or covered more than at the given photograph and be called the same: a few of the points the
 * picture rules sample over it, or a pixel or two of its edge.
 */
internal const val PRODUCT_TOLERANCE = 0.005

/**
 * True when a photograph share that reads [candidate] costs the product against the share that reads [base]: at some size it is cut
 * or covered more than at [base] by more than [PRODUCT_TOLERANCE], or is drawn under [PRODUCT_KEPT_SIZE] of its size there. A size at
 * which [base] draws no product is never held to it.
 */
internal fun productLost(base: List<WordsReading>, candidate: List<WordsReading>): Boolean = base.any { was ->
    val reading = candidate.firstOrNull { it.key == was.key }

    reading != null && (
        reading.cut > was.cut + PRODUCT_TOLERANCE ||
            reading.covered > was.covered + PRODUCT_TOLERANCE ||
            reading.size < was.size * PRODUCT_KEPT_SIZE
        )
}

/**
 * The smallest share of its size at [base] that the product keeps in [candidate], over the sizes at which [base] draws one; 1.0 when
 * none does.
 */
internal fun productSizeShare(base: List<WordsReading>, candidate: List<WordsReading>): Double = base.filter { it.size > 0.0 }
    .mapNotNull { was -> candidate.firstOrNull { it.key == was.key }?.let { it.size / was.size } }
    .minOrNull() ?: 1.0
