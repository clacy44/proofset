package io.github.clacy44.creative.pipeline.template.plan.direct.law

import io.github.clacy44.creative.pipeline.format.AspectClass
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AlignWord
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.HeadlineTilt
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.loudStyles
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.pipeline.template.plan.model.Area
import io.github.clacy44.creative.pipeline.template.plan.model.HeadlineAccent
import io.github.clacy44.creative.pipeline.template.plan.model.TextAlign
import io.github.clacy44.creative.pipeline.template.plan.model.TextBlock
import io.github.clacy44.creative.pipeline.template.plan.model.TextValign

/**
 * The alignment of the words in [shape] with the photograph on [axis], from the direction's word. Start is
 * left everywhere. End is right beside a photograph (a square, a landscape, a wide banner), left in a strip, and centered
 * under or over a photograph, because a right-aligned column there reads as a mistake. Center is centered in the upright
 * classes and in a square with the photograph on top, and left elsewhere, because a
 * centered column beside a photograph wastes the edge.
 */
internal fun alignOf(word: AlignWord, shape: AspectClass, axis: Axis): TextAlign = when (word) {
    AlignWord.START -> TextAlign.LEFT
    AlignWord.END -> when {
        axis == Axis.UPRIGHT -> TextAlign.CENTER
        shape == AspectClass.STRIP -> TextAlign.LEFT
        else -> TextAlign.RIGHT
    }
    AlignWord.CENTER -> if (axis == Axis.SIDE) TextAlign.LEFT else TextAlign.CENTER
}

/**
 * Where the words stand in the rows their lines leave over: centered in their area, beside a photograph and in a split or an inset
 * with the photograph above or below them; under a full photograph in an upright class they are anchored to the bottom (mirrored to
 * the top when the photograph is at the bottom, Mirror.kt), so that the rows left over lie between them and the picture. The legal
 * line keeps its own row.
 */
internal fun valignOf(axis: Axis, arrangement: Arrangement): TextValign =
    if (axis == Axis.UPRIGHT && arrangement == Arrangement.FULL) TextValign.BOTTOM else TextValign.MIDDLE

/** The text block of a class: [area], the alignment the law gives it, and the headline size and eyebrow case of [type]. */
internal fun textBlockOf(type: TypeDirection, shape: AspectClass, axis: Axis, arrangement: Arrangement, area: Area): TextBlock = TextBlock(
    area = area,
    align = alignOf(type.align, shape, axis),
    valign = valignOf(axis, arrangement),
    size = type.size,
    eyebrow = type.eyebrow
)

/** Whether [type] names a second face for an accent that is not on a word: a second face belongs to one word only. */
private fun faceOnLine(type: TypeDirection): Boolean =
    type.accentFace != AccentFace.SAME && type.accent in setOf(AccentTarget.FIRST_LINE, AccentTarget.MIDDLE_LINE, AccentTarget.LAST_LINE)

/**
 * The headline accent of the plan for [type]: the word or the line it names. A second face belongs to one word, so a
 * line accent that names one is written as the last word (the notes say so).
 */
internal fun headlineAccentOf(type: TypeDirection): HeadlineAccent = when {
    faceOnLine(type) -> HeadlineAccent.LAST_WORD
    else -> when (type.accent) {
        AccentTarget.NONE -> HeadlineAccent.NONE
        AccentTarget.FIRST_WORD -> HeadlineAccent.FIRST_WORD
        AccentTarget.FIRST_LINE -> HeadlineAccent.FIRST_LINE
        AccentTarget.MIDDLE_LINE -> HeadlineAccent.MIDDLE_LINE
        AccentTarget.LAST_LINE -> HeadlineAccent.LAST_LINE
        AccentTarget.LAST_WORD -> HeadlineAccent.LAST_WORD
    }
}

/**
 * Whether the headline of [shape] is asked to be set at an angle, from the direction's word [tilt]: only when the word says so,
 * and never in a strip, whose rows are too low for a turned block. The engine decides the sizes of a class that it keeps level.
 */
internal fun headlineTiltsIn(shape: AspectClass, tilt: HeadlineTilt): Boolean = tilt == HeadlineTilt.TILTED && shape != AspectClass.STRIP

/**
 * The note of the tilt: a direction that writes "tilted" in a style that is not loud is compiled level, which the design says in its notes
 * instead of being refused (a refusal would cost a model call for what the studio settles itself). None for a loud style, and none for a
 * direction that does not ask.
 */
internal fun tiltNotes(direction: ArtDirection): List<LawNote> {
    val style = direction.style

    if (direction.type.tilt != HeadlineTilt.TILTED || style in loudStyles)
        return emptyList()

    val reason = if (style == null) "no style is named, and only the bold and geometric styles tilt" else "the ${style.directionWord()} style does not tilt"

    return listOf(LawNote(null, "The headline stands level: $reason."))
}

/** The notes of the type law: what it changed of [type], each one sentence, for the whole plan. */
internal fun typeNotes(type: TypeDirection): List<LawNote> = buildList {
    if (faceOnLine(type))
        add(LawNote(null, "A second face belongs to one word, so the last word takes the accent in place of the line."))

    if (type.accentFace != AccentFace.SAME && type.accent == AccentTarget.NONE)
        add(LawNote(null, "The accent face is not used: the headline has no accent."))
}
