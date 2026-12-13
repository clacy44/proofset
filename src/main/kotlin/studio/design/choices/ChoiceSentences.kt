package io.github.clacy44.creative.studio.design.choices

import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.densitiesOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.ridersMost

/** The sentence for a revision that was sent a style or a density: it keeps the style of the design it changes. */
internal const val REVISION_CHOICES_SENTENCE =
    "A revision keeps the style of the design it changes, so \"style\" and \"density\" are left out."

/** [this] as a list in words, with [joiner] before the last: "a", "a or b", "a, b or c". */
internal fun List<String>.inWords(joiner: String): String =
    if (size < 2) joinToString() else dropLast(1).joinToString(", ") + " $joiner " + last()

/** The style as the dialog writes it: "Minimal", and "Photo-led" for photoLed. */
internal fun Style.label(): String = if (this == Style.PHOTO_LED) "Photo-led" else directionWord().replaceFirstChar { it.uppercase() }

/** The density as the dialog writes it: "Quiet", "Balanced", "Rich". */
internal fun Density.label(): String = directionWord().replaceFirstChar { it.uppercase() }

/** The sentence for a style or a density that is not one of the words: the [field], the [words] it may be, and what it is. */
internal fun unknownWordSentence(field: String, words: List<String>, sent: String): String =
    "The \"$field\" must be ${words.inWords("or")}, but is \"${sent.take(MAX_WORD_SHOWN)}\"."

private const val MAX_WORD_SHOWN = 20

/**
 * Why a design of [style] cannot be of [density], in a sentence; null when it can. The rule is the one that says how
 * many riders a style allows (StyleRules.kt), so that the 400 and the dialog's table cannot disagree.
 */
internal fun whyNot(style: Style, density: Density): String? {
    if (density in densitiesOf(style))
        return null

    val most = ridersMost(style)
    val decorations = if (most == 1) "one decoration" else "$most decorations"

    return "${style.label()} designs carry at most $decorations, so they cannot be ${density.label()}."
}

/** The 400's sentence for a pair that cannot be met: why, and the densities the style allows; null when it can. */
internal fun pairRefusal(style: Style, density: Density): String? {
    val why = whyNot(style, density) ?: return null
    val allowed = densitiesOf(style).map { it.label() }

    return "${why.removeSuffix(".")}; choose ${allowed.inWords("or")}."
}
