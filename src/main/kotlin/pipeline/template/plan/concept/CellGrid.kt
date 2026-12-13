package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.GroundClass
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.PhotoPosition
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.RiderFamily
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.TypeContrast
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.contrastOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.riderFamiliesOf
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.riderReadsOn
import io.github.clacy44.creative.pipeline.template.plan.model.Role

/**
 * The values a style offers on each axis of a cell, in a fixed order: the [skeletons], the [riders] (a set of families
 * for each, the empty set meaning no riders), the [grounds], the [positions] of the photograph and the type
 * [contrasts].
 */
internal class CellGrid(
    val skeletons: List<Skeleton>,
    val riders: List<Set<RiderFamily>>,
    val grounds: List<GroundClass>,
    val positions: List<PhotoPosition>,
    val contrasts: List<TypeContrast>,
    val readable: Map<Skeleton, List<Set<RiderFamily>>> = emptyMap()
) {

    /**
     * The rider sets the style offers for [skeleton]: those made of kinds that read on it ([riderReadsOn]), so that a family is
     * offered when the style has at least one kind of it that reads there (the rounds beside a diagonal stroke are dots; editorial's
     * only round kind is the echo, which an arc alone carries).
     */
    fun ridersFor(skeleton: Skeleton?): List<Set<RiderFamily>> = readable[skeleton] ?: riders

    /**
     * The grounds that go with [skeleton]: a full photograph that is tinted has the tinted ground, and one that is not has
     * none of it, because the ground class reads from the photograph's tone first.
     */
    fun groundsFor(skeleton: Skeleton?): List<GroundClass> = when (skeleton) {
        Skeleton.FULL_TINTED -> grounds.filter { it == GroundClass.TINTED }
        Skeleton.FULL_SCRIM -> grounds.filter { it != GroundClass.TINTED }
        else -> grounds
    }
}

/** The rider sets from the fewest families up, and among sets of as many families, by the order of the families. */
private val riderSetOrder = compareBy<Set<RiderFamily>>({ it.size }, { families -> families.sumOf { 1 shl it.ordinal } })

/**
 * The grid of [style] for a request of [density] (null: any) over a brand whose light roles are [lightRoles]. A value is
 * on a list when a direction that has it can pass the style's rules, the density's rules and the reader's own checks
 * (see [directionFits]); every list is in the order of its enum, the rider sets from the fewest families up.
 */
internal fun cellGridOf(style: Style, density: Density?, lightRoles: Set<Role>, toned: Boolean = true): CellGrid {
    val grid = wholeGridOf(style, density, lightRoles)

    return if (toned) grid else grid.untoned()
}

/**
 * [this] grid without a tinted full photograph and without the tinted ground: for a campaign whose photograph is a scene with its product
 * located, a tint would recolor the product (a campaign of cut-outs, whose backdrop alone is toned, is offered them).
 */
private fun CellGrid.untoned(): CellGrid = CellGrid(
    skeletons.filter { it != Skeleton.FULL_TINTED },
    riders,
    grounds.filter { it != GroundClass.TINTED },
    positions,
    contrasts,
    readable
)

private fun wholeGridOf(style: Style, density: Density?, lightRoles: Set<Role>): CellGrid {
    fun fits(direction: ArtDirection, vararg axes: String) = directionFits(direction, style, density, lightRoles, axes.toSet())

    val grounds = GroundClass.entries.filter { ground ->
        groundRoles(ground, lightRoles).any { fits(groundProbe(ground, it), "ground", "photo.tone") }
    }
    fun readsOn(probe: List<RiderDirection>, skeleton: Skeleton?) = probe.all { riderReadsOn(it.kind, skeleton) }

    fun ridersOn(skeleton: Skeleton?) = riderProbes.filter { readsOn(it, skeleton) }
        .map(::splitProbe)
        .filter { fits(it, "riders") }
        .map(::riderFamiliesOf)
        .distinct()
        .sortedWith(riderSetOrder)

    val wholeSkeletons = Skeleton.entries.filter { skeleton ->
        riderProbes.any {
            readsOn(it, skeleton) && fits(skeletonProbe(skeleton).copy(riders = it), "arrangement", "photo.tone", "riders")
        }
    }
    val grid = CellGrid(
        skeletons = wholeSkeletons,
        riders = ridersOn(null),
        grounds = grounds,
        positions = photoPositions,
        contrasts = TypeContrast.entries.filter { contrast ->
            typeProbes.any { contrastOf(it) == contrast && fits(it, "type.accent", "type.accentFace", "type contrast") }
        },
        readable = splitSkeletons.associateWith { ridersOn(it) }
    )

    // A full photograph whose ground class the brand cannot make is left out, unless no ground can be made at all.
    return if (grounds.isEmpty()) grid else CellGrid(
        grid.skeletons.filter { grid.groundsFor(it).isNotEmpty() },
        grid.riders,
        grid.grounds,
        grid.positions,
        grid.contrasts,
        grid.readable
    )
}
