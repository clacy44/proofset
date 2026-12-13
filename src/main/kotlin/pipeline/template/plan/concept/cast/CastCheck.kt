package io.github.clacy44.creative.pipeline.template.plan.concept.cast

import io.github.clacy44.creative.pipeline.template.plan.concept.CandidateCell
import io.github.clacy44.creative.pipeline.template.plan.concept.cellGridOf
import io.github.clacy44.creative.pipeline.template.plan.concept.cellsFor
import io.github.clacy44.creative.pipeline.template.plan.concept.differentDesigns
import io.github.clacy44.creative.pipeline.template.plan.concept.splitSkeletons
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.PhotoPosition
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.densitiesOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.directionWord

/** The most characters of a model's reason that are kept. */
const val MAX_CAST_REASON = 160

/** How many rounds, from the request's, the studio looks through for a cell of its own to take the place of a refused one. */
private const val REPLACEMENT_ROUNDS = 3

/** How many rounds, from the seeded one, the studio looks through for a cast whose cells are pairwise different designs. */
private const val STUDIO_ROUNDS = 6

/** The clause of a place refused because a kept place has its skeleton, after "its skeleton is already the skeleton of layout". */
private const val SAME_SKELETON_CLAUSE = "its skeleton is already the skeleton of layout"

/** The sentence that ends the note of a cast whose cells are not pairwise different designs in any of the rounds looked through. */
private const val NO_ROOM_SENTENCE = "The style leaves no room for more difference between them."

/** The clause that completes "because" for a place that the model's answer has no cell for. */
private const val NO_CELL_CLAUSE = "the answer has no cell for it"

/** The whitespace that a reason folds to a single space. */
private val whitespace = Regex("\\s+")

/**
 * The styles a cast may use: the one the person chose, else every style, in the order of [Style.entries], that the
 * request's density can be made in (all of them with no density).
 */
fun castStyles(rules: CastRules): List<Style> =
    rules.style?.let { listOf(it) } ?: Style.entries.filter { rules.density == null || rules.density in densitiesOf(it) }

/**
 * The cast of [rules]'s request by the studio alone: the cells of cellsFor in the first of the rounds from the one that the
 * campaign's offset moves ([CastRules.studioRound]) to five rounds after it whose cells are pairwise different designs
 * ([differentDesigns]) and, when the style and density leave a skeleton for each place ([needsOwnSkeletons]), have no
 * skeleton twice, every one by the studio, with a note that names [cause]. When no round offers both, the first that is
 * pairwise different is taken, and the skeleton rule is left. When no round of those offers a pairwise different set,
 * because the chosen style's grid has no two cells that are different designs, the cells are those of the first round, as
 * a request has them with no cast, and the note says that the style leaves no room for more difference.
 */
fun studioCast(rules: CastRules, cause: String): RequestCast {
    val rounds = (0 until STUDIO_ROUNDS).asSequence().map { studioCells(rules, it) }
    val first = rounds.first()
    val ownSkeletonsNeeded = needsOwnSkeletons(rules)
    val separated = rounds.firstOrNull { pairwiseDifferent(it) && (!ownSkeletonsNeeded || ownSkeletons(it)) }
        ?: rounds.firstOrNull(::pairwiseDifferent)
    val places = if (rules.count == 1) "the system of the layout" else "the systems of the ${rules.count} layouts"
    val told = "The studio chose $places itself, because $cause."
    val note = if (separated == null) "$told $NO_ROOM_SENTENCE" else told

    return RequestCast((separated ?: first).map { CastPick(it, byModel = false, note = note) }, listOf(note))
}

/** The cells of cellsFor for [rules]'s request, [step] rounds after the one that the campaign's offset moves. */
private fun studioCells(rules: CastRules, step: Int): List<CandidateCell> =
    cellsFor(rules.count, rules.style, rules.density, rules.studioRound + step, emptySet(), rules.lightRoles, rules.defaulted, rules.toned)

