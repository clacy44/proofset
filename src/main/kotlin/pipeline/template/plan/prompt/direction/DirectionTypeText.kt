package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AlignWord
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ButtonDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ButtonPlace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.HeadlineTilt
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LogoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.model.BadgeStyle
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonIcon
import io.github.clacy44.creative.pipeline.template.plan.model.ButtonShape
import io.github.clacy44.creative.pipeline.template.plan.model.EyebrowCase
import io.github.clacy44.creative.pipeline.template.plan.model.FillRole
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineSize
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet

private val typeDefaults = TypeDirection()

private val buttonDefaults = ButtonDirection()

private val logoDefaults = LogoDirection()

/** What each type set gives, as one sentence. */
private fun TypeSet.sentence(): String = when (this) {
    TypeSet.CLASSIC -> "The ${inQuotes()} set gives the type as the brand sets it."
    TypeSet.POSTER -> "The ${inQuotes()} set gives a black headline in capitals, set tight."
    TypeSet.EDITORIAL -> "The ${inQuotes()} set gives a light headline in widely spaced capitals, with hairline lines."
    TypeSet.KICKER -> "The ${inQuotes()} set gives the eyebrow as written, larger and light, over a black headline in capitals, with hairline lines."
    TypeSet.CAPS -> "The ${inQuotes()} set gives a heavy headline in capitals under a widely spaced eyebrow, with hairline lines."
    TypeSet.SCRIPT -> "The ${inQuotes()} set gives the headline in a brush-script face, large, in the case it is written, and the other lines in the brand's type."
}

/** What each accent target takes the accent color, as one sentence. */
private fun AccentTarget.sentence(): String = when (this) {
    AccentTarget.NONE -> "With ${inQuotes()}, the headline is in one color."
    AccentTarget.FIRST_WORD -> "With ${inQuotes()}, the first word of the headline takes the accent color."
    AccentTarget.LAST_WORD -> "With ${inQuotes()}, the last word of the headline takes the accent color."
    AccentTarget.FIRST_LINE -> "With ${inQuotes()}, the first line of the headline takes the accent color."
    AccentTarget.MIDDLE_LINE -> "With ${inQuotes()}, the middle line of the headline takes the accent color, and the headline needs three lines for it."
    AccentTarget.LAST_LINE -> "With ${inQuotes()}, the last line of the headline takes the accent color."
}

/** What each face of the accent is, as one sentence. */
private fun AccentFace.sentence(): String = when (this) {
    AccentFace.SAME -> "With ${inQuotes()}, the accent is set in the face of the headline."
    AccentFace.TEXT -> "With ${inQuotes()}, the accent is set in the brand's text face."
    AccentFace.SCRIPT -> "With ${inQuotes()}, the accent is set in the bundled brush-script face."
}

/** What each headline tilt is, as one sentence. */
private fun HeadlineTilt.sentence(): String = when (this) {
    HeadlineTilt.LEVEL -> "With ${inQuotes()}, the headline stands level."
    HeadlineTilt.TILTED -> "With ${inQuotes()}, the headline is set at a slight angle, rising toward the end of its line, and the eyebrow, the subheadline and the button stay level."
}

/** Where each place of the button is, as one sentence. */
private fun ButtonPlace.sentence(): String = when (this) {
    ButtonPlace.COLUMN -> "With ${inQuotes()}, the button is in the text column."
    ButtonPlace.OWN -> "With ${inQuotes()}, the button has an area of its own."
    ButtonPlace.SEAM -> "With ${inQuotes()}, the button is a circle centered on the seam, so a full photograph, which has no seam, uses ${ButtonPlace.COLUMN.inQuotes()} or ${ButtonPlace.OWN.inQuotes()}."
}

