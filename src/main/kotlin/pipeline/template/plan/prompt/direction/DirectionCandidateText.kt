package io.github.clacy44.creative.pipeline.template.plan.prompt.direction

import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.RiderFamily
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.densitySentences
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.riderFamiliesOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.riderReadsOn
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.styleSentences
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet

/** The kinds of rider that make up [family], the way a cell reads the riders of a direction. */
internal fun kindsOf(family: RiderFamily): List<RiderKind> = RiderKind.entries.filter {
    riderFamiliesOf(ArtDirection(riders = listOf(RiderDirection(kind = it, color = Role.PRIMARY)))) == setOf(family)
}

/** How the five axes of a cell are read from the keys of a direction, as one paragraph; [lightRoles] decide a light ground. */
private fun StringBuilder.appendCellReading(lightRoles: Set<Role>, toned: Boolean) {
    val families = RiderFamily.entries.joinToString("; ") { "the ${it.phrase} family is ${kindsOf(it).quotedAnd()}" }

    val light = if (lightRoles.isEmpty())
        "No ground role is light in this brand kit, so a ground is dark."
    else
        "A ground is light when its role is ${lightRoles.quotedOr()}, and it is dark otherwise."

    appendParagraph(
        "The axes of the cell are read from your direction.",
        "The skeleton is read from arrangement, seam and photo.mask.",
        "The riders are read from the kinds in riders: $families.",
        "The ground is read from ground and photo.tone.",
        *listOfNotNull("The tone is read from photo.tone.".takeIf { toned }).toTypedArray(),
        light,
        "A photograph with the tone ${PictureTone.TINTED.inQuotes()} makes the ground tinted, whatever its role.",
        "The photograph position is read from photo.end and photo.upright.",
        "The type contrast is read from type.accent and type.accentFace: a second face counts before a word, a word before a line and a line before none."
    )
}

/** The style and the density of the request, each with what it asks of a direction, one line for each axis. */
internal fun StringBuilder.appendStyleAndDensity(style: Style?, density: Density?) {
    if (style != null) {
        appendLine("style: ${style.directionWord()}")
        appendLine("The style asks for the following, each line naming the key of your direction that it concerns.")
        styleSentences(style).forEach { appendLine("  $it") }
    }

    if (density != null) {
        appendLine("density: ${density.directionWord()}")
        appendLine("The density asks for the following, each line naming what it concerns.")
        densitySentences(density).forEach { appendLine("  $it") }
    }
}

/** The type sets the campaign offers, as the line the candidate and the revision both end their assignment with. */
internal fun StringBuilder.appendOffered(offered: List<TypeSet>) {
    appendLine("type sets you may use: ${offered.joinToString(", ") { it.inQuotes() }}")
}

/** The cell of the candidate, one line for each axis it assigns, and how the axes are read; nothing when it assigns none. */
private fun StringBuilder.appendCell(brief: DirectionBrief) {
    val phrases = cellPhrases(brief.cell)

    if (phrases.isEmpty())
        return

    appendLine("This candidate's cell is its value on each axis below, and your direction must have each one.")
    phrases.forEach { appendLine("  ${it.axis}: ${it.phrase}") }

    if (brief.cell.tone != null)
        appendLine("The backdrop of this candidate is toned as its cell says, so write photo.tone as the cell names it: the studio tones only the backdrop, and the cut-out product stays in its colors on top.")

    appendCellReading(brief.lightRoles, brief.cell.tone != null)

    if (RiderFamily.ROUNDS in brief.cell.riders.orEmpty() && !riderReadsOn(RiderKind.ECHO, brief.cell.skeleton))
        appendLine("The rounds of this cell are dots: an echo reads only on an arc seam or a round inset, so write dots or another rider.")
}

/** The CANDIDATE section: its number, its style, density and cell, and the type sets it may use. */
internal fun StringBuilder.appendCandidate(brief: DirectionBrief) {
    appendLine("CANDIDATE ${brief.plan.number} OF ${brief.plan.of}")
    appendStyleAndDensity(brief.style, brief.density)
    appendCell(brief)
    appendOffered(brief.offered)
}

/** The candidate's assignment: its own section, then the other candidates and the worked directions when there are any. */
internal fun StringBuilder.appendAssignment(brief: DirectionBrief) {
    appendCandidate(brief)

    if (brief.siblings.isNotEmpty()) {
        appendLine()
        appendSiblings(brief.siblings)
    }

    if (brief.examples.isNotEmpty()) {
        appendLine()
        appendWorked(brief.examples)
    }
}

/** The OTHER CANDIDATES section: what each of the others is asked for, one line each. */
internal fun StringBuilder.appendSiblings(siblings: List<String>) {
    appendLine("OTHER CANDIDATES")
    appendParagraph(
        "The other candidates of this request are listed below.",
        "Yours must differ from each of them in at least two of: skeleton, riders, ground, photograph position and type contrast.",
        "Your cell already does; keep to it."
    )
    appendParagraph(
        "The studio also compares the layouts as they are built, size by size: where the photograph stands, how much of the frame it takes, where the words stand, and whether the headline is on the photograph.",
        "Color, riders, the badge and the seam's edge do not count there."
    )
    appendParagraph(
        "photo.end lays 9 of the 17 sizes: the landscape, wide and strip sizes.",
        "Where a candidate below has your photo.end, set photo.share to \"compact\" or \"generous\", or the arrangement to \"inset\", so that those sizes are not one arrangement."
    )
    siblings.forEach { appendLine(it) }
}
