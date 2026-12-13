package io.github.clacy44.creative.pipeline.template.plan.direct.model

import io.github.clacy44.creative.pipeline.template.plan.model.SeamBulge
import io.github.clacy44.creative.pipeline.template.plan.model.SeamDepth
import io.github.clacy44.creative.pipeline.template.plan.model.SeamRise
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import kotlinx.serialization.Serializable

/**
 * The edge where the ground meets the photograph. [lean] is for a diagonal seam, one of [LEAN_CHOICES] degrees; [rise]
 * names the end where the cut reaches furthest into the photograph; [bulge] and [depth] are for an arc.
 */
@Serializable
data class SeamDirection(
    val shape: SeamShape,
    val lean: Int = DEFAULT_LEAN,
    val rise: SeamRise = SeamRise.START,
    val bulge: SeamBulge = SeamBulge.IN,
    val depth: SeamDepth = SeamDepth.REGULAR
)
