package io.github.clacy44.creative.pipeline.template.plan.concept

import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentFace
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AccentTarget
import io.github.clacy44.creative.pipeline.template.plan.direct.model.AlignWord
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Arrangement
import io.github.clacy44.creative.pipeline.template.plan.direct.model.ArtDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Density
import io.github.clacy44.creative.pipeline.template.plan.direct.model.LogoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.PhotoDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.RiderDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.SeamDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.model.Style
import io.github.clacy44.creative.pipeline.template.plan.direct.model.TypeDirection
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.DirectionCell
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.GroundClass
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.RiderFamily
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.Skeleton
import io.github.clacy44.creative.pipeline.template.plan.direct.rules.TypeContrast
import io.github.clacy44.creative.pipeline.template.plan.model.LogoSize
import io.github.clacy44.creative.pipeline.template.plan.model.PictureMask
import io.github.clacy44.creative.pipeline.template.plan.model.PictureTone
import io.github.clacy44.creative.pipeline.template.plan.model.RiderKind
import io.github.clacy44.creative.pipeline.template.plan.model.RiderWeight
import io.github.clacy44.creative.pipeline.template.plan.model.Role
import io.github.clacy44.creative.pipeline.template.plan.model.SeamShape
import io.github.clacy44.creative.pipeline.template.plan.model.TypeSet

/**
 * The kinds of rider each style allows for each family, written here by hand from the style's own sentences and not read
 * from the rules, the ones that need no seam first: the builder of a direction from a cell does not share the grid's way of
 * finding what is allowed.
 */
private val kindsOf: Map<Style, Map<RiderFamily, List<RiderKind>>> = mapOf(
    Style.MINIMAL to mapOf(RiderFamily.BANDS to listOf(RiderKind.OUTLINE), RiderFamily.ROUNDS to listOf(RiderKind.DOTS)),
    Style.EDITORIAL to mapOf(RiderFamily.BANDS to listOf(RiderKind.OUTLINE, RiderKind.BAND)),
    Style.GEOMETRIC to mapOf(
        RiderFamily.BANDS to listOf(RiderKind.BAND, RiderKind.GHOST, RiderKind.OUTLINE),
        RiderFamily.PAINT to listOf(RiderKind.SWATH)
    ),
    Style.ORGANIC to mapOf(RiderFamily.ROUNDS to listOf(RiderKind.DOTS, RiderKind.ECHO)),
    Style.BOLD to mapOf(
        RiderFamily.PAINT to listOf(RiderKind.SWATH),
        RiderFamily.ROUNDS to listOf(RiderKind.DOTS),
        RiderFamily.BANDS to listOf(RiderKind.BAND)
    ),
    Style.PHOTO_LED to mapOf(RiderFamily.ROUNDS to listOf(RiderKind.DOTS), RiderFamily.PAINT to listOf(RiderKind.SWATH))
)

private val loudKinds = setOf(RiderKind.GHOST, RiderKind.ECHO, RiderKind.DOTS)

private val layeredKinds = setOf(RiderKind.GHOST, RiderKind.ECHO, RiderKind.OUTLINE, RiderKind.DOTS, RiderKind.SWATH)

private val seamKinds = setOf(RiderKind.BAND, RiderKind.GHOST, RiderKind.OUTLINE, RiderKind.ECHO)

private val splitSkeletonsOfTest = setOf(Skeleton.SPLIT_STRAIGHT, Skeleton.SPLIT_DIAGONAL, Skeleton.SPLIT_ARC)

private fun fewestRiders(density: Density?): Int = when (density) {
    null, Density.QUIET -> 0
    Density.BALANCED -> 1
    Density.RICH -> 2
}

/** The kinds of [style] that [density] and the arrangement allow among the families [from], layered ones first for a rich design. */
private fun kindsFor(style: Style, density: Density?, from: Collection<RiderFamily>, onSplit: Boolean): List<RiderKind> =
    from.flatMap { kindsOf.getValue(style).getValue(it) }
        .filter { (density != Density.QUIET || it !in loudKinds) && (onSplit || it !in seamKinds) }
        .sortedBy { density == Density.RICH && it !in layeredKinds }

/** The riders of a direction of [style] and [density] with exactly the families [families] (null: any), as many as the density asks. */
private fun ridersOf(style: Style, density: Density?, families: Set<RiderFamily>?, onSplit: Boolean): List<RiderDirection> {
    val wanted = families.orEmpty()
    val kinds = wanted.sortedBy { it.ordinal }.map { family ->
        checkNotNull(kindsFor(style, density, listOf(family), onSplit).firstOrNull()) { "$style has no $family rider for $density" }
    }.toMutableList()
    val pool = kindsFor(style, density, wanted.ifEmpty { kindsOf.getValue(style).keys }, onSplit)

    while (kinds.size < fewestRiders(density))
        kinds += checkNotNull(pool.firstOrNull()) { "$style can have no rider for $density here" }

    return kinds.map { RiderDirection(it, color = Role.PRIMARY, weight = RiderWeight.THIN) }
}

