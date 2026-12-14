package io.github.clacy44.creative.pipeline.template

/**
 * What the drawing of two shapes that meet on an edge shows: [pixels] is how many pixels lie wholly inside the two shapes
 * taken together, within the box their bounds share and a few pixels around it; [worst] is the farthest, in color levels
 * of the channel that is farthest off, that any of them lies from a blend of the shapes' two colors; and [lightest] is
 * the highest green value of any pixel in that box.
 */
internal class SeamLeak(
    val pixels: Int,
    val worst: Double,
    val lightest: Int
)
