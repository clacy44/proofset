package io.github.clacy44.creative.studio.design.model

import kotlinx.serialization.Serializable

/** One style with the densities it allows and, for each one it does not, why: the studio's own rule, the one that answers the 400. */
@Serializable
data class DesignStyleEntry(
    val word: String,
    val densities: List<String>,
    val unavailable: List<DesignUnavailable>
)
