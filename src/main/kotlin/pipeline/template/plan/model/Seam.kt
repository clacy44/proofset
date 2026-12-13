package io.github.clacy44.creative.pipeline.template.plan.model

import kotlinx.serialization.Serializable

/**
 * The edge where the ground meets the photograph, drawn along the picture window's inner edge (the side of the window
 * that lies inside the artboard) when the layout is built, at the size being built (layout/seam/SeamLayers.kt). [lean]
 * is the angle in degrees between a diagonal seam and that edge, 6 to 36 and a multiple of 6, and 0 for every other
 * shape; [rise] names the end of the edge where the cut reaches furthest into the photograph; [bulge] and [depth] are
 * an arc's. Every property but [shape] may be left out and is then never written (PlanStrict.kt).
 */
@Serializable
data class Seam(
    val shape: SeamShape,
    val lean: Int = 0,
    val rise: SeamRise = SeamRise.START,
    val bulge: SeamBulge = SeamBulge.IN,
    val depth: SeamDepth = SeamDepth.REGULAR
)
