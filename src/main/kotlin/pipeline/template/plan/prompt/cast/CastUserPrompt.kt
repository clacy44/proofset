package io.github.clacy44.creative.pipeline.template.plan.prompt.cast

import io.github.clacy44.creative.pipeline.template.plan.concept.CandidateCell
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.CastRules
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.EarlierDesign
import io.github.clacy44.creative.pipeline.template.plan.concept.cast.castStyles
import io.github.clacy44.creative.pipeline.template.plan.concept.cellGridOf
import io.github.clacy44.creative.pipeline.template.plan.concept.splitSkeletons
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.RiderFamily
import io.github.clacy44.creative.pipeline.template.plan.model.PictureKind
import io.github.clacy44.creative.pipeline.template.plan.prompt.PlanBrief
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.appendBrandAndCampaign
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.appendParagraph
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.appendPersonsDirection
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.inQuotes
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.joinedBy
import io.github.clacy44.creative.pipeline.template.plan.prompt.direction.quotedOr

/** What is said of the first product's photograph when the campaign has none. */
private const val NO_PHOTOGRAPH = "The campaign has no photograph yet."

/**
 * The request of the call that casts: the brand and the campaign as the direction request writes them, the kind of the
 * first photograph, the number of candidates, the person's style and density when they chose some, the styles that may be
 * cast with the values each allows (read from the grids, so the lists cannot drift from the check), the designs already
 * made for the campaign, and the person's direction.
 */
fun castUserPrompt(brief: PlanBrief, rules: CastRules, kind: PictureKind?): String = buildString {
    appendBrandAndCampaign(brief)
    appendLine()
    appendPictures(kind)
    appendLine()
    appendRequest(rules)

    if (rules.earlier.isNotEmpty()) {
        appendLine()
        appendEarlier(rules.earlier)
    }

    appendPersonsDirection(brief.direction)
    appendLine()
    append(answerLineFor(rules.count))
}

/** The line that ends the request: what to answer, with a cell for the one candidate or for each of the [count]. */
private fun answerLineFor(count: Int): String =
    if (count == 1)
        "Answer with the cast as one JSON object: cells, one for the candidate."
    else
        "Answer with the cast as one JSON object: cells, one for each of the $count candidates, in order."

/** The PICTURES section: the photographs are not attached, and the kind of the first one is told in a sentence. */
private fun StringBuilder.appendPictures(kind: PictureKind?) {
    appendLine("PICTURES")
    appendLine("The photographs are not attached to this request; the designers of the candidates see them.")
    appendLine(
        when (kind) {
            PictureKind.PACK_SHOT ->
                "The first product's photograph is a pack shot: the product stands on a plain ground. The studio never tones a pack shot, and it draws a full photograph of one as a field in the ground's color with the photograph in a window."
            PictureKind.PRODUCT -> "The first product's photograph is the product cut out over its own backdrop."
            PictureKind.SCENE -> "The first product's photograph is a scene: the product is part of a photographed setting."
            null -> NO_PHOTOGRAPH
        }
    )
}

/** The THE REQUEST section: the count, what the person chose, and the styles with the values each allows. */
private fun StringBuilder.appendRequest(rules: CastRules) {
    appendLine("THE REQUEST")
    appendLine("candidates: ${rules.count}")
    rules.style?.let { appendLine("The person chose the style ${it.inQuotes()} for every candidate.") }

    if (rules.density != null)
        appendLine("The person chose the density ${rules.density.inQuotes()} for every candidate, and the values below already keep to it.")
    else if (rules.defaulted)
        appendLine("The person chose no density: each candidate is asked in the richest density its style allows, and the values below already keep to it.")

    if (!rules.toned)
        appendLine("The first photograph is a scene with its product located in it, so no candidate has a tinted ground or a tinted full photograph: a tint would recolor the product.")

    if (rules.cutOut && rules.count >= 2)
        appendLine("The first photograph is a product cut out over its own backdrop, so one candidate, chosen by the studio after the cast, has a toned backdrop: the backdrop is black and white and the cut-out product stays in its colors on top.")

    appendLine("The styles you may cast, each with the values it allows:")
    castStyles(rules).forEach { appendStyle(it, rules) }
}

/** One style with the values that its grid holds on each axis. */
private fun StringBuilder.appendStyle(style: Style, rules: CastRules) {
    val grid = cellGridOf(style, rules.densityFor(style), rules.lightRoles, rules.toned)
    val splits = grid.skeletons.filter { it in splitSkeletons }
    val riderSets = grid.riders.filter { set -> splits.any { set in grid.ridersFor(it) } }
    val because = "because this style has no value of its own for it in this brand"

    appendLine("style ${style.inQuotes()}")
    appendLine("  skeleton: " + if (grid.skeletons.isEmpty()) "any word, $because" else grid.skeletons.quotedOr())

    val riders = when {
        grid.skeletons.none { it in splitSkeletons } -> "riders: [], because no skeleton of this style is a split"
        riderSets.isEmpty() -> "riders, for a split: any word, $because"
        else -> "riders, for a split: " + riderSets.map { it.asList() }.joinedBy("or")
    }

    appendLine("  $riders")
    splits.filter { grid.ridersFor(it) != riderSets }.forEach { skeleton ->
        appendLine("  riders, for ${skeleton.inQuotes()}: " + grid.ridersFor(skeleton).map { it.asList() }.joinedBy("or"))
    }
    appendLine("  ground: " + if (grid.grounds.isEmpty()) "any word, $because" else grid.grounds.quotedOr())

    val ends = grid.positions.map { it.end }.distinct()
    val sides = grid.positions.map { it.upright }.distinct()
    appendLine("  photograph position: end ${ends.quotedOr()}, upright ${sides.quotedOr()}")
    appendLine("  contrast: " + if (grid.contrasts.isEmpty()) "any word, $because" else grid.contrasts.quotedOr())
}

/** The families of a rider set as the JSON list an answer writes, in the order of the families. */
private fun Set<RiderFamily>.asList(): String = sortedBy { it.ordinal }.joinToString(",", "[", "]") { it.inQuotes() }

/** The ALREADY MADE FOR THIS CAMPAIGN section: each earlier design by its number and its cell, one line each. */
private fun StringBuilder.appendEarlier(earlier: List<EarlierDesign>) {
    appendLine("ALREADY MADE FOR THIS CAMPAIGN")
    appendParagraph("Each new candidate differs from each of these in $DIFFERENCE.")
    earlier.forEachIndexed { at, design -> appendLine("design ${at + 1}: ${design.cell.asLine()}") }
}

/** [this] as the line that lists an earlier design: its style and the value on each axis it has. */
private fun CandidateCell.asLine(): String {
    val parts = listOfNotNull(
        "style ${style.inQuotes()}",
        cell.skeleton?.let { "skeleton ${it.inQuotes()}" },
        "riders ${cell.riders.orEmpty().asList()}",
        cell.ground?.let { "ground ${it.inQuotes()}" },
        cell.position?.let { "end ${it.end.inQuotes()}, upright ${it.upright.inQuotes()}" },
        cell.contrast?.let { "contrast ${it.inQuotes()}" }
    )

    return parts.joinToString(", ")
}
