package io.github.clacy44.creative.pipeline.template.plan.concept.cast

import kotlinx.serialization.Serializable

/** What a model answers when it casts a request: one [CastCell] for each candidate, in order. */
@Serializable
data class CastAnswer(
    val cells: List<CastCell>
)
