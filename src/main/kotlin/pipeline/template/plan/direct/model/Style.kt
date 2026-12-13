package io.github.clacy44.creative.pipeline.template.plan.direct.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The look a request asks of a design, as a constraint over the choices of an art direction (StyleRules.kt). The studio
 * stamps it on the direction from the request; the model never writes it.
 */
@Serializable
enum class Style {
    @SerialName("minimal") MINIMAL,
    @SerialName("editorial") EDITORIAL,
    @SerialName("geometric") GEOMETRIC,
    @SerialName("organic") ORGANIC,
    @SerialName("bold") BOLD,
    @SerialName("photoLed") PHOTO_LED
}

/** The loud styles, whose product of a cut-out may stand across the seam's edge (Template.productBreaksOut): bold and geometric. The calm ones keep it inside its window. */
val loudStyles: Set<Style> = setOf(Style.BOLD, Style.GEOMETRIC)
