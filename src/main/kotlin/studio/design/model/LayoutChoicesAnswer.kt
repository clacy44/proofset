package io.github.clacy44.creative.studio.design.model

import kotlinx.serialization.Serializable

/** GET /api/layouts/choices: one entry for each style, in the order the dialog lists them, and the densities in their order. */
@Serializable
data class LayoutChoicesAnswer(
    val styles: List<DesignStyleEntry>,
    val densities: List<String>
)
