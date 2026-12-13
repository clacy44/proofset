package io.github.clacy44.creative.pipeline.template.plan.direct.model

import io.github.clacy44.creative.pipeline.template.plan.model.EyebrowCase
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineSize
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How the text block is aligned: at the start, centered or at the end; the studio decides the side per class of size. */
@Serializable
enum class AlignWord {
    @SerialName("start") START,
    @SerialName("center") CENTER,
    @SerialName("end") END
}

/** What of the headline takes the accent color: nothing, its first or last word, or its first, middle or last line. */
@Serializable
enum class AccentTarget {
    @SerialName("none") NONE,
    @SerialName("firstWord") FIRST_WORD,
    @SerialName("lastWord") LAST_WORD,
    @SerialName("firstLine") FIRST_LINE,
    @SerialName("middleLine") MIDDLE_LINE,
    @SerialName("lastLine") LAST_LINE
}

/** The face of the accent: the headline's own (same), the brand's text face, or the bundled script face. */
@Serializable
enum class AccentFace {
    @SerialName("same") SAME,
    @SerialName("text") TEXT,
    @SerialName("script") SCRIPT
}

/**
 * How the type is set: the type [set] of the plan, the [align] word, what takes the accent ([accent], in the face of
 * [accentFace]), the headline [size], the case of the [eyebrow] and whether the headline is set at an angle ([tilt]).
 */
@Serializable
data class TypeDirection(
    val set: TypeSet = TypeSet.CLASSIC,
    val align: AlignWord = AlignWord.START,
    val accent: AccentTarget = AccentTarget.NONE,
    val accentFace: AccentFace = AccentFace.SAME,
    val size: HeadlineSize = HeadlineSize.REGULAR,
    val eyebrow: EyebrowCase = EyebrowCase.UPPER,
    val tilt: HeadlineTilt = HeadlineTilt.LEVEL
)
