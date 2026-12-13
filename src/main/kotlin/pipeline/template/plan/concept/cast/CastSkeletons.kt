package io.github.clacy44.creative.pipeline.template.plan.concept.cast

import io.github.clacy44.creative.pipeline.template.plan.concept.CandidateCell
import io.github.clacy44.creative.pipeline.template.plan.concept.cellGridOf

/**
 * How many skeletons the request's style and density leave: those of the style's grid when the person chose a style, else
 * the skeletons that any style the request allows ([castStyles]) leaves.
 */
internal fun skeletonsLeft(rules: CastRules): Int =
    castStyles(rules).flatMap { cellGridOf(it, rules.densityFor(it), rules.lightRoles, rules.toned).skeletons }.toSet().size

/**
 * True when the request's cast must give each place a skeleton of its own: the style and density leave at least as many
 * skeletons as the request has places. Where they leave fewer, only the rule of different designs holds.
 */
internal fun needsOwnSkeletons(rules: CastRules): Boolean = skeletonsLeft(rules) >= rules.count

/** The index of the first of [kept] that has the skeleton of [cell]; -1 when none has, and for a cell with no skeleton. */
internal fun sharedSkeletonAt(cell: CandidateCell, kept: List<CandidateCell>): Int =
    cell.cell.skeleton?.let { skeleton -> kept.indexOfFirst { it.cell.skeleton == skeleton } } ?: -1

/** True when no two of [cells] have the same skeleton (a cell with none has the skeleton of no other). */
internal fun ownSkeletons(cells: List<CandidateCell>): Boolean =
    cells.withIndex().all { (at, cell) -> sharedSkeletonAt(cell, cells.take(at)) < 0 }
