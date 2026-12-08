package io.github.clacy44.creative.pipeline.template.plan.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The look of the type of a whole plan, in every size and language: the weights, the case and the lines of the
 * headline, the eyebrow and the button (PlanTypeSet.kt). classic is the family's own type; the others restyle it.
 * script sets the headline in the bundled brush-script face, as written, and leaves every other line in the family's
 * own type. A plan that does not name one reads as classic.
 */
@Serializable
enum class TypeSet {
    @SerialName("classic") CLASSIC,
    @SerialName("poster") POSTER,
    @SerialName("editorial") EDITORIAL,
    @SerialName("kicker") KICKER,
    @SerialName("caps") CAPS,
    @SerialName("script") SCRIPT,
}

/**
 * One line of the headline in a second brand color: the first or the last of the lines the studio sets it in, in every
 * size and language.
 */
@Serializable
enum class HeadlineAccent {
    @SerialName("none") NONE,
    @SerialName("firstLine") FIRST_LINE,
    @SerialName("lastLine") LAST_LINE,
}
