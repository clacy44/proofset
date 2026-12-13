package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.DEFAULT_LEAN
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LEAN_CHOICES
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LineEnd
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoShare
import io.github.clacy44.creative.pipeline.template.plan.direct.model.SeamDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.SquareSide
import io.github.clacy44.creative.pipeline.template.plan.direct.model.StripSide
import io.github.clacy44.creative.pipeline.template.plan.direct.model.UprightSide
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.SeamBulge
import io.github.clacy44.creative.pipeline.template.plan.model.SeamDepth
import io.github.clacy44.creative.pipeline.template.plan.model.SeamRise
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape

private val defaults = ArtDirection()

private val photoDefaults = PhotoDirection()

private val seamDefaults = SeamDirection(shape = SeamShape.STRAIGHT)

/** What each arrangement is, as one sentence. */
private fun Arrangement.sentence(): String = when (this) {
    Arrangement.SPLIT -> "With ${inQuotes()}, the photograph and the ground each take a part of the artboard, with an edge between them, the seam."
    Arrangement.FULL -> "With ${inQuotes()}, the photograph fills the artboard and the words lie on it."
    Arrangement.INSET -> "With ${inQuotes()}, the photograph sits in a window, with a mask, on the ground."
}

/** What each tone does to the photograph, as one sentence. */
private fun PictureTone.sentence(): String = when (this) {
    PictureTone.NONE -> "With ${inQuotes()}, the photograph keeps its colors."
    PictureTone.MONO -> "With ${inQuotes()}, the photograph is black and white."
    PictureTone.TINTED -> "With ${inQuotes()}, the photograph is black and white under the color of the ground, a little short of solid, and words may lie on it."
    PictureTone.DEEP -> "With ${inQuotes()}, the photograph is black and white, darker and stronger in contrast than with ${PictureTone.MONO.inQuotes()}."
}

/** What each mask makes of the photograph's window, as one sentence. */
private fun PictureMask.sentence(): String = when (this) {
    PictureMask.NONE -> "With ${inQuotes()}, the photograph shows the whole rectangle."
    PictureMask.ELLIPSE -> "With ${inQuotes()}, the window is an oval that fills its area."
    PictureMask.ARCH -> "With ${inQuotes()}, the window is a rectangle with a round top."
    PictureMask.ARCH_OUTLINED -> "With ${inQuotes()}, the window is an arch with a thin outline all round it."
    PictureMask.CIRCLE -> "With ${inQuotes()}, the window is the largest true circle that fits its area."
    PictureMask.CIRCLE_OUTLINED -> "With ${inQuotes()}, the window is a circle with a thin outline all round it."
    PictureMask.FRAMED -> "With ${inQuotes()}, the window is the whole rectangle with a thick border all round it, like a print laid on the ground."
}

/** What each shape of seam is, as one sentence. */
private fun SeamShape.sentence(): String = when (this) {
    SeamShape.STRAIGHT -> "With ${inQuotes()}, the edge is a straight line."
    SeamShape.DIAGONAL -> "With ${inQuotes()}, the edge is slanted."
    SeamShape.ARC -> "With ${inQuotes()}, the edge is curved."
}

/** The arrangement: how the photograph and the ground share the artboard. */
internal fun StringBuilder.appendArrangement() {
    appendLine("ARRANGEMENT")
    appendParagraph("direction.arrangement is one of ${Arrangement.entries.quotedOr()}; it is ${defaults.arrangement.inQuotes()} when left out.")
    appendParagraph(*Arrangement.entries.map { it.sentence() }.toTypedArray())
    appendLine()
}

/** The photograph: where it goes in each class of size, how much it takes, its tone and, for an inset, its mask. */
internal fun StringBuilder.appendPhoto() {
    val masks = PictureMask.entries - PictureMask.NONE

    appendLine("PHOTO")
    appendParagraph("direction.photo is an object. Every key of it may be left out.")
    appendParagraph(
        "photo.end is one of ${LineEnd.entries.quotedOr()}; it is ${photoDefaults.end.inQuotes()} when left out.",
        "It says which end of the line the photograph takes in the landscape and wide sizes: ${LineEnd.START.inQuotes()} is the left and ${LineEnd.END.inQuotes()} is the right."
    )
    appendParagraph(
        "photo.square is one of ${SquareSide.entries.quotedOr()}; it is ${photoDefaults.square.inQuotes()} when left out.",
        "It says where the photograph goes in the square sizes."
    )
    appendParagraph(
        "photo.strip is one of ${StripSide.entries.quotedOr()}, or null; it is null when left out, which reads as the same side as photo.end.",
        "It says where the photograph goes in the strip sizes."
    )
    appendParagraph(
        "photo.upright is one of ${UprightSide.entries.quotedOr()}; it is ${photoDefaults.upright.inQuotes()} when left out.",
        "It says where the photograph goes in the skyscraper, tall and portrait sizes and in the story."
    )
    appendParagraph(
        "photo.share is one of ${PhotoShare.entries.quotedOr()}; it is ${photoDefaults.share.inQuotes()} when left out.",
        "It says how much of the artboard the photograph takes along its long side."
    )
    appendParagraph(
        "photo.tone is one of ${PictureTone.entries.quotedOr()}; it is ${photoDefaults.tone.inQuotes()} when left out.",
        *PictureTone.entries.map { it.sentence() }.toTypedArray()
    )
    appendParagraph(
        "photo.mask is one of ${PictureMask.entries.quotedOr()}; it is ${photoDefaults.mask.inQuotes()} when left out.",
        "Only an inset has a mask, and an inset needs one of ${masks.quotedOr()}.",
        *PictureMask.entries.map { it.sentence() }.toTypedArray()
    )
    appendLine()
}

/** The seam: the edge where the ground meets the photograph, in a split only. */
internal fun StringBuilder.appendSeam() {
    val leans = LEAN_CHOICES.map { it.toString() }.joinedBy("or")

    appendLine("SEAM")
    appendParagraph(
        "direction.seam is an object, or null for a straight edge; it is null when left out.",
        "Only a split has a seam: leave it out for any other arrangement."
    )
    appendParagraph(
        "seam.shape is one of ${SeamShape.entries.quotedOr()}; it must be written when the seam is.",
        *SeamShape.entries.map { it.sentence() }.toTypedArray()
    )
    appendParagraph("seam.lean is for a diagonal seam: one of ${leans} degrees; it is ${DEFAULT_LEAN} when left out.")
    appendParagraph(
        "seam.rise is one of ${SeamRise.entries.quotedOr()}; it is ${seamDefaults.rise.inQuotes()} when left out.",
        "It names the end of the seam where the cut reaches furthest into the photograph."
    )
    appendParagraph(
        "seam.bulge is for an arc: one of ${SeamBulge.entries.quotedOr()}; it is ${seamDefaults.bulge.inQuotes()} when left out.",
        "It says which way the arc bulges, in toward the photograph's part or out."
    )
    appendParagraph("seam.depth is for an arc: one of ${SeamDepth.entries.quotedOr()}; it is ${seamDefaults.depth.inQuotes()} when left out.", "It says how deep the arc curves.")
    appendLine()
}