/** The type: the set, the alignment, the accent and its face, the headline's size, the case of the eyebrow and the tilt. */
internal fun StringBuilder.appendType() {
    appendLine("TYPE")
    appendParagraph("direction.type is an object. Every key of it may be left out.")
    appendParagraph(
        "type.set is one of ${TypeSet.entries.quotedOr()}; it is ${typeDefaults.set.inQuotes()} when left out.",
        "The request lists the type sets that this campaign offers, and a type set outside them is refused.",
        *TypeSet.entries.map { it.sentence() }.toTypedArray(),
        "Capitals and spacing widen words, so a long headline needs room."
    )
    appendParagraph(
        "type.align is one of ${AlignWord.entries.quotedOr()}; it is ${typeDefaults.align.inQuotes()} when left out.",
        "It says how the text block is aligned; the studio decides the side for each class of size."
    )
    appendParagraph(
        "type.accent is one of ${AccentTarget.entries.quotedOr()}; it is ${typeDefaults.accent.inQuotes()} when left out.",
        "It says what of the headline takes the brand's accent color; where letters in the accent color would not stand out on the ground, the studio keeps the color by setting that word or line on a plate of the accent color, in the color that reads on it, and fits the plate to the set words itself, or draws it in the brand's secondary color where it cannot.",
        *AccentTarget.entries.map { it.sentence() }.toTypedArray(),
        "The studio breaks the headline into lines for each size and language, so you choose the line or the word at an end and never the words between.",
        "Where an accent cannot be drawn, as a word accent on a headline of one word is not, the headline is drawn in one color."
    )
    appendParagraph(
        "type.accentFace is one of ${AccentFace.entries.quotedOr()}; it is ${typeDefaults.accentFace.inQuotes()} when left out.",
        *AccentFace.entries.map { it.sentence() }.toTypedArray(),
        "Only a campaign that offers the ${TypeSet.SCRIPT.inQuotes()} type set may use ${AccentFace.SCRIPT.inQuotes()}."
    )
    appendParagraph(
        "type.size is one of ${HeadlineSize.entries.quotedOr()}; it is ${typeDefaults.size.inQuotes()} when left out.",
        "It is the size of the headline, and the studio sets the type sizes of every class from it."
    )
    appendParagraph(
        "type.eyebrow is one of ${EyebrowCase.entries.quotedOr()}; it is ${typeDefaults.eyebrow.inQuotes()} when left out.",
        "With ${EyebrowCase.UPPER.inQuotes()} the eyebrow is set in capitals, and with ${EyebrowCase.AS_WRITTEN.inQuotes()} it keeps its case."
    )
    appendParagraph(
        "type.tilt is one of ${HeadlineTilt.entries.quotedOr()}; it is ${typeDefaults.tilt.inQuotes()} when left out.",
        *HeadlineTilt.entries.map { it.sentence() }.toTypedArray(),
        "Only the ${Style.BOLD.inQuotes()} and ${Style.GEOMETRIC.inQuotes()} styles may write ${HeadlineTilt.TILTED.inQuotes()}; every other style leaves it out.",
        "The studio decides the angle and the sizes where the headline can be tilted, and it sets the headline level in a size where the angle would cost it room."
    )
    appendLine()
}

/** The button, the logo and the badge. */
internal fun StringBuilder.appendAnchors() {
    appendLine("BUTTON, LOGO AND BADGE")
    appendParagraph("direction.button is an object. Every key of it may be left out.")
    appendParagraph(
        "button.place is one of ${ButtonPlace.entries.quotedOr()}; it is ${buttonDefaults.place.inQuotes()} when left out.",
        *ButtonPlace.entries.map { it.sentence() }.toTypedArray()
    )
    appendParagraph("button.shape is one of ${ButtonShape.entries.quotedOr()}; it is ${buttonDefaults.shape.inQuotes()} when left out.", "A button on the seam is a circle.")
    appendParagraph("button.icon is one of ${ButtonIcon.entries.quotedOr()}; it is ${buttonDefaults.icon.inQuotes()} when left out.")
    appendParagraph("button.color is one of ${FillRole.entries.quotedOr()}; it is ${buttonDefaults.color.inQuotes()} when left out.")
    appendParagraph("direction.logo is an object with the key size, one of ${LogoSize.entries.quotedOr()}; it is ${logoDefaults.size.inQuotes()} when left out.", "The studio decides where the logo goes.")
    appendParagraph(
        "direction.badge is null, or an object with the keys shape and color; it is null when left out.",
        "badge.shape is one of ${BadgeStyle.entries.quotedOr()}, and badge.color is one of ${FillRole.entries.quotedOr()}.",
        "The studio decides where the badge goes and what it says, which is the campaign's badge words; when the campaign has none, write null."
    )
    appendLine()
}
