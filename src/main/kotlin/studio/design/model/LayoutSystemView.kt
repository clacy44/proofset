package io.github.clacy44.creative.studio.design.model

import kotlinx.serialization.Serializable

/**
 * The system of a design that carries an art direction, in the words the layoutsCast event uses: its [style] (a word such
 * as "bold") and its [cell], the phrase of each axis it has (skeleton, riders, ground, photograph and "type contrast").
 */
@Serializable
data class LayoutSystemView(
    val style: String,
    val cell: Map<String, String>
)
