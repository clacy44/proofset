package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.render.color.BrandTokens
import io.github.clacy44.creative.pipeline.render.color.relativeLuminance
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.defaultDensityOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.densitiesOf
import io.github.clacy44.creative.pipeline.template.plan.model.Role

/**
 * The relative luminance from which black words contrast with a color at least as much as white ones do: the luminance
 * L where (L + 0.05) / 0.05 equals 1.05 / (L + 0.05), that is 0.1791.
 */
private const val LIGHT_LUMINANCE = 0.1791

/** The styles in the order the studio rotates over them when a request names none. */
private val styleRotation = Style.entries

/**
 * The roles of [tokens] that are light: those with a color that black words contrast with at least as much as white
 * ones do, that is a relative luminance of 0.1791 or more. The direction rules take them as the light grounds; without
 * them only the surface counts as light.
 */
fun lightRolesOf(tokens: BrandTokens): Set<Role> =
    Role.entries.filter { role -> hexOf(role, tokens)?.let { relativeLuminance(it) >= LIGHT_LUMINANCE } == true }.toSet()

/**
 * The styles of the [count] candidates of a request: [style] for each when the request names one. With none, the styles
 * rotate over the six from the place (round x count) mod 6, leaving out the ones [density] cannot be made in and, while
 * there are enough others, every style of [taken]; so that the candidates differ in style and avoid the styles that
 * other candidates of the request already have.
 */
private fun stylesOf(count: Int, style: Style?, density: Density?, round: Int, taken: Set<Style>): List<Style> {
    if (style != null)
        return List(count) { style }

    val from = (round * count).mod(styleRotation.size)
    val rotated = (styleRotation.drop(from) + styleRotation.take(from)).filter { density == null || density in densitiesOf(it) }
    val pool = rotated.filter { it !in taken } + rotated.filter { it in taken }

    return List(count) { pool[it % pool.size] }
}

/** The number of visible axes of a cell. */
private const val AXES = 5

/**
 * The fewest axes on which two cells of one request must differ, and two directions of one request that have passed
 * the likeness check (Closeness.kt).
 */
internal const val MIN_DIFFERING_AXES = 2

/**
 * The value at (index + axis x round) mod the size of the list; null when the list is empty. When the axis is in [tilted]
 * and the list has two values, the index also counts half of itself (rounded down): of three candidates the third then
 * takes the value of the second, not of the first, which a list of three or more values never needs.
 */
private fun <T> List<T>.pick(index: Int, axis: Int, round: Int, tilted: Int): T? {
    if (isEmpty())
        return null

    val half = if (size == 2 && (tilted shr axis) and 1 == 1) index / 2 else 0

    return this[(index + half + axis * round).mod(size)]
}

/** On how many axes the cells [first] and [second] differ, counting only an axis that both assign. */
internal fun differingAxes(first: DirectionCell, second: DirectionCell): Int = listOf(
    first.skeleton to second.skeleton,
    first.riders to second.riders,
    first.ground to second.ground,
    first.position to second.position,
    first.contrast to second.contrast
).count { (a, b) -> a != null && b != null && a != b }

/**
 * The cell of candidate [index] (0 for the first) in [round]: on axis k (skeleton, riders, ground, photograph position,
 * type contrast, in that order) the value at (index + k x round) mod the size of the grid's list, with the axes of [tilted]
 * (bit k) set apart as [pick] says. The riders are assigned for a split only, because the laws leave every rider out of
 * a full photograph and an inset; an axis whose list is empty is left null.
 */
private fun cellOf(grid: CellGrid, index: Int, round: Int, tilted: Int): DirectionCell {
    val skeleton = grid.skeletons.pick(index, 0, round, tilted)

    return DirectionCell(
        skeleton = skeleton,
        riders = if (skeleton in splitSkeletons) grid.ridersFor(skeleton).pick(index, 1, round, tilted) else null,
        ground = grid.groundsFor(skeleton).pick(index, 2, round, tilted),
        position = grid.positions.pick(index, 3, round, tilted),
        contrast = grid.contrasts.pick(index, 4, round, tilted)
    )
}

/**
 * The cells of the first [count] candidates of a request, each with the style it is asked in. With a [style] every cell
 * is of that style; with none the styles rotate over minimal, editorial, geometric, organic, bold and photoLed from the
 * place (round x count) mod 6 and skip every style in [taken], the styles of the request's candidates that are not asked
 * for an art direction. A [density] leaves out the values that cannot be made in it and, with none (null) and [defaulted], every style
 * keeps to the richest density it allows ([defaultDensityOf]) without being left out of the rotation by it; and [lightRoles] are the
 * roles whose color in the brand kit is light ([lightRolesOf]). Candidate i takes on axis k the value at (i + k x round)
 * mod the size of the style's list for that axis, so that two candidates differ on an axis whenever its list has more
 * values than their indexes are apart. Where that leaves two cells of the request that differ on fewer than two axes
 * (lists of two values repeat at a distance of two), the axes that have two values are tilted, the fewest of them and the
 * first set of them that separates every pair, as [pick] says; a request that the plain formula separates is not tilted.
 */
fun cellsFor(
    count: Int,
    style: Style?,
    density: Density?,
    round: Int,
    taken: Set<Style>,
    lightRoles: Set<Role>,
    defaulted: Boolean = true,
    toned: Boolean = true
): List<CandidateCell> {
    val styles = stylesOf(count, style, density, round, taken)
    val grids = styles.map { cellGridOf(it, density ?: defaultDensityOf(it).takeIf { defaulted }, lightRoles, toned) }

    fun cellsTilted(tilted: Int) =
        styles.mapIndexed { index, candidateStyle -> CandidateCell(candidateStyle, cellOf(grids[index], index, round, tilted)) }

    return (0 until (1 shl AXES)).sortedBy { Integer.bitCount(it) }.asSequence().map(::cellsTilted)
        .firstOrNull { cells -> cells.pairs().all { (a, b) -> differingAxes(a.cell, b.cell) >= MIN_DIFFERING_AXES } }
        ?: cellsTilted(0)
}

private fun <T> List<T>.pairs(): List<Pair<T, T>> = indices.flatMap { first -> (first + 1 until size).map { this[first] to this[it] } }