/** True when every two of [cells] are different designs ([differentDesigns]). */
private fun pairwiseDifferent(cells: List<CandidateCell>): Boolean =
    cells.withIndex().all { (at, first) -> cells.drop(at + 1).all { differentDesigns(first.cell, it.cell) } }

/**
 * The check of a model's cast: for each place in order, the model's cell is kept, read on the axes its style's grid
 * offers, unless it is refused for the first of these reasons: its style is not one the request allows, its style is
 * already a kept cell's (when the person chose none), a value is outside what its style's grid holds, it is not a
 * different design ([differentDesigns]) from a kept cell or from a design already made for the campaign, its skeleton is
 * a kept cell's while the style and density leave a skeleton for each place ([needsOwnSkeletons]) and the studio has a
 * cell of its own with a skeleton that no kept cell has, or the answer has no cell for the place. A refused place takes a
 * cell of the studio's own. When no cell of its own can take a place,
 * the whole request is cast by the studio ([studioCast]).
 */
fun castCells(answer: CastAnswer, rules: CastRules): RequestCast {
    val styles = castStyles(rules)
    val picks = mutableListOf<CastPick>()
    val notes = mutableListOf<String>()

    for (place in 0 until rules.count) {
        val cell = answer.cells.getOrNull(place)
        val refusal = if (cell == null) NO_CELL_CLAUSE else refusalOf(cell, styles, picks, rules)
        val sharing = if (cell != null && refusal == null) sharingOf(readCell(cell, rules), picks, rules) else null

        if (cell != null && refusal == null && sharing == null) {
            picks += CastPick(readCell(cell, rules), byModel = true, reason = reasonOf(cell.reason))
            continue
        }

        val own = studioPick(place, picks, rules)
            ?: return studioCast(rules, "no system of its own could take the place of layout ${place + 1}")
        val note = "The studio chose the system of layout ${place + 1} itself, because ${refusal ?: sharing ?: NO_CELL_CLAUSE}."

        picks += CastPick(own, byModel = false, note = note)
        notes += note
    }

    return RequestCast(picks, notes)
}

/**
 * The clause that refuses [read] as the cell of the next place because a kept place has its skeleton, when the request
 * must give each place a skeleton of its own and the studio has a cell with a skeleton that no kept cell has (else the cell
 * is kept, because the rule cannot hold); null when it is not refused for that.
 */
private fun sharingOf(read: CandidateCell, picks: List<CastPick>, rules: CastRules): String? {
    val kept = picks.map { it.cell }
    val shared = sharedSkeletonAt(read, kept)

    return if (shared >= 0 && needsOwnSkeletons(rules) && studioPick(picks.size, picks, rules, ownSkeleton = true) != null)
        "$SAME_SKELETON_CLAUSE ${shared + 1}"
    else
        null
}

/** The reason [cell] is refused as the cell of the next place, as a clause that completes "because"; null when it is kept. */
private fun refusalOf(cell: CastCell, styles: List<Style>, picks: List<CastPick>, rules: CastRules): String? {
    if (cell.style !in styles)
        return "its style is not one that this request allows"

    val sameStyle = picks.indexOfFirst { it.cell.style == cell.style }

    if (rules.style == null && sameStyle >= 0)
        return "its style is already the style of layout ${sameStyle + 1}"

    outsideGrid(cell, rules)?.let { return "the style \"${cell.style.directionWord()}\" does not allow its $it" }

    val read = readCell(cell, rules)
    val nearPick = picks.indexOfFirst { !differentDesigns(read.cell, it.cell.cell) }

    if (nearPick >= 0)
        return "it differs from layout ${nearPick + 1} in fewer than two of the five axes, or in none of skeleton, riders and ground"

    val nearEarlier = rules.earlier.indexOfFirst { !differentDesigns(read.cell, it.cell.cell) }

    return if (nearEarlier < 0)
        null
    else
        "it differs from design ${nearEarlier + 1} already made for this campaign in fewer than two of the five axes, or in none of skeleton, riders and ground"
}

