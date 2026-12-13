package io.github.clacy44.creative.pipeline.template.layout.seam

/**
 * The most points an outline samples one long side of an arc in: an outline is a stroked closed polygon, which stays at
 * 16 points however fine its arc could be sampled.
 */
internal const val STRIP_ARC_POINTS = 8

/**
 * The outline of the strip along [line] over [span] between [near] and [far], two distances from the seam along its
 * normal (into the photograph when positive): the seam moved by [near], then back along the seam moved by [far]. An arc
 * is sampled as [SeamLine.segments] says, so that no chord lies more than [ARC_CHORD_ERROR] from it; both sides together
 * hold at most 2 x ([ARC_MAX_SEGMENTS] + 1) points, which one polygon layer holds ([MAX_POLYGON_POINTS]). An end of the strip that is
 * not at an end of the seam is slanted by [shear], the share of the strip's thickness that its far corner lies along the edge from
 * its near corner (the tangent of the angle the end leans by), so that a short strip is a parallelogram and not a block.
 */
internal fun strip(line: SeamLine, span: RiderSpan, near: Double, far: Double, shear: Double = 0.0): List<Vec> {
    val count = line.segments(span.from, span.to) + 1
    val outer = line.curve(span.from, span.to, count, far).toMutableList()
    val slant = line.edge.direction * ((far - near) * shear)

    if (span.from > 0.0)
        outer[0] = outer.first() + slant

    if (span.to < 1.0)
        outer[outer.lastIndex] = outer.last() + slant

    return line.curve(span.from, span.to, count, near) + outer.reversed()
}
