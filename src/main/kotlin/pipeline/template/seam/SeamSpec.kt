package io.github.clacy44.creative.pipeline.template.seam

import io.github.clacy44.creative.pipeline.document.style.ColorRef
import kotlinx.serialization.Serializable

/**
 * The seam of one layout, the edge where the photograph and the color field meet, in the words the plan writes. It is
 * drawn when the layout is built, in pixels, from the photograph's final box at the size being built
 * (layout/seam/SeamLayers.kt). [lean] is the angle in degrees between a diagonal seam and the photograph's inner edge, as
 * far as the cut into the photograph stays within SEAM_MAX_CUT of the window's depth (the cut of an arc is capped the
 * same way); [rise] names the end of that edge where the cut reaches furthest into the photograph; [bulge] and [depth] (the arc's
 * height over its chord, 0.06 to 0.18) are an arc's; [ground] is the color of the wedge between the edge and the seam;
 * [riders] are the devices that ride the seam; and [discOnSeam] sets the circle button's center on the seam, slid along
 * it off the product and the words when it must be, for a button between DISC_MIN_PX and DISC_MAX_SIZE of the short side.
 */
@Serializable
data class SeamSpec(
    val shape: SeamKind,
    val lean: Double = 0.0,
    val rise: SeamEnd = SeamEnd.START,
    val bulge: SeamBulgeKind = SeamBulgeKind.IN,
    val depth: Double = 0.0,
    val ground: ColorRef,
    val riders: List<RiderSpec> = emptyList(),
    val discOnSeam: Boolean = false
)
