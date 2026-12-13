package io.github.clacy44.creative.pipeline.template.plan.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The devices that ride the edge where the ground meets the photograph, and the marks of paint that may lie at the frame's
 * corners instead. band is a solid strip whose edge on the seam is the seam; ghost is the band repeated a little further from
 * the seam, see-through; outline is a thin line shape centered on the seam; echo is three thin lines parallel to the seam,
 * behind the words. swath is two ragged brush strokes at opposite ends of an edge or, on the corner side (RiderSide.CORNER),
 * at two opposite corners of the frame, bleeding off its edges; it may lie across the seam, on the photograph's side, or at the
 * corners. dots is the dot texture placed along the seam, on either side of it, on the photograph, or as a fan out of one
 * corner of the frame. The laws try a swath or dots on the side written, then at a corner, then on the photograph, then leave
 * them out (RiderClear.kt). It is the word an art direction writes for each of its riders (RiderDirection.kt), and the plan's
 * own riders read the same words.
 */
@Serializable
enum class RiderKind {
    @SerialName("band") BAND,
    @SerialName("ghost") GHOST,
    @SerialName("outline") OUTLINE,
    @SerialName("echo") ECHO,
    @SerialName("swath") SWATH,
    @SerialName("dots") DOTS
}