private fun groundRoleOf(style: Style, ground: GroundClass?, light: Set<Role>): Role {
    val usable = Role.entries.filter { it != Role.SECONDARY }
    val lightRole = usable.firstOrNull { it in light }
    val darkRole = usable.firstOrNull { it !in light }

    return when (ground ?: if (style == Style.PHOTO_LED) GroundClass.DARK else GroundClass.LIGHT) {
        GroundClass.LIGHT -> checkNotNull(lightRole) { "the brand has no light role" }
        GroundClass.DARK -> checkNotNull(darkRole) { "the brand has no dark role" }
        GroundClass.TINTED -> darkRole ?: usable.first()
    }
}

private fun typeOf(style: Style, density: Density?, contrast: TypeContrast?): TypeDirection {
    val resolved = contrast ?: when {
        style == Style.BOLD -> TypeContrast.WORD
        style == Style.GEOMETRIC || density == Density.RICH -> TypeContrast.LINE
        else -> TypeContrast.NONE
    }
    val line = if (style == Style.ORGANIC) AccentTarget.LAST_LINE else AccentTarget.FIRST_LINE
    val word = if (style == Style.BOLD) AccentTarget.LAST_WORD else AccentTarget.FIRST_WORD
    val second = if (style == Style.GEOMETRIC) AccentTarget.FIRST_WORD else AccentTarget.NONE

    val (accent, face) = when (resolved) {
        TypeContrast.NONE -> AccentTarget.NONE to AccentFace.SAME
        TypeContrast.LINE -> line to AccentFace.SAME
        TypeContrast.WORD -> word to AccentFace.SAME
        TypeContrast.FACE -> second to AccentFace.TEXT
    }

    return TypeDirection(
        set = when (style) {
            Style.EDITORIAL -> TypeSet.EDITORIAL
            Style.BOLD -> TypeSet.POSTER
            Style.PHOTO_LED -> TypeSet.KICKER
            else -> TypeSet.CLASSIC
        },
        align = if (style == Style.ORGANIC) AlignWord.CENTER else AlignWord.START,
        accent = accent,
        accentFace = face
    )
}

/** The skeleton a direction of [style] has when its cell assigns none. */
private fun defaultSkeleton(style: Style): Skeleton = when (style) {
    Style.GEOMETRIC -> Skeleton.SPLIT_DIAGONAL
    Style.ORGANIC -> Skeleton.SPLIT_ARC
    Style.PHOTO_LED -> Skeleton.FULL_SCRIM
    else -> Skeleton.SPLIT_STRAIGHT
}

/**
 * A direction of [style] and [density] that honors every axis [cell] assigns, built with the choices the style's sentences
 * name and nothing the grid computes, for a brand whose light roles are [light]; an axis that the cell leaves null is
 * given the style's usual value. It fails when no such direction can be written, which is what the test is after.
 */
internal fun directionOfCell(style: Style, density: Density?, cell: DirectionCell, light: Set<Role>): ArtDirection {
    val skeleton = cell.skeleton ?: defaultSkeleton(style)
    val tinted = skeleton == Skeleton.FULL_TINTED || cell.ground == GroundClass.TINTED
    val photo = PhotoDirection(
        end = cell.position?.end ?: PhotoDirection().end,
        upright = cell.position?.upright ?: PhotoDirection().upright,
        tone = if (tinted) PictureTone.TINTED else PictureTone.NONE,
        mask = when (skeleton) {
            Skeleton.INSET_ROUND -> PictureMask.ARCH
            Skeleton.INSET_FRAMED -> PictureMask.FRAMED
            else -> PictureMask.NONE
        }
    )

    return ArtDirection(
        arrangement = when (skeleton) {
            Skeleton.FULL_TINTED, Skeleton.FULL_SCRIM -> Arrangement.FULL
            Skeleton.INSET_ROUND, Skeleton.INSET_FRAMED -> Arrangement.INSET
            else -> Arrangement.SPLIT
        },
        photo = photo,
        seam = when (skeleton) {
            Skeleton.SPLIT_DIAGONAL -> SeamDirection(SeamShape.DIAGONAL)
            Skeleton.SPLIT_ARC -> SeamDirection(SeamShape.ARC)
            else -> null
        },
        riders = ridersOf(style, density, cell.riders, skeleton in splitSkeletonsOfTest),
        ground = groundRoleOf(style, cell.ground, light),
        type = typeOf(style, density, cell.contrast),
        logo = LogoDirection(if (style == Style.PHOTO_LED) LogoSize.LARGE else LogoSize.REGULAR)
    )
}
