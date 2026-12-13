package io.github.clacy44.creative.pipeline.template.plan.direct.model

import kotlinx.serialization.Serializable

/**
 * What a model answers when it art-directs a design: a [name] and an [idea] as a plan has them (3 to 32 characters and at
 * most 120, PlanLimits.kt), and the [direction] the studio expands into a layout for every size.
 */
@Serializable
data class DirectedAnswer(
    val name: String,
    val idea: String,
    val direction: ArtDirection
)
