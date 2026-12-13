package io.github.clacy44.creative.studio.design.model

import kotlinx.serialization.Serializable

/** A density a style cannot have, with the sentence that says why. */
@Serializable
data class DesignUnavailable(
    val density: String,
    val why: String
)
