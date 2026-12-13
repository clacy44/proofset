package io.github.clacy44.creative.pipeline.document.style

import kotlinx.serialization.Serializable

/**
 * A plate behind the line or the word that a [TextAccent] colors: a solid rectangle in [color] that the renderer fits to the set
 * letters (render/draw/AccentPlates.kt), so that a brand color that cannot be read as letters on the ground is kept as the plate and
 * the letters take the color that reads on it. Only a directed plan's headline asks for one.
 */
@Serializable
data class AccentPlate(
    val color: ColorRef
)