/** The first axis, by name, on which [cell] has a value outside what its style's grid holds; null when it holds every one. */
private fun outsideGrid(cell: CastCell, rules: CastRules): String? {
    val grid = cellGridOf(cell.style, rules.densityFor(cell.style), rules.lightRoles, rules.toned)
    val riders = grid.ridersFor(cell.skeleton)

    return when {
        grid.skeletons.isNotEmpty() && cell.skeleton !in grid.skeletons -> "skeleton"
        cell.skeleton in splitSkeletons && riders.isNotEmpty() && cell.riders.toSet() !in riders -> "riders"
        grid.groundsFor(cell.skeleton).isNotEmpty() && cell.ground !in grid.groundsFor(cell.skeleton) -> "ground"
        grid.positions.isNotEmpty() && PhotoPosition(cell.end, cell.upright) !in grid.positions -> "photograph position"
        grid.contrasts.isNotEmpty() && cell.contrast !in grid.contrasts -> "type contrast"
        else -> null
    }
}

/**
 * [cell] as the candidate cell it assigns: each axis as the model wrote it when its style's grid has values for the axis,
 * else null; the riders for a split only, because the laws leave every rider out of a full photograph and an inset.
 */
private fun readCell(cell: CastCell, rules: CastRules): CandidateCell {
    val grid = cellGridOf(cell.style, rules.densityFor(cell.style), rules.lightRoles, rules.toned)

    return CandidateCell(
        cell.style,
        DirectionCell(
            skeleton = cell.skeleton.takeIf { grid.skeletons.isNotEmpty() },
            riders = cell.riders.toSet().takeIf { cell.skeleton in splitSkeletons && grid.ridersFor(cell.skeleton).isNotEmpty() },
            ground = cell.ground.takeIf { grid.groundsFor(cell.skeleton).isNotEmpty() },
            position = PhotoPosition(cell.end, cell.upright).takeIf { grid.positions.isNotEmpty() },
            contrast = cell.contrast.takeIf { grid.contrasts.isNotEmpty() }
        )
    )
}

/**
 * The model's [text] as one line of at most [MAX_CAST_REASON] characters: whitespace and control characters folded to
 * single spaces; null when nothing is left.
 */
private fun reasonOf(text: String): String? =
    text.map { if (it.isISOControl()) ' ' else it }.joinToString("").trim().replace(whitespace, " ")
        .take(MAX_CAST_REASON).dropLastWhile { it.isHighSurrogate() }.takeIf { it.isNotEmpty() }

/**
 * The studio's own cell for [place] when the model's cell is refused: the cell of cellsFor at the place, then every cell of
 * cellsFor for the request's round (moved by the campaign's offset) and the next rounds, in order, that has a style no
 * kept cell has (when the person chose none) and is a different design from every kept cell. When the request must give
 * each place a skeleton of its own ([needsOwnSkeletons]) the cell has a skeleton that no kept cell has, and where there
 * is none such a cell is looked for again with no skeleton rule, unless [ownSkeleton] asks for the rule alone. Null when
 * there is none.
 */
private fun studioPick(place: Int, picks: List<CastPick>, rules: CastRules, ownSkeleton: Boolean = false): CandidateCell? {
    val kept = picks.map { it.cell }
    val candidates = (0 until REPLACEMENT_ROUNDS).flatMap { step ->
        val cells = cellsFor(rules.count, rules.style, rules.density, rules.studioRound + step, emptySet(), rules.lightRoles, rules.defaulted, rules.toned)

        if (step == 0) listOfNotNull(cells.getOrNull(place)) + cells else cells
    }

    fun taken(candidate: CandidateCell, withSkeletons: Boolean) =
        (rules.style == null && kept.any { it.style == candidate.style }) ||
            kept.any { !differentDesigns(candidate.cell, it.cell) } ||
            (withSkeletons && sharedSkeletonAt(candidate, kept) >= 0)

    val withSkeletons = needsOwnSkeletons(rules)

    val own = candidates.firstOrNull { !taken(it, withSkeletons) }

    return if (own != null || ownSkeleton) own else candidates.firstOrNull { !taken(it, false) }
}
