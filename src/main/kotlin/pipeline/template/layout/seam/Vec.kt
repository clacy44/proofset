package io.github.clacy44.creative.pipeline.template.layout.seam

/** A point or a direction on the artboard, in pixels. */
internal data class Vec(
    val x: Double,
    val y: Double
) {

    /** This point moved by [other]. */
    operator fun plus(other: Vec) = Vec(x + other.x, y + other.y)

    /** This point moved back by [other]: the direction from [other] to this point. */
    operator fun minus(other: Vec) = Vec(x - other.x, y - other.y)

    /** This direction scaled by [factor]. */
    operator fun times(factor: Double) = Vec(x * factor, y * factor)

    /** The dot product of this and [other]. */
    infix fun dot(other: Vec): Double = x * other.x + y * other.y
}
