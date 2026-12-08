package io.github.clacy44.creative.studio.catalog.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Where a template comes from: the standard designs that ship with the studio, or a layout a model or a person made.
 */
@Serializable
enum class TemplateSource {
    @SerialName("builtIn") BUILT_IN,
    @SerialName("made") MADE,
}

/**
 * One entry of the template catalog. For a made design [provider] and [model] say who wrote it (absent for an
 * imported file), [family] is the standard design whose wide and strip sizes it uses and [familyName] that design's
 * name; all four are absent for a standard design.
 */
@Serializable
data class TemplateInfo(
    val id: String,
    val name: String,
    val description: String,
    val categories: List<String>,
    val source: TemplateSource = TemplateSource.BUILT_IN,
    val provider: String? = null,
    val model: String? = null,
    val family: String? = null,
    val familyName: String? = null
)
